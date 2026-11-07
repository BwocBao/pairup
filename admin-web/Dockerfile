# Web admin PairUp: dựng bằng Node rồi phục vụ file tĩnh bằng nginx. Nginx cũng chuyển tiếp /api tới backend nên web và API CÙNG MỘT địa chỉ
# (không cần CORS, cookie refresh SameSite=Strict hoạt động bình thường).
# Dựng riêng: docker build -t pairup-admin-web ./admin-web   (chạy trong compose thì xem deploy/docker-compose.yml)
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
# Để trống = web gọi chính địa chỉ đang mở (qua nginx). Chỉ đặt khi backend nằm ở địa chỉ khác (khi đó backend phải cho phép địa chỉ web trong ADMIN_ALLOWED_ORIGINS).
ARG VITE_API_BASE=
ENV VITE_API_BASE=$VITE_API_BASE
RUN npm run build

FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
