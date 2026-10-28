# Đóng gói backend thành một ảnh Docker: người dùng chỉ cần Docker, KHÔNG cần cài Java hay Maven.
# Dùng qua deploy/docker-compose.yml (xem hướng dẫn ở đầu file đó).
#
# Hai giai đoạn: (1) dựng file .jar bằng Maven + JDK, (2) chép .jar vào ảnh chỉ có JRE cho nhẹ.

# ---------- Giai đoạn 1: dựng ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
COPY src src
# Bộ nhớ đệm cho thư viện Maven (--mount=type=cache): lần dựng sau không phải tải lại cả trăm MB.
# -DskipTests: không chạy test lúc đóng gói (test cần Docker riêng, chạy ngoài bằng ./mvnw test).
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -DskipTests package

# ---------- Giai đoạn 2: chạy ----------
FROM eclipse-temurin:17-jre
WORKDIR /app
# Không chạy bằng quyền root trong container
RUN useradd --system --create-home pairup
USER pairup
COPY --from=build /build/target/*.jar app.jar
EXPOSE 8080
# Tự co giãn bộ nhớ theo giới hạn của container (mặc định JVM chỉ lấy 1/4)
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
