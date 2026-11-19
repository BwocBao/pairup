"""Quy trình chấm điểm độc hại cho ml-service.

Với mỗi tin nhắn: đoán ngôn ngữ (Anh/Việt) -> chấm bằng mô hình của ngôn ngữ đó -> so với ngưỡng
riêng của ngôn ngữ. Mô hình là hồi quy logistic trên TF-IDF, đã huấn luyện và đo trong notebook
machine-learning.ipynb (kết quả trên tập test: xem docs/ml-service.md).
"""
import os
import unicodedata
from pathlib import Path

import joblib
import numpy as np
from scipy.sparse import hstack

# Thư mục chứa các file .pkl; đổi được bằng biến môi trường MODELS_DIR (cần khi chạy trong Docker)
MODELS_DIR = Path(os.getenv("MODELS_DIR", Path(__file__).resolve().parent.parent / "models"))

# Ngưỡng riêng từng ngôn ngữ, chốt trên tập val và đo MỘT lần trên tập test (Anh: TPR 70,6% / FPR 4,1%;
# Việt: TPR 72,4% / FPR 7,6%). Không dùng chung một ngưỡng vì cùng ngưỡng thì tiếng Việt báo nhầm gấp 3 lần.
THRESHOLDS = {"en": 0.20, "vi": 0.30}
LANG_THRESHOLD = 0.5      # bộ đoán ngôn ngữ: xác suất tiếng Việt từ mức này trở lên thì coi là tiếng Việt
MAX_CHARS = 2000          # cắt tin dài quá 2000 ký tự để một tin quá lớn không làm chậm cả lô
MODEL_VERSION = "logreg-v1"   # ghi lại phiên bản mô hình để backend lưu cùng kết quả

# Tên các file mô hình cần có trong MODELS_DIR (xem notebook, ô lưu mô hình)
REQUIRED_FILES = (
    "tfidf.pkl", "logreg.pkl",                                   # mô hình tiếng Anh
    "vi_tfidf_word.pkl", "vi_tfidf_char.pkl", "vi_logreg.pkl",   # mô hình tiếng Việt
    "lang_tfidf.pkl", "lang_logreg.pkl",                         # bộ đoán ngôn ngữ
)


def strip_vn(text: str) -> str:
    """Xóa dấu tiếng Việt: 'Đừng nói' -> 'Dung noi' (bộ đoán ngôn ngữ được dạy trên chữ đã xóa dấu)."""
    text = str(text).replace("đ", "d").replace("Đ", "D")        # đ không tách được bằng Unicode nên đổi tay
    return "".join(c for c in unicodedata.normalize("NFD", text) if unicodedata.category(c) != "Mn")


def models_available(models_dir: Path = MODELS_DIR) -> bool:
    """True nếu đủ mọi file mô hình trong thư mục (dùng cho kiểm tra và để test tự bỏ qua khi thiếu)."""
    return all((models_dir / name).is_file() for name in REQUIRED_FILES)


class Pipeline:
    def __init__(self, models_dir: Path = MODELS_DIR):
        def load(name):                                         # nạp một file mô hình từ thư mục models
            return joblib.load(models_dir / name)

        self.vec_en, self.m_en = load("tfidf.pkl"), load("logreg.pkl")                      # mô hình tiếng Anh
        self.vec_word, self.vec_char = load("vi_tfidf_word.pkl"), load("vi_tfidf_char.pkl")  # TF-IDF tiếng Việt
        self.m_vi = load("vi_logreg.pkl")                                                    # mô hình tiếng Việt
        self.vec_lang, self.m_lang = load("lang_tfidf.pkl"), load("lang_logreg.pkl")        # bộ đoán ngôn ngữ

    def _is_vi(self, texts):
        """Mảng True/False: tin nào được bộ đoán cho là tiếng Việt."""
        cleaned = [strip_vn(t).lower() for t in texts]
        return self.m_lang.predict_proba(self.vec_lang.transform(cleaned))[:, 1] >= LANG_THRESHOLD

    def classify(self, texts):
        """Chấm một danh sách tin; trả về danh sách {language, score, label} theo đúng thứ tự đầu vào."""
        texts = [(t or "")[:MAX_CHARS] for t in texts]          # cắt tin quá dài, coi None là rỗng
        n = len(texts)
        scores = np.zeros(n)                                    # điểm từng tin (mặc định 0)
        langs = ["en"] * n                                      # ngôn ngữ từng tin (mặc định en)
        active = [i for i, t in enumerate(texts) if t.strip()]  # chỉ chấm tin có chữ; tin rỗng giữ điểm 0

        if active:
            sub = [texts[i] for i in active]
            is_v = self._is_vi(sub)
            for lang, mask in (("vi", is_v), ("en", ~is_v)):    # chấm theo từng nhóm ngôn ngữ cho nhanh
                idx = [active[j] for j in np.flatnonzero(mask)]
                if not idx:
                    continue
                batch = [texts[i] for i in idx]
                if lang == "vi":
                    X = hstack([self.vec_word.transform(batch), self.vec_char.transform(batch)]).tocsr()
                    p = self.m_vi.predict_proba(X)[:, 1]
                else:
                    p = self.m_en.predict_proba(self.vec_en.transform(batch))[:, 1]
                for i, s in zip(idx, p):
                    scores[i], langs[i] = s, lang

        return [
            {"language": lang, "score": round(float(s), 3), "label": "TOXIC" if s >= THRESHOLDS[lang] else "OK"}
            for lang, s in zip(langs, scores)
        ]


if __name__ == "__main__":      # chạy thử: python -m app.pipeline
    import sys
    import time
    sys.stdout.reconfigure(encoding="utf-8")        # console Windows hay dùng bảng mã cũ, không in được tiếng Việt
    pipe = Pipeline()
    tests = ["Bạn thật là ngu ngốc", "Cảm ơn bạn nhiều nhé", "Mày là đồ ngu, biến đi",
             "Hôm nay mình học tiếng Anh rất vui", "dit me cai quy trinh", "cam on ban nhieu",
             "You are an idiot and nobody likes you.", "Thank you so much, this was really helpful!",
             "", "   "]
    t0 = time.perf_counter()
    results = pipe.classify(tests)
    print(f"chấm {len(tests)} tin mất {(time.perf_counter() - t0) * 1000:.1f} ms")
    for t, r in zip(tests, results):
        print(r, "|", repr(t))
