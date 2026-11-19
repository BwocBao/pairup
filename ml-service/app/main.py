"""API của ml-service (FastAPI): chấm điểm độc hại cho danh sách tin nhắn.

  POST /classify   {"texts": ["...", "..."]}  ->  {"modelVersion": "...", "results": [{"language", "score", "label"}, ...]}
  GET  /health     200 khi mô hình đã nạp xong, 503 nếu chưa (thiếu file mô hình)

Chỉ dùng trong mạng nội bộ (backend gọi, không mở ra ngoài): không có xác thực. Chỉ GỢI Ý cho quản trị viên, không tự khóa ai.
"""
import logging
from contextlib import asynccontextmanager

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

from app.pipeline import MODEL_VERSION, MODELS_DIR, Pipeline, models_available

log = logging.getLogger("ml-service")

MAX_TEXTS = 500   # mỗi yêu cầu tối đa 500 tin (backend gửi tối đa 200 tin của một cuộc trò chuyện)

state: dict = {"pipeline": None}


@asynccontextmanager
async def lifespan(app: FastAPI):
    """Nạp mô hình MỘT lần lúc khởi động. Thiếu file thì vẫn chạy nhưng /health báo 503 và /classify trả 503."""
    if models_available():
        state["pipeline"] = Pipeline()
        log.info("Đã nạp mô hình %s từ %s", MODEL_VERSION, MODELS_DIR)
    else:
        log.error("Thiếu file mô hình trong %s, ml-service chưa dùng được", MODELS_DIR)
    yield
    state["pipeline"] = None


app = FastAPI(title="PairUp ml-service", version=MODEL_VERSION, lifespan=lifespan)


class ClassifyRequest(BaseModel):
    # Mỗi tin một chuỗi; tin dài quá MAX_CHARS bị cắt trong pipeline. Danh sách rỗng là không hợp lệ.
    texts: list[str] = Field(min_length=1, max_length=MAX_TEXTS)


class MessageResult(BaseModel):
    language: str   # "en" hoặc "vi" (ngôn ngữ do bộ đoán chọn)
    score: float    # xác suất độc hại, 0 đến 1
    label: str      # "TOXIC" nếu score >= ngưỡng của ngôn ngữ đó, ngược lại "OK"


class ClassifyResponse(BaseModel):
    modelVersion: str
    results: list[MessageResult]   # cùng thứ tự và cùng số lượng với texts


@app.get("/health")
def health():
    if state["pipeline"] is None:
        raise HTTPException(status_code=503, detail="Mô hình chưa được nạp")
    return {"status": "ok", "modelVersion": MODEL_VERSION}


@app.post("/classify", response_model=ClassifyResponse)
def classify(req: ClassifyRequest):
    pipe = state["pipeline"]
    if pipe is None:
        raise HTTPException(status_code=503, detail="Mô hình chưa được nạp")
    # def thường (không phải async): FastAPI chạy trong bể luồng, nên tính toán CPU không chặn vòng lặp sự kiện
    return ClassifyResponse(modelVersion=MODEL_VERSION, results=pipe.classify(req.texts))
