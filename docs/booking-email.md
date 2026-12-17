# Email xác nhận đặt phòng

Khách đăng ký bằng email và dùng địa chỉ này để nhận xác nhận. Trong **Tài khoản → Đổi email nhận thông tin**, khách có thể nhập hai lần một địa chỉ khác và xác nhận bằng mật khẩu SmartHotel. Muốn bỏ liên kết, nhập lại email đăng nhập. Địa chỉ liên kết hiển thị một phần và không thay đổi định danh đăng nhập. Hệ thống chưa xác minh quyền sở hữu hộp thư bằng OTP.

## Cấu hình

- Bật `CONFIRMATION_MAIL_ENABLED=true` sau khi đã cấu hình `CONFIRMATION_MAIL_FROM`, `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME` và `SPRING_MAIL_PASSWORD` cho backend.
- Với SMTP có xác thực và STARTTLS trên cổng 587, đặt các biến `SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH`, `SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE`, `SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED` và `SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_CHECKSERVERIDENTITY` thành `true`. Chỉ sử dụng tài khoản gửi do khách sạn quản lý. Không lưu bí mật trong Git hoặc biến Vite.
- Dùng `CHECK_IN_SIGNING_SECRET` ngẫu nhiên riêng, tối thiểu 32 ký tự, giữ nguyên qua các lần khởi động và trên các máy chủ cùng hệ thống. Khi bỏ trống, ứng dụng tiếp tục tạo khóa QR từ khóa JWT. Đổi khóa làm QR cũ mất hiệu lực. Khách có thể mở lại mã trong **Kỳ nghỉ của tôi**.
- Khi tắt SMTP, khách vẫn xem được QR trên web. Trước khi bật lần đầu, kiểm tra thư đang chờ gửi có địa chỉ nhận, nhất là khi dùng dữ liệu demo.

## Thời điểm gửi và kiểm tra

1. Khi booking từ `PENDING_PAYMENT` sang `CONFIRMED`, PostgreSQL lưu địa chỉ nhận cùng giao dịch. Việc đổi email sau đó không chuyển hướng thư đã xếp hàng. Mỗi booking có tối đa một hàng trong `booking_confirmation_mail`.
2. Tiến trình gửi kiểm tra thanh toán `SUCCEEDED` khớp tiền phải trả, khách chưa nhận phòng và kỳ nghỉ còn hiệu lực. Thư có thông tin thanh toán, QR trong nội dung và PDF kèm QR. Mã này dùng chung quy tắc kiểm tra tại quầy với mã trên web.
3. Trước V16, các hàng chưa ghi địa chỉ không tự động gửi. Sau khi bật SMTP, chủ booking còn đủ điều kiện có thể chọn **Gửi email xác nhận** một lần tại trang chi tiết kỳ nghỉ. Thao tác này không nhận địa chỉ tùy ý từ trình duyệt.
4. Mặc định hệ thống kiểm tra hàng đợi mỗi 10 giây. Khi lỗi, thử lại sau 5 phút, tối đa 5 lần. Thanh toán vẫn giữ nguyên. Trạng thái `SENT` chỉ xác nhận máy chủ thư đã tiếp nhận. Cần kiểm tra hộp thư đến hoặc spam để xác nhận nhận thư thực tế.
5. Kiểm thử bằng một booking mới trên môi trường thử nghiệm, tải PDF, quét QR từ thư và đối chiếu đúng mã booking, thời gian và số tiền. Không đưa bản xác nhận, email khách hay QR còn hiệu lực vào Git.
