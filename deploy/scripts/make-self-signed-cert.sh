#!/usr/bin/env bash
# Tạo chứng chỉ HTTPS TỰ KÝ để THỬ trên máy (trình duyệt và app sẽ báo "không tin cậy": bình thường, chỉ dùng thử).
# Máy chủ thật dùng chứng chỉ Let's Encrypt (xem docs/deploy.md), KHÔNG dùng file này.
#
# Dùng:  deploy/scripts/make-self-signed-cert.sh [tên-máy]        (mặc định localhost)
# Kết quả: deploy/certs/fullchain.pem và deploy/certs/privkey.pem (thư mục certs đã bị .gitignore chặn).
set -euo pipefail

# Git Bash trên Windows tự đổi chuỗi bắt đầu bằng "/" (như "/CN=...") thành đường dẫn Windows và làm hỏng -subj, nên tắt việc đổi đó.
# Đổi lại, phải tự đưa đường dẫn tệp về dạng Windows (cygpath) vì openssl bản Windows không hiểu "/d/dev/...". Trên Linux không có cygpath nên giữ nguyên.
export MSYS_NO_PATHCONV=1

NAME="${1:-localhost}"
DIR="$(cd "$(dirname "$0")/.." && pwd)/certs"
mkdir -p "$DIR"
if command -v cygpath >/dev/null 2>&1; then
  DIR="$(cygpath -m "$DIR")"
fi

# Lỗi của openssl phải hiện ra (trước đây bị giấu nên script im lặng tạo ra thư mục rỗng).
if ! OUT="$(openssl req -x509 -newkey rsa:2048 -nodes -days 30 \
      -keyout "$DIR/privkey.pem" -out "$DIR/fullchain.pem" \
      -subj "/CN=$NAME" -addext "subjectAltName=DNS:$NAME" 2>&1)"; then
  echo "openssl lỗi:" >&2
  echo "$OUT" >&2
  exit 1
fi

# Chắc chắn hai tệp đã thật sự được tạo
[ -s "$DIR/fullchain.pem" ] && [ -s "$DIR/privkey.pem" ] || { echo "Không thấy tệp chứng chỉ trong $DIR" >&2; exit 1; }

echo "Đã tạo chứng chỉ tự ký cho '$NAME' (hạn 30 ngày) trong: $DIR"
