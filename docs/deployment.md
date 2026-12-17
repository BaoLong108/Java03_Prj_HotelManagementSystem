# Triển khai Hotel PMS bằng Docker Compose

Bản triển khai dùng Java 21, PostgreSQL 17, Flyway và frontend React được Nginx phục vụ. Dùng Docker Engine và Compose 2.24.4 trở lên để chạy hai tệp Compose cùng nhau.

## Chuẩn bị cấu hình

- Tạo `.env.production` từ `.env.example` và giữ file này trên server với quyền đọc giới hạn. Cấu hình `POSTGRES_DB`, `POSTGRES_USER` và `POSTGRES_PASSWORD`. Khi gắn lại volume đã khởi tạo, dùng đúng tên database, tài khoản và mật khẩu hiện có. Đổi biến môi trường của container không đổi mật khẩu trong PostgreSQL.
- Đặt `JWT_SECRET` ngẫu nhiên riêng cho môi trường, dài ít nhất 32 ký tự. Đặt `CORS_ALLOWED_ORIGINS` bằng origin HTTPS của website gồm scheme, hostname và cổng nếu khác mặc định. Giá trị origin không có path hoặc dấu gạch chéo cuối.
- Đặt `PMS_POSTGRES_VOLUME` bằng tên volume PostgreSQL đã chuẩn bị cho đợt triển khai. Với hệ thống hiện có, đối chiếu volume đang dùng, tạo bản sao lưu ngoài volume và kiểm thử khôi phục trước khi chạy bản mới. Volume này chứa booking, thanh toán, ảnh phòng, voucher và hội thoại. Profile `prod` tắt seed và thanh toán demo. Migration V11 vô hiệu hóa hai tài khoản mẫu của V2 và giữ ID phục vụ lịch sử. Khi profile production khởi động, backend cũng vô hiệu hóa ba địa chỉ demo chuẩn `@hotel-pms.test` đã tồn tại do khôi phục DB dev. Giữ lại các bản ghi để bảo toàn quan hệ booking và nhật ký.
- Đặt reverse proxy HTTPS trên host trỏ toàn bộ website tới `127.0.0.1` và cổng `WEB_PORT` (mặc định 5173). PostgreSQL và API chỉ nằm trong mạng Compose. Nginx bên trong đã chuyển `/api/`, phục vụ SPA khi tải lại route và hỗ trợ WebSocket Upgrade tại `/api/v1/support/socket`. Reverse proxy ngoài cần giữ Host/Origin và chuyển Upgrade qua HTTP/1.1. Đặt timeout proxy ngoài tối thiểu 75 giây. Client dùng `wss:` trên HTTPS, backend kiểm Origin rồi xác thực JWT trước khi gửi hoặc nhận dữ liệu phiên.
- Giao diện trong image dùng API cùng origin và tắt fixture. Kiểm `/healthz`, `/actuator/health` và tải trực tiếp một route như `/login` qua HTTPS sau khi khởi động. Nếu API và web được đặt ở hai origin khác nhau, cấu hình CORS và giá trị build-time `VITE_API_BASE_URL` tương ứng trước khi build frontend.

## Tạo Admin đầu tiên

1. Tạm đặt `ADMIN_BOOTSTRAP_ENABLED=true` trong `.env.production`. Điền `ADMIN_BOOTSTRAP_EMAIL`, `ADMIN_BOOTSTRAP_NAME` và `ADMIN_BOOTSTRAP_PASSWORD` (tối thiểu 16 ký tự, tối đa 72 byte UTF-8). Server tạo Admin khi khởi động nếu chưa có Admin hoạt động và email chưa được sử dụng.
2. Đăng nhập Admin, vào **Cài đặt** để tạo các tài khoản Staff với mật khẩu riêng. Luồng bootstrap giữ nguyên mật khẩu của Admin cùng email nếu server khởi động lại.
3. Đặt lại `ADMIN_BOOTSTRAP_ENABLED=false`, xóa ba giá trị bootstrap và chạy lại Compose để container backend nhận cấu hình mới.

Profile production trong Compose bật giới hạn xác thực theo IP, 30 lần đăng nhập và 8 lần đăng ký mỗi phút. Đặt proxy HTTPS trước Nginx như phần trên để địa chỉ khách được chuyển đúng qua chuỗi proxy tin cậy.

## Kiểm tra và khởi động

```sh
docker compose --env-file .env.production -p hotel-pms-production -f compose.yaml -f compose.production.yaml config --quiet
docker compose --env-file .env.production -p hotel-pms-production -f compose.yaml -f compose.production.yaml build
docker compose --env-file .env.production -p hotel-pms-production -f compose.yaml -f compose.production.yaml up -d --wait
```

Flyway áp dụng các migration còn thiếu khi backend khởi động. Kiểm log Flyway đến V11 và health sau startup. Giữ lại volume và bản sao lưu khi cập nhật hoặc dừng container. Dùng môi trường kiểm thử với database riêng cho smoke test có tạo dữ liệu. Script `scripts/smoke-demo.mjs` cần thanh toán demo và chỉ phù hợp stack kiểm thử.

## Nghiệm thu qua HTTPS

- Rà lại các hạng phòng, số phòng, ảnh, giá, lịch chặn và FAQ mẫu trước khi mở đặt phòng qua domain.
- Mở `/actuator/health` và `/login`. Kiểm Admin truy cập Cài đặt và Đối soát, Staff xem Dashboard, Customer bị chặn ở các API quản trị.
- Chạy một booking Sandbox từ tìm phòng đến giữ chỗ, áp voucher, thanh toán, nhận IPN hợp lệ và tải PDF. Đối chiếu trạng thái giao dịch, số tiền và snapshot qua lịch sử. Kiểm IPN gửi lại chỉ xác nhận một lần, và giao dịch đến muộn xuất hiện ở mục cần đối soát.
- Ghi kết quả đối soát để lưu người thực hiện, thời điểm và ghi chú. Màn này lưu nhật ký xử lý. Giá trị giao dịch, trạng thái booking và hoạt động hoàn tiền vẫn theo luồng nghiệp vụ hiện hành.
- Gửi một tin chat và kiểm tra WebSocket qua `wss:`. Khởi động lại backend cùng volume PostgreSQL rồi kiểm tra lại booking, ảnh phòng và nhật ký.

## Tích hợp tùy chọn

| Tích hợp | Thiết lập và nghiệm thu |
|---|---|
| VNPay Sandbox | Bật `VNPAY_ENABLED` trên môi trường Sandbox, cấp `VNPAY_TMN_CODE` và `VNPAY_HASH_SECRET` riêng. `VNPAY_RETURN_URL` phải về route HTTPS `/payment-return`. Đăng ký `VNPAY_IPN_URL` là URL HTTPS công khai của `/api/v1/payments/vnpay/ipn` với merchant. IPN được xác minh server-side. Code hiện chỉ hỗ trợ URL gateway Sandbox. |
| AI Concierge | `AI_ENABLED=false` là mặc định. Khi bật, cấu hình `AI_PROVIDER`, `AI_MODEL`, `AI_API_KEY` và `AI_BASE_URL` cho backend. Kiểm riêng FAQ, chuyển sang Staff và WebSocket khi provider tắt. |
| SMTP | Nếu gửi email xác nhận, bật `CONFIRMATION_MAIL_ENABLED`, cấu hình `CONFIRMATION_MAIL_FROM`, `SPRING_MAIL_HOST`, cổng, tài khoản, mật khẩu và TLS. Xem [hướng dẫn kiểm tra email, QR và PDF](booking-email.md). |
