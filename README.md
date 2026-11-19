# pairup
PairUp - Ứng dụng luyện nói tiếng anh cho người Việt (Android + Spring Boot)

| Thư mục | Nội dung |
|---|---|
| `android/` | Ứng dụng Android (Java). Hướng dẫn ghép nối: [docs/android-guide.md](docs/android-guide.md) |
| `backend/` | Spring Boot (PostgreSQL, Redis, Flyway). Swagger: `http://localhost:8080/swagger-ui.html` |
| `admin-web/` | Web admin (React). Xem [docs/admin-web.md](docs/admin-web.md) |
| `ml-service/` | Bộ phân loại tin nhắn độc hại (Python, FastAPI) cho báo cáo; gợi ý điểm cho admin. Xem [docs/ml-service.md](docs/ml-service.md) |
| `deploy/` | Docker Compose chạy trọn bộ: `docker compose -f deploy/docker-compose.yml up -d --build` (thử trên máy); bản chạy thật xem [docs/deploy.md](docs/deploy.md) |
| `docs/` | [android-guide.md](docs/android-guide.md) (app gọi API nào, đã nối đến đâu), [websocket.md](docs/websocket.md) (kênh thời gian thực), [messaging.md](docs/messaging.md) (RabbitMQ và hộp thư đi cho việc nền), [admin-web.md](docs/admin-web.md), [ml-service.md](docs/ml-service.md), `swagger.json` (bản chụp API; bản đang chạy luôn đúng hơn) |
