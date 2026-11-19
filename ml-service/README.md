# ml-service

Bộ phân loại tin nhắn độc hại (tiếng Anh và tiếng Việt) cho báo cáo người dùng. Chỉ là gợi ý cho admin. Mô hình, kết quả đo, giới hạn và cách vận hành: [../docs/ml-service.md](../docs/ml-service.md).

```
app/pipeline.py   bộ đoán ngôn ngữ -> mô hình Anh hoặc Việt -> ngưỡng riêng (THRESHOLDS)
app/main.py       FastAPI: POST /classify, GET /health
tests/            pytest (test cần mô hình sẽ tự bỏ qua nếu thiếu models/)
machine-learning.ipynb   huấn luyện, đo đạc, lưu mô hình vào models/
models/           file .pkl (KHÔNG nằm trong Git; xem docs/ml-service.md mục 7 và 8)
data/             dữ liệu huấn luyện (KHÔNG nằm trong Git)
```

## Chạy thử

```powershell
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements-dev.txt
python -m pytest -q                      # cần models/ để chạy đủ
python -m uvicorn app.main:app --port 8000
```

Gọi thử: `POST http://localhost:8000/classify` với `{"texts": ["You are an idiot", "Cảm ơn bạn nhiều nhé"]}`.

## Docker

```powershell
docker build -t pairup-ml-service .
docker run --rm -p 8000:8000 -v "${PWD}\models:/models:ro" pairup-ml-service
```

Ảnh chỉ chứa mã; file mô hình gắn vào `/models` bằng volume. Trong Docker Compose, xem `deploy/docker-compose*.yml`.
