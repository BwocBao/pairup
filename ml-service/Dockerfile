# ml-service: chấm điểm độc hại cho tin nhắn bị báo cáo (FastAPI). Xem docs/ml-service.md.
# Ảnh CHỈ chứa mã; file mô hình (.pkl, ~14 MB, không nằm trong Git) được gắn vào /models bằng volume (xem docker-compose).
FROM python:3.11-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    MODELS_DIR=/models

WORKDIR /srv

# Cài thư viện trước (lớp này được Docker lưu lại, sửa mã không phải cài lại)
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY app ./app

# Không chạy bằng root
RUN useradd --system --uid 10001 mlsvc
USER mlsvc

EXPOSE 8000

# Healthy khi mô hình đã nạp xong (/health trả 503 nếu thiếu file mô hình)
HEALTHCHECK --interval=10s --timeout=3s --start-period=20s --retries=5 \
    CMD python -c "import urllib.request,sys; sys.exit(0 if urllib.request.urlopen('http://127.0.0.1:8000/health', timeout=2).status == 200 else 1)"

# MỘT tiến trình: mô hình nạp một lần trong RAM; ml-service chỉ gọi từ mạng nội bộ (không mở cổng ra ngoài)
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
