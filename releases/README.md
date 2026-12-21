# Bản phát hành APK — Kaiser Hub

- **Tệp APK:** `kaiser-hub-debug.apk` (bản Debug, ~27 MB, ký bằng `debug.keystore` của AI Studio).
- **Bao gồm:**
  - Giao diện cấu hình **Kaiser Bot Hub** và chạy Telegram Bot cục bộ nền.
  - Chuỗi dự phòng tự động theo vòng khi lỗi `503`/`504`/timeout: `gemini-helium → gemini-4-neon → gemini-4-carbon → gemini-4-hydrogen → gemini-3.5-flash-lite` (trong cùng 1 dự án).
  - Cài đặt dynamic tool repo / skills từ GitHub (`/install <url>`).
  - Bảng theo dõi hạn mức và nhập khóa dự án thủ công.

## Cách cài đặt trên Android
1. Mở tệp `kaiser-hub-debug.apk` trên GitHub rồi nhấn **Download raw file**.
2. Mở tệp vừa tải trên điện thoại Android và cho phép cài đặt từ nguồn không xác định (nếu được hỏi).
3. Nếu đã cài bản cũ ký bằng cùng `debug.keystore`, Android sẽ cập nhật trực tiếp; nếu báo xung đột chữ ký, hãy gỡ bản cũ trước khi cài lại.
