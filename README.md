# LetsPlay-BE — Backend API Service cho Kèo

> Dịch vụ backend RESTful API & Realtime SSE cho ứng dụng **Let's Play (Kèo)** — nền tảng hỗ trợ nhóm bạn hẹn hò, lập kế hoạch liên tục, bình chọn khung giờ (Borda count), chia tiền minh bạch và lưu giữ kỷ niệm (Moments Album).

[![LetsPlay Backend CI](https://github.com/ttn6996/Let-sPlay-BE/actions/workflows/ci.yml/badge.svg)](https://github.com/ttn6996/Let-sPlay-BE/actions/workflows/ci.yml)
[![Java](https://img.shields.io/badge/Java-17-orange.svg)](https://www.oracle.com/java/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.0-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16%2B-blue.svg)](https://www.postgresql.org/)
[![Flyway](https://img.shields.io/badge/Flyway-Migration%20V1--V18-red.svg)](https://flywaydb.org/)
[![Swagger](https://img.shields.io/badge/OpenAPI-Swagger%20UI-success.svg)](http://localhost:8082/swagger-ui.html)

**Hệ sinh thái Let's Play:** **LetsPlay-BE** | [LetsPlay-FE](https://github.com/ttn6996/Let-sPlay-FE) | [Lets-Play-Spec](https://github.com/NguynNe3110/Lets-Play-Spec)

---

## Mục lục

- [Tổng quan & Vai trò trong hệ thống](#tổng-quan--vai-trò-trong-hệ-thống)
- [Kiến trúc & Tính năng nổi bật](#kiến-trúc--tính-năng-nổi-bật)
- [Tech Stack & Thư viện sử dụng](#tech-stack--thư-viện-sử-dụng)
- [Cấu trúc mã nguồn](#cấu-trúc-mã-nguồn)
- [Cài đặt & Khởi chạy Local](#cài-đặt--khởi-chạy-local)
- [Biến môi trường (.env)](#biến-môi-trường-env)
- [Tài liệu API chính](#tài-liệu-api-chính)
- [Kiểm thử tự động & CI/CD](#kiểm-thử-tự-động--cicd)
- [Triển khai Production (Render / Docker)](#triển-khai-production-render--docker)
- [Nguyên tắc An toàn & Bảo mật](#nguyên-tắc-an-toàn--bảo-mật)

---

## Tổng quan & Vai trò trong hệ thống

**LetsPlay-BE** là dịch vụ xử lý trung tâm, đảm bảo tính nhất quán dữ liệu, tính ẩn danh khi bình chọn và tính đồng bộ theo thời gian thực (realtime) giữa mọi thành viên trong phòng hẹn:

- **Quản lý phòng hẹn (Room Lifecycle):** Tạo phòng, chia sẻ mã mời / QR Code, phân quyền Host & Member, quản lý giai đoạn (`COLLECTING`, `VOTING`, `FINALIZED`, `CANCELLED`).
- **Lập kế hoạch & Khảo sát giờ (Continuous Planning & Availability):** Đề xuất mốc giờ, bình chọn nhiều mốc kèm thảo luận ẩn danh, thuật toán Borda Count gợi ý mốc tối ưu nhất.
- **Sổ chi tiêu & Quyết toán (Shared Expenses & Settlement):** Hỗ trợ nhiều người cùng trả tiền, nhiều người cùng chia, thuật toán tối ưu hóa chuyển tiền và ghi vết lịch sử chỉnh sửa.
- **Lưu trữ đa tầng (Chained Media Storage):** Tự động fallback linh hoạt: Google Drive Service Account ➔ Cloudinary CDN ➔ Local Storage.
- **Đồng bộ Realtime:** Sử dụng Server-Sent Events (SSE) kết hợp polling số hiệu revision phòng; tích hợp Web Push Notification (VAPID) cho thông báo thiết bị.

---

## Kiến trúc & Tính năng nổi bật

```mermaid
flowchart TB
    FE[LetsPlay-FE Web Client] -->|REST API + Bearer Token| GATEWAY[Spring Web MVC Controllers]
    FE -->|SSE Subscription\nLast-Event-ID| SSE[RoomRealtimeHub & Revision Poller]
    
    subgraph Core Modules
        AUTH[Auth Module\nGuest Session + Google OAuth2]
        ROOM[Room & Planning\nBorda Voting, Itinerary, Expense]
        CHAT[Direct Chat & Social\nFriendship & Watermark]
        MEDIA[Media & Moments\nAlbum, Placement, Reactions]
    end

    GATEWAY --> AUTH
    GATEWAY --> ROOM
    GATEWAY --> CHAT
    GATEWAY --> MEDIA

    ROOM --> DB[(PostgreSQL + Flyway V1-V18)]
    MEDIA --> STORAGE[ChainedStorageService]
    STORAGE --> GD[Google Drive API]
    STORAGE --> CLOUD[Cloudinary CDN]
    STORAGE --> LOCAL[Local Storage Fallback]
```

1. **Xác thực lai (Hybrid Auth):**
   - **Khách ẩn danh (Guest):** Khởi tạo `guestId` và cấp Access Token một lần, backend chỉ lưu trữ chuỗi hash SHA-256.
   - **Tài khoản Google (OAuth2):** Xác minh Google ID Token tại server bằng thư viện Google API Client, liên kết mượt mà với tài khoản khách mà không làm mất dữ liệu phòng.
2. **Quyền riêng tư & Ẩn danh (Privacy First):**
   - Đề xuất và bình luận hiển thị nhãn "Bạn" với tác giả nhưng ẩn danh ("Ẩn danh") với mọi thành viên khác.
   - Toàn vẹn lịch sử chi tiêu: Chụp lại tên thành viên và snapshot số liệu để đảm bảo sổ quỹ không bị sai lệch kể cả khi thành viên rời phòng.
3. **Cơ chế Realtime SSE chịu tải nhẹ:**
   - Mỗi thay đổi dữ liệu trong phòng sẽ tăng chỉ số `revision` trong database.
   - Endpoint `/api/rooms/{roomId}/events` duy trì kết nối SSE có keep-alive heartbeat mỗi 15s; client chỉ cần gửi header `Last-Event-ID` để tự động khôi phục dữ liệu khi gián đoạn mạng.

---

## Tech Stack & Thư viện sử dụng

| Phân hệ | Công nghệ / Thư viện | Phiên bản | Mục đích |
|---|---|---|---|
| **Core Framework** | Spring Boot | `4.1.0` | Framework chính xây dựng REST API |
| **Language** | Java OpenJDK | `17` | Ngôn ngữ nền tảng LTS |
| **Database** | PostgreSQL | `42.7.14` driver | Cơ sở dữ liệu quan hệ lưu trữ phòng, lịch sử, người dùng |
| **Migration** | Flyway | Tích hợp | Tự động đồng bộ 18 schema migration khi start app |
| **ORM** | Spring Data JPA / Hibernate | Tích hợp | Tương tác dữ liệu ORM chuẩn hóa với validation |
| **Documentation** | SpringDoc OpenAPI | `3.2.0` | Tạo giao diện Swagger UI và tài liệu OpenAPI 3.0 |
| **Cloud Storage** | Google Drive API & Cloudinary | `v3` / `1.39` | Lưu trữ ảnh album Moments và avatar |
| **Web Push** | nl.martijndwars:web-push | `5.1.2` | Phát thông báo đẩy trình duyệt qua chuẩn VAPID |
| **Auth** | Google API Client & BouncyCastle | `2.9.2` / `1.70` | Xác thực Google OAuth ID Token và sinh mã bảo mật |
| **Testing** | JUnit 5, Mockito, AssertJ | Tích hợp | Viết unit test và kiểm thử tích hợp ngữ cảnh Spring |

---

## Cấu trúc mã nguồn

```text
LetsPlay-BE/
├── .github/workflows/
│   └── ci.yml                     # GitHub Actions CI: Test & Build với PostgreSQL service
├── src/main/java/com/letsplay/
│   ├── LetsPlayApplication.java   # Main entry point của Spring Boot
│   ├── auth/                      # Account, Session, Google OAuth2 Identity Verifier
│   ├── room/                      # Room, Member, Proposal, Availability, Expense, Plan
│   ├── media/                     # Moment, Room Album, Photo Auth, Placement, Reactions
│   ├── chat/                      # Direct Conversation, Message, Watermark read tracking
│   ├── social/                    # Friendship lifecycle (PENDING/ACCEPTED), UserBlock
│   ├── storage/                   # ChainedStorageService (Google Drive -> Cloudinary -> Local)
│   ├── realtime/                  # RoomRealtimeHub (SSE) & RoomRevisionPoller
│   ├── system/                    # Self-ping keepalive, SystemHeartbeat, PushConfig
│   ├── common/                    # Global Exception Handler & API Error DTOs
│   └── config/                    # WebConfig (CORS), OpenApiConfig (Swagger UI)
├── src/main/resources/
│   ├── application.yaml           # Cấu hình chính (Datasource, JPA, Storage, Server)
│   └── db/migration/              # 18 tập tin migration SQL Flyway (V1__... -> V18__...)
├── src/test/java/com/letsplay/
│   ├── LetsPlayApplicationTests.java          # Spring Context & DB smoke test
│   ├── chat/ChatAndFriendshipTest.java        # Unit test nghiệp vụ Chat & Bạn bè
│   ├── room/ContinuousPlanningAndFinanceTest.java # Unit test khóa lịch trình, chi tiêu & vote
│   ├── room/RoomVotingAndAlbumTest.java       # Unit test tính điểm Borda và Album
│   └── storage/ChainedStorageServiceTest.java # Unit test cơ chế fallback lưu trữ 3 tầng
├── pom.xml                        # Cấu hình dependencies Maven & plugins
├── Dockerfile                     # Docker container build cho môi trường Cloud
└── .env.example                   # Biến môi trường mẫu
```

---

## Cài đặt & Khởi chạy Local

### Yêu cầu tiên quyết
- **JDK 17** (khuyến nghị Eclipse Temurin hoặc OpenJDK 17).
- **Apache Maven 3.9+** (hoặc dùng Maven Wrapper).
- **PostgreSQL 14+** (đã khởi tạo sẵn database `letsplay`).

### 1. Chuẩn bị file cấu hình môi trường
Từ thư mục `source/LetsPlay-BE`, sao chép file `.env.example` thành `.env`:

```powershell
# Trên Windows PowerShell
Copy-Item .env.example .env

# Trên Linux / macOS
cp .env.example .env
```

Mở `.env` và điền thông tin kết nối PostgreSQL của bạn:
```properties
DB_URL=jdbc:postgresql://localhost:5432/letsplay
DB_USERNAME=postgres
DB_PASSWORD=your_password_here
SERVER_PORT=8082
CORS_ALLOWED_ORIGIN_PATTERNS=http://localhost:5173,http://localhost:5175,https://*.vercel.app
```

### 2. Khởi chạy ứng dụng

```bash
# Sử dụng Maven cài trên máy:
mvn spring-boot:run

# Hoặc dùng Maven Wrapper (Linux/macOS):
./mvnw spring-boot:run
```

Khi ứng dụng chạy thành công:
- **API Server:** Chạy tại `http://localhost:8082`
- **Swagger UI:** Truy cập tại `http://localhost:8082/swagger-ui.html`
- **OpenAPI JSON:** `http://localhost:8082/v3/api-docs`

---

## Biến môi trường (.env)

| Tên biến | Mặc định | Bắt buộc | Mô tả |
|---|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/letsplay` | Có | Chuỗi kết nối JDBC PostgreSQL |
| `DB_USERNAME` | `postgres` | Có | Tài khoản đăng nhập cơ sở dữ liệu |
| `DB_PASSWORD` | *(trống)* | Có | Mật khẩu cơ sở dữ liệu |
| `SERVER_PORT` | `8082` | Không | Cổng lắng nghe của backend |
| `CORS_ALLOWED_ORIGIN_PATTERNS` | `*` | Không | Danh sách domain client được phép gọi CORS |
| `GOOGLE_CLIENT_ID` | *(trống)* | Không | Google OAuth Client ID phục vụ Sign-In |
| `STORAGE_PROVIDER_ORDER` | `google_drive,cloudinary,local` | Không | Thứ tự ưu tiên lưu ảnh media |
| `GOOGLE_DRIVE_SERVICE_ACCOUNT_JSON` | *(trống)* | Không | JSON Service Account của Google Drive |
| `CLOUDINARY_CLOUD_NAME` | *(trống)* | Không | Tên tài khoản Cloudinary CDN |
| `CLOUDINARY_API_KEY` / `_SECRET` | *(trống)* | Không | Khóa API bảo mật Cloudinary |
| `PUSH_VAPID_PUBLIC_KEY` | *(trống)* | Không | Khóa công khai Web Push |
| `PUSH_VAPID_PRIVATE_KEY` | *(trống)* | Không | Khóa bí mật Web Push (sinh bằng `npx web-push`) |

---

## Tài liệu API chính

Mọi endpoint nghiệp vụ đều được tài liệu hóa chi tiết trên **Swagger UI** (`/swagger-ui.html`). Dưới đây là các luồng endpoint quan trọng:

### 1. Phòng hẹn & Thành viên (`/api/rooms`)
| Method | Endpoint | Mô tả |
|---|---|---|
| `POST` | `/api/rooms` | Tạo phòng mới và cấp quyền chủ phòng (Host) |
| `POST` | `/api/rooms/preview` | Xem trước thông tin phòng bằng mã mời mà không cần tham gia |
| `POST` | `/api/rooms/join` | Tham gia phòng bằng mã mời |
| `GET` | `/api/rooms/{roomId}` | Lấy chi tiết phòng (yêu cầu Bearer token) |
| `GET` | `/api/rooms/{roomId}/events` | Kênh Server-Sent Events (SSE) đồng bộ realtime |

### 2. Bình chọn & Lập kế hoạch liên tục
| Method | Endpoint | Mô tả |
|---|---|---|
| `POST` | `/api/rooms/{roomId}/proposals` | Đăng đề xuất hoạt động / địa điểm |
| `POST` | `/api/rooms/{roomId}/proposals/{id}/vote` | Bình chọn 3 mức (Pass = 0, Support = 1, Strong = 2) |
| `PUT` | `/api/rooms/{roomId}/availability` | Thành viên nộp danh sách các khung giờ tham gia được |
| `PUT` | `/api/rooms/{roomId}/plan` | Chủ phòng chốt lịch trình chính thức |

### 3. Sổ chi tiêu & Quyết toán tiền (`/expenses`)
| Method | Endpoint | Mô tả |
|---|---|---|
| `GET` | `/api/rooms/{roomId}/expenses` | Lấy danh sách chi tiêu, bảng cân đối và gợi ý quyết toán |
| `POST` | `/api/rooms/{roomId}/expenses` | Thêm khoản chi (hỗ trợ nhiều người trả, nhiều người chia) |
| `POST` | `/api/rooms/{roomId}/settlements` | Ghi nhận giao dịch chuyển khoản hoàn tất giữa 2 thành viên |

### 4. Hệ thống & Giữ ấm dịch vụ (Keep-alive)
| Method | Endpoint | Mô tả |
|---|---|---|
| `GET` | `/api/system/health` | Kiểm tra kết nối ứng dụng & PostgreSQL (Render health check) |
| `GET` | `/api/system/cron-ping` | Endpoint công khai cho dịch vụ cron bên ngoài gọi định kỳ |
| `GET` | `/api/system/public-config` | Trả về Google Client ID và VAPID Public Key cho Frontend |

---

## Kiểm thử tự động & CI/CD

### Chạy kiểm thử tại máy (Local)

```bash
# Chạy toàn bộ Unit Tests & Integration Tests
mvn clean test

# Chạy riêng một nhóm bài kiểm tra
mvn test -Dtest=ContinuousPlanningAndFinanceTest,RoomVotingAndAlbumTest
```

### GitHub Actions CI Workflow
Dự án được bảo vệ bởi workflow [`.github/workflows/ci.yml`](.github/workflows/ci.yml) tự động kích hoạt ở **mỗi lần `push` và `pull_request`**:
1. Khởi tạo dịch vụ container **PostgreSQL 16** chuẩn hóa.
2. Thiết lập môi trường **JDK 17 Temurin** có cơ chế bộ nhớ đệm (cache) Maven.
3. Chạy toàn bộ migrations Flyway và bộ kiểm thử tự động `mvn test --batch-mode`.
4. Đóng gói ứng dụng `mvn package -DskipTests` để xác thực artifact build.

---

## Triển khai Production (Render / Docker)

Dự án cung cấp sẵn `Dockerfile` đa giai đoạn (multi-stage build) tối ưu dung lượng:

```bash
# Đóng gói Docker image
docker build -t letsplay-be .

# Chạy container
docker run -p 8082:8082 \
  -e DB_URL="jdbc:postgresql://host.docker.internal:5432/letsplay" \
  -e DB_USERNAME="postgres" \
  -e DB_PASSWORD="secretpassword" \
  letsplay-be
```

- **Trên Render:** Tạo Web Service dạng Docker hoặc Native Java, chỉ cần thiết lập các biến môi trường kết nối cơ sở dữ liệu PostgreSQL (ví dụ Neon / Supabase). Đường dẫn Health Check cấu hình là `/api/system/health`.

---

## Nguyên tắc An toàn & Bảo mật

1. **Không lưu trữ Secret trong Git:** Tuyệt đối không commit file `.env` hoặc file JSON service account lên repository.
2. **Khóa bảo mật Bearer Token:** Token định danh khách được băm một chiều (SHA-256) trước khi lưu vào DB.
3. **CORS chặt chẽ:** Chỉ cho phép các domain được định nghĩa rõ trong `CORS_ALLOWED_ORIGIN_PATTERNS`.
4. **Idempotency an toàn:** Sử dụng `requestId` UUID khi tạo phòng tránh phát sinh trùng lặp khi mạng chập chờn.
