# Hotel PMS Mini

> Bản tích hợp Sprint 3–4 bổ sung Loyalty/Voucher, Admin quản lý phòng và ảnh, lịch giá, Floor Map, báo cáo, Booking Timeline và yêu cầu nhận phòng online. Xem [phân công, tích hợp và hướng dẫn nghiệm thu](docs/sprint34-integration.md). VNPay và SMTP có cấu hình sandbox riêng.

Monorepo cho đồ án quản lý một khách sạn. Nguyễn Ngọc Bảo Long phụ trách kỹ thuật và tích hợp. Kế hoạch chia 4 sprint, 5 thành viên; ưu tiên hoàn thành các việc P0 trước.

## Cấu trúc

```text
backend/                 Spring Boot API, Java 21, PostgreSQL, Flyway
  src/main/java/com/hotelpms/
    auth/                Tài khoản, role, customer profile, JWT
    room/                RoomType, PhysicalRoom, RoomBlock, availability
    booking/             Booking, hold, trạng thái và job
    pricing/             Quote, giá và discount snapshot
    payment/             Thanh toán demo, VNPay Sandbox và email xác nhận
    analytics/           Tổng hợp đặt phòng và thanh toán theo kỳ
    report/              Danh sách theo ngày và CSV lịch đặt phòng
    loyalty/             Điểm và hạng khách hàng
    shared/              Cấu hình và thành phần dùng chung
  src/main/resources/db/migration/  Migration SQL theo thứ tự Flyway
frontend/                React + TypeScript + Vite
  src/features/           Mã giao diện theo nghiệp vụ
  src/shared/api/         API client dùng chung
docs/                    Quy ước kiến trúc, API, cộng tác
compose.yaml             PostgreSQL + backend + frontend cho demo
```

Backend có đăng ký/đăng nhập JWT và `/api/v1/auth/me`. Frontend có cổng khách và Staff/Admin, tìm phòng/quote thật, hold 15 phút, thanh toán VNPay Sandbox khi đã cấu hình, lịch sử giao dịch và PDF. Trang `/account` đọc điểm, chi tiêu, hạng và lịch sử tích điểm từ database. Booking đã thanh toán và hoàn tất được cộng điểm một lần. Admin quản lý phòng/ảnh tại `/admin/rooms`, giá tại `/admin/rate-calendar`, báo cáo tại `/admin/analytics`, CSV lịch tại `/admin/booking-export`. Staff dùng lịch, tra cứu/theo ngày, `/staff/room-blocks`, `/staff/rooms` và `/staff/check-in-requests`. Customer mở chi tiết từ Kỳ nghỉ của tôi để xem Timeline và gửi giờ đến. Hướng dẫn [Concierge, FAQ và chat với nhân viên](docs/support-concierge.md). Cấu hình VNPay/SMTP và giới hạn nghiệm thu có trong [bàn giao tích hợp](docs/sprint34-integration.md).

## Chạy cả hệ thống bằng một lệnh

Customer còn có thể đổi 50/100/200 điểm lấy mã giảm 400.000/1.000.000/2.200.000 VND tại `/account`, rồi nhập mã 6 ký tự ở bước thanh toán. Mã giảm trên giá sau hạng, số phải trả thấp nhất 0 VND. Chi tiết và migration V3: [đổi điểm lấy mã giảm giá](docs/loyalty-vouchers.md).

Cần Docker Desktop/Engine với Compose v2 đang chạy. Tại gốc repository:

```sh
docker compose up --build -d --wait
```

Mở [web đăng nhập](http://localhost:5173/login). Tài khoản seed gồm `customer@hotel-pms.test`, `staff@hotel-pms.test` và `admin@hotel-pms.test`. Mật khẩu demo trên database mới là `123456`. Database cũ giữ nguyên mật khẩu đã đặt.

Compose dùng named volume `postgres_data` để giữ dữ liệu. `docker compose stop` hoặc `docker compose down` không xóa dữ liệu. Muốn chạy lại: dùng lệnh `up` ở trên. `.env.example` chứa cấu hình demo công khai, sao chép sang `.env` khi cần đổi port/mật khẩu. Nếu đang chạy local riêng, dừng các server đó hoặc đổi `WEB_PORT`, `API_PORT`, `POSTGRES_PORT` để tránh trùng port. Backend dùng Flyway và `ddl-auto=validate`, không tạo lại bảng mỗi lần chạy.

Kịch bản demo, kiểm thử, giới hạn và cách xem log: [hướng dẫn Sprint 3–4](docs/sprint34-long-handover.md).

Hướng dẫn chạy server và tạo Admin đầu tiên có trong [Triển khai](docs/deployment.md).

## Chạy local

Yêu cầu: Java 21+, Node.js 22.12+, Docker Compose. Repo có Maven Wrapper nên không cần cài Maven.

1. Sao chép `.env.example` thành `.env` nếu muốn đổi cấu hình PostgreSQL. Giá trị mặc định chỉ dành cho local.
2. Chạy `docker compose up -d postgres` tại gốc repo.
3. Chạy backend: `cd backend` rồi `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev` (PowerShell dùng `.\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=dev'`). API ở `http://localhost:8080/actuator/health`.
4. Chạy frontend ở terminal khác: `cd frontend`, `npm ci`, `npm run dev`. Mở địa chỉ Vite in ra, thường là `http://localhost:5173`.

Backend mặc định dùng `jdbc:postgresql://localhost:5432/hotel_pms`, user `hotel_pms`, password `hotel_pms_dev`. Có thể đổi qua `DB_URL`, `DB_USER`, `DB_PASSWORD`. File `.env` ở gốc dành cho Compose; backend đọc biến môi trường của terminal chạy Java. Frontend dev server proxy `/api` và `/actuator` sang backend. Khi dùng API ở host khác, đặt `VITE_API_BASE_URL` trong `frontend/.env.local`.

Không có Docker/PostgreSQL: đặt `$env:DB_EMBEDDED='true'` trong PowerShell backend rồi chạy profile `dev` như trên. Embedded PostgreSQL tự chọn port trống (đổi bằng `DEV_POSTGRES_PORT`), tạo dữ liệu tạm mới mỗi lần chạy; API vẫn ở port 8080. Muốn lưu dữ liệu qua các lần chạy, dùng Compose hoặc PostgreSQL riêng. Xem [hướng dẫn chi tiết và cách chạy test](docs/sprint1-stabilization.md).

Profile `dev` tạo ba tài khoản: `customer@hotel-pms.test`, `staff@hotel-pms.test`, `admin@hotel-pms.test`; mật khẩu demo chung là `123456`. Có thể đổi bằng `DEMO_SEED_PASSWORD` trước lần seed đầu tiên, hoặc tắt bằng `DEMO_SEED_ENABLED=false`. Seeder không ghi đè tài khoản đã tồn tại. Ngoài `dev`, phải cung cấp `JWT_SECRET` ngẫu nhiên dài ít nhất 32 ký tự; không có mật khẩu hay signing key mặc định cho môi trường đó.

## Kiểm tra trước PR

```text
backend:  ./mvnw verify       (Windows: .\mvnw.cmd verify)
frontend: npm ci && npm run lint && npm test && npm run build
```

Trong CI, job `compose-demo` tạo booking và thanh toán demo trên PostgreSQL riêng của lần chạy. Job khởi động lại stack, sao lưu bằng `pg_dump`, rồi dùng `pg_restore` để phục hồi vào database thứ hai. API đọc lại cùng mã booking, số tiền đã xác nhận, PDF và ảnh bìa ở cả hai lần kiểm tra. Kết quả nằm trong bước “Verify persisted booking, PDF and cover image after restart and restore”.

Backend test dùng PostgreSQL 17 tạm thời qua embedded-postgres, tự khởi động và dừng nên không cần Docker để chạy test. CI dùng PostgreSQL service qua `TEST_DB_URL`, `TEST_DB_USER`, `TEST_DB_PASSWORD`. Các test kiểm tra migration, entity, seed, đăng ký/đăng nhập, email trùng đồng thời và token sai/hết hạn. Cần mạng ở lần đầu để Maven tải thư viện và binary PostgreSQL.

Xem [schema và quy ước đặt tên DB](docs/database.md), [kiến trúc](docs/architecture.md), [hợp đồng API](docs/api-contract.md), [phân công](docs/ownership.md) và [quy trình cộng tác](docs/contributing.md) trước khi bắt đầu task. File kế hoạch Excel là nguồn phân công và tiêu chí hoàn thành; các file `docs/` ghi quyết định kỹ thuật để code giữa các module khớp nhau.

