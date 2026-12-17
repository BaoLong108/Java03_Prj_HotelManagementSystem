# Revenue analytics và check-in online

## Audit

- Baseline `776cf10` trên `BaoLong` với Floor Map và Rate Calendar đang ở working tree.
- Java 21, Spring Boot 4.1.1, PostgreSQL/Flyway và React/TypeScript. JWT lấy vai trò từ DB.
- Payment demo lưu số tiền tại thời điểm thanh toán. DB giới hạn một giao dịch thành công cho mỗi booking. PDF xác nhận đọc số tiền snapshot.
- Booking có các mốc tạo, xác nhận, hết hạn, hủy và hoàn tất. Scheduler hoàn tất booking đã thanh toán khi đến giờ kết thúc. Chưa có sự kiện nhận/trả phòng thực tế, lịch sử trạng thái phòng hoặc hoàn tiền.
- Thực hiện trên working tree hiện tại. Chỉ dùng bản ghi QA riêng khi kiểm thử ghi dữ liệu.

## Analytics

Admin mở `/admin/analytics`. Các API `GET /api/v1/admin/analytics`, `GET /api/v1/admin/analytics/room-types` và `GET /api/v1/admin/analytics/export.csv` yêu cầu ADMIN. Báo cáo và CSV dùng `from`, `to` (bao gồm hai ngày) và `roomTypeId` tùy chọn, tối đa 366 ngày theo giờ Việt Nam.

| Chỉ số | Cơ sở tính |
| --- | --- |
| Đơn đặt phòng và phân bố trạng thái | Ngày tạo đơn, trạng thái tại thời điểm truy vấn. |
| Tỷ lệ hủy | Số đơn hiện đã hủy chia tổng số đơn cùng kỳ tạo. |
| Xu hướng hủy | Ngày ghi nhận hủy, gồm cả đơn được tạo trước kỳ. |
| Lượng thanh toán demo | `requested_amount` của giao dịch DEMO thành công trong kỳ thanh toán. Booking hủy sau khi thanh toán vẫn có sự kiện demo trong lịch sử. |
| Giá trị đặt phòng xác nhận | Phần thanh toán demo trong kỳ thuộc các đơn hiện xác nhận hoặc hoàn tất. |
| Ưu đãi và giá trị bình quân | Ưu đãi lấy từ snapshot của booking đã thanh toán demo. Bình quân bao gồm cả đơn được tất toán 0 ₫. |
| Phân bố hạng thành viên | Hạng hiện tại của khách có đơn tạo trong kỳ, mỗi khách tính một lần. |
| Tỷ lệ đêm đã đặt (ước tính) | Số đêm có booking xác nhận/hoàn tất và thanh toán thành công trên số đêm có thể bán ước tính. Mỗi phòng và ngày chỉ tính một lần. |

Ước tính sức chứa dùng phòng và hạng đang hoạt động, phòng tồn tại trước giờ nhận 12:00, và lịch chặn có hiệu lực chồng với khoảng 12:00–10:00 ngày sau. Ngày trả phòng là cận loại trừ của kỳ lưu trú. Trạng thái phòng và phân phòng được đọc theo bản ghi hiện tại. Bản ghi chưa đủ để suy ra công suất lưu trú thực tế, ADR, RevPAR, khoản hoàn tiền hoặc doanh thu đã ghi nhận. So sánh lượng thanh toán demo chỉ hiện khi cả hai kỳ cùng độ dài có giao dịch thành công và kỳ đang xem đã kết thúc. CSV xuất các chuỗi theo ngày, dùng chung bộ lọc và phép tổng hợp với dashboard.

## Timeline và yêu cầu nhận phòng

| API | Quyền và dữ liệu |
| --- | --- |
| `GET /api/v1/bookings/{code}/timeline` | CUSTOMER sở hữu booking. Trả snapshot, hạng phòng, ảnh bìa hiện tại, trạng thái thanh toán, mốc đã ghi nhận và tối đa 50 yêu cầu gần nhất. |
| `POST /api/v1/bookings/{code}/check-in-requests` | CUSTOMER sở hữu booking. Gửi `estimatedArrival` theo giờ địa phương dạng ISO, `earlyCheckInRequested` tùy chọn, `arrivalNote` tối đa 500 ký tự. |
| `POST /api/v1/bookings/{code}/check-in-requests/{id}/cancel` | CUSTOMER sở hữu booking, yêu cầu vẫn chờ xử lý. |
| `GET /api/v1/staff/check-in-requests` | STAFF/ADMIN. Lọc bằng `status`, `code`, `page` từ 0 và `size` tối đa 50. |
| `GET /api/v1/staff/check-in-requests/{id}` | STAFF/ADMIN. Chi tiết và dấu vết xử lý, giới hạn ở trường nghiệp vụ. |
| `POST /api/v1/staff/check-in-requests/{id}/review` | STAFF/ADMIN. `decision` là `APPROVED` hoặc `REJECTED`. Từ chối cần `rejectionReason` tối đa 300 ký tự. |

Mặc định mở lúc 00:00 theo giờ Việt Nam trước ngày đến 3 ngày. Có thể chỉnh `CHECK_IN_DAYS_BEFORE_ARRIVAL` từ 0 đến 30. Hạn gửi và duyệt là thời điểm trả phòng theo booking. Giờ đến dự kiến phải từ thời điểm hiện tại, từ ngày đến và trước giờ trả phòng. Đến trước giờ nhận trong ngày đến cần chọn đề nghị đến sớm. Giao diện dùng quyết định đủ điều kiện của backend.

Một booking chỉ có một yêu cầu đang chờ hoặc đã duyệt. Khi đã từ chối hoặc khách đã rút, khách có thể gửi lại nếu còn đủ điều kiện. Khi booking không còn xác nhận hoặc đã tới giờ trả phòng, yêu cầu đang chờ hiển thị `INVALIDATED`. Đây là trạng thái suy ra từ booking và thời điểm truy vấn, giữ nguyên lịch sử gửi. Các lệnh ghi dùng cùng khóa booking với thanh toán và scheduler. Nhân viên duyệt kế hoạch đón khách. Booking, phân phòng và scheduler giữ nguyên vòng đời hiện có.

## Nhận và trả phòng tại quầy (V12, V14)

- Tại `/my-bookings/{code}`, chủ booking đọc `GET /api/v1/bookings/{code}/timeline`. Trường `checkIn` gồm `state`, `checkedInAt` và `qrToken`. Hệ thống chỉ cấp mã cho booking đã xác nhận, có thanh toán thành công, chưa trả phòng và chưa nhận phòng. Khách có thể tải ảnh PNG từ trước giờ đến.
- `CheckInPass.issue` ký định danh bằng HMAC với khóa dẫn xuất riêng. Chữ ký gắn với mã đặt phòng, lần xác nhận và giờ trả phòng. Mã QR không chứa tên, email, số điện thoại hoặc JWT. Khi đổi khóa ký, khách mở lại trang chi tiết để lấy mã mới.
- Mở `/staff/quick-check-in` bằng Staff hoặc Admin. Camera cần HTTPS hoặc địa chỉ loopback và quyền của trình duyệt. Ảnh được giải mã ngay trong trình duyệt. Khi khách không mang ảnh, nhập mã đặt phòng. Xác minh danh tính tại quầy trước khi giao phòng.
- `POST /api/v1/staff/quick-check-in/lookup` và `POST /api/v1/staff/quick-check-in/confirm` đều nhận đúng một trong hai trường JSON `qrToken` hoặc `bookingCode`. Không lưu ảnh, không đưa mã QR lên URL. Trả tên khách, mã đặt phòng, hạng, số phòng, số khách, thời gian và các trạng thái. Lỗi sai QR trả 400, xác nhận không hợp lệ hoặc trùng trả 409.
- `QuickCheckInService.confirm` kiểm tra lại sau khi khóa booking và phòng vật lý. Chỉ chấp nhận `CONFIRMED` đã thanh toán `SUCCEEDED`, từ 00 giờ ngày đến theo giờ Việt Nam tới trước `endAt`. Phòng phải đang hoạt động và không trùng lượt lưu trú, lịch chặn, đơn xác nhận hoặc giữ chỗ còn hiệu lực. Khi còn khách chưa trả phòng, cả QR và nhập tay đều bị chặn kể cả quá hạn.
- Trước `startAt` trong ngày đến, chọn `earlyReasonCode` (`EARLY_TRANSPORT`, `GUEST_REQUEST`, `HOTEL_ARRANGEMENT` hoặc `OTHER`) và nhập giải trình `reason` dài 10–500 ký tự có chữ. Thiếu một trong hai trả 400. Thời lượng sớm lúc tra cứu tính theo `serverTime`, sau xác nhận tính theo `checkedInAt`. Giữ nguyên giá và thanh toán.
- Admin vào Danh mục phòng → Lịch sử sử dụng phòng tại `/admin/rooms/usage-history`. API chỉ đọc `GET /api/v1/admin/rooms/usage-history` hỗ trợ `roomId`, `room` (số phòng lúc nhận), `customer`, `employee` (người nhận hoặc trả), `booking`, `date` (ngày lưu trú thực tế theo giờ Việt Nam), `type` (`NORMAL` hoặc `EARLY`), `status` (`IN_HOUSE` hoặc `CHECKED_OUT`) và `page` từ 0. Mỗi trang tối đa 20 lượt.
- V15 bổ sung giờ dự kiến và số phòng vào `booking_check_ins`. Bản ghi cũ lấy số phòng và lịch tại lúc nâng cấp. Mục nhận sớm cũ giữ nguyên ghi chú và có mã `LEGACY`. Không suy đoán nhóm lý do.
- Khóa chính `booking_check_ins.booking_id` giới hạn một lần nhận phòng. Ghi nhận phòng và chuyển yêu cầu còn chờ sang `INVALIDATED` trong cùng giao dịch. Yêu cầu đã duyệt vẫn được giữ để đối chiếu. Không cho gửi thêm sau khi nhận phòng.
- Xác nhận xong, timeline có mốc `CHECKED_IN`. Booking vẫn là `CONFIRMED`. Trong lúc khách chưa trả phòng, scheduler và API hoàn tất thủ công đều không được hoàn tất booking hoặc cộng điểm.
- Staff và Admin mở `/staff/stays`. API `GET /api/v1/staff/stays?date=YYYY-MM-DD` trả lịch theo ngày, bỏ ngày để xem hôm nay. Lịch hôm nay luôn bao gồm các lượt chưa trả quá hạn. Lịch đến và lịch đi lọc theo ngày dự kiến. Trạng thái và giờ thực tế phản ánh thông tin hiện tại.
- `POST /api/v1/staff/stays/check-out` nhận `bookingCode` và `reason` (bắt buộc sau giờ trả, tối đa 500 ký tự). Khi nhân viên xác nhận trả phòng, hệ thống ghi `CHECKED_OUT`, hoàn tất booking, cộng điểm theo số tiền thực trả và xét hạng ngay trong cùng giao dịch, kể cả trả sớm. Nếu thanh toán không khớp thì giao dịch bị hủy. Mỗi booking chỉ được cộng điểm một lần. Hạng mới áp dụng cho lần báo giá sau. Không tự tính phụ phí.
- Với dữ liệu trước V14, đối chiếu các lượt nhận chưa có giờ trả tại quầy trước khi giao phòng. Không suy diễn giờ trả từ ngày kết thúc đặt phòng.

### Quét QR trên điện thoại

Mở trang nhận phòng nhanh bằng tài khoản Staff hoặc Admin qua HTTPS đáng tin cậy. Dùng chức năng cài ứng dụng hoặc thêm vào màn hình chính của trình duyệt. Biểu tượng Lễ tân mở thẳng vào trang quét. Cho phép camera, quét mã trên thiết bị của khách, đối chiếu giấy tờ rồi xác nhận. Cần kết nối đến backend. Ứng dụng không lưu hồ sơ khách để thao tác ngoại tuyến.

Với Android và máy tính chạy local, có thể kết nối USB và dùng [Chrome DevTools Port forwarding](https://developer.chrome.com/docs/devtools/remote-debugging/local-server/). Trong `chrome://inspect/#devices` trên máy tính, chuyển cổng thiết bị `5173` đến `localhost:5173` (đổi cả hai cổng nếu frontend chạy ở cổng khác). Mở `http://localhost:5173/staff/quick-check-in` trên điện thoại. Giữ kết nối USB khi thử, tắt gỡ lỗi USB sau khi thử xong. URL ngrok dành riêng cho IPN của VNPay.

Kiểm thử backend bằng `mvnw.cmd test -Dtest=CheckInIntegrationTest` trong `backend`. Trong `frontend`, chạy `node --experimental-strip-types --test tests/quickCheckIn.test.mjs tests/arrivals.test.mjs`. Để kiểm thử thủ công, mở hai hồ sơ trình duyệt riêng cho Customer và Staff, quét cùng ảnh lần thứ hai và kiểm tra hệ thống hiển thị đã nhận phòng.

## Checkpoint ban đầu (V6)

- Backend mới tại `com.hotelpms.analytics` và `com.hotelpms.booking.checkin`. Bổ sung V6, cấu hình cửa sổ yêu cầu, truy vấn PaymentAttempt và quyền API.
- Frontend mới tại `features/analytics` và `features/checkin`. Điều hướng qua Admin, Staff và chi tiết trong Kỳ nghỉ của tôi.
- Analytics 2 test, Check-in/Timeline 9 test. Maven verify 309/309, frontend 108/108, lint và production build thành công.
- PostgreSQL 17.10 trên database QA riêng đã áp dụng V1–V6. Spring Boot và Vite preview khởi động thành công.
- Browser QA xác minh Admin đổi kỳ báo cáo, Customer gửi giờ đến 14:00, Staff duyệt, Customer tải lại và thấy đã duyệt. Booking vẫn `CONFIRMED`. Timeline một cột ở 390 px.
- Đối chiếu DB và API. Hai đơn được tạo, một thanh toán demo thành công, một đơn chờ. Snapshot 2.500.000 ₫ giảm 250.000 ₫ theo hạng và 400.000 ₫ voucher, thanh toán 1.850.000 ₫. Gửi lại khóa thanh toán không tăng số giao dịch. PDF trả 200, CSV khớp số liệu. Đổi giá thử làm báo giá mới thành 2.700.000 ₫, snapshot và KPI cũ giữ 1.850.000 ₫. Giá QA đã được trả về giá trước thử.
- Kiểm tra quyền thực tế. Customer/Staff truy cập Analytics trả 403. Customer duyệt yêu cầu trả 403. Customer khác đọc timeline trả 404.
