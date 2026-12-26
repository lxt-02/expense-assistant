# Expense Assistant

Backend của trợ lý chi tiêu qua Zalo Bot: người dùng nhắn "ăn trưa 45k", bot ghi vào sổ. Trang web (dự án riêng) dùng API ở đây để xem sổ, biểu đồ và ngân sách.

Java 21, Spring Boot 4, PostgreSQL 17, Spring AI (Gemini).

## Chạy thử, không cần bot thật

Cách 1, chỉ cần Docker:

```
docker compose up --build
```

Cách 2, chạy trong IntelliJ: bật database bằng `docker compose up db` (hoặc dùng PostgreSQL có sẵn, xem phần Cấu hình), rồi chạy `ExpenseAssistantApplication`.

API chạy ở `http://localhost:8080`. Hồ sơ `dev` có sẵn:

- Người dùng `dev@localhost` và quản trị `admin@localhost`, mật khẩu đều là `dev-password`.
- Zalo giả lập: mở `requests/zalo-simulator.http` và bấm nút chạy. Người dùng Zalo `dev-zalo` đã liên kết với `dev@localhost`.
- Email không gửi đi mà hiện ở `http://localhost:8080/dev/mails`.

## Cấu hình

Đặt biến môi trường, hoặc tạo file `config/application.yml` cạnh `pom.xml`. File này nằm trong `.gitignore`. Không ghi token hay khóa vào `src`.

| Biến | Ý nghĩa |
| --- | --- |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Database, mặc định `localhost:5432/expense`, `expense`/`expense` |
| `ZALO_MODE` | `simulator` (mặc định), `polling` hoặc `webhook` |
| `ZALO_BOT_TOKEN` | Token của bot, cần cho `polling` và `webhook` |
| `ZALO_WEBHOOK_SECRET` | Tự đặt, ít nhất 8 ký tự, cần cho `webhook` |
| `ZALO_WEBHOOK_URL` | Ví dụ `https://example.com/webhooks/zalo`. Có thì ứng dụng tự đăng ký webhook |
| `ZALO_BOT_NAME`, `ZALO_BOT_URL` | Tên và link bot hiện trên trang liên kết |
| `GEMINI_API_KEY` | Không có thì bot chỉ dùng bộ luật |
| `WEB_URL` | Địa chỉ trang web, dùng trong link của email |
| `ADMIN_EMAIL` | Tài khoản xác nhận email này sẽ là quản trị |
| `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`, `MAIL_FROM` | Máy chủ gửi email |

Ví dụ `config/application.yml` để dùng bot thật trên máy cá nhân:

```yaml
app:
  zalo:
    mode: polling
    bot-token: "..."
  ai:
    api-key: "..."
```

Với `polling`, ứng dụng tự hỏi Zalo có tin mới không nên không cần địa chỉ công khai. Ứng dụng sẽ xóa webhook đang đặt ở bot, vì Zalo không cho dùng cả hai cách cùng lúc.

## Chạy trên máy chủ

Đặt `SPRING_PROFILES_ACTIVE=prod` sau một reverse proxy có HTTPS. Hồ sơ `prod` tắt giả lập, dùng webhook và bắt buộc có máy chủ email.

## Kiểm thử

```
mvn verify
```

Cần Docker để Testcontainers mở PostgreSQL. Lệnh này cũng kiểm tra độ phủ ít nhất 90% ở các lớp đọc tiền và ngày. Báo cáo nằm ở `target/site/jacoco/index.html`.

Đo tốc độ webhook bằng k6: xem đầu file `load-test/webhook.js`.

## Mã nguồn

| Package | Việc |
| --- | --- |
| `account`, `security`, `user` | Đăng ký, đăng nhập, phiên, xóa tài khoản |
| `link` | Mã liên kết Zalo |
| `zalo` | Hàng đợi tin nhận và tin gửi, hạn mức tháng; `api` nói chuyện với Zalo, `simulator` là bản giả lập |
| `conversation` | Quyết định ghi gì và trả lời gì |
| `parser` | Bộ luật đọc tiền, ngày, câu hỏi |
| `ai`, `evaluation` | Gemini và bộ đánh giá 60 tin |
| `ledger`, `category`, `budget`, `statistics`, `report` | Sổ, danh mục, ngân sách, thống kê, tổng kết tuần |
| `admin` | Hạn mức, sự kiện lỗi, số đo |

Muốn tra một tin: lấy mã theo dõi ở màn hình quản trị hoặc cột `trace_id`, rồi tìm mã đó trong nhật ký. Nhật ký không chứa nội dung tin, số tiền hay token.
