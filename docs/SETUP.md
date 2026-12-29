# Hướng dẫn dựng môi trường & chạy app Glueck

> **Nguyên tắc bảo mật:** Tuyệt đối không commit `google-services.json`, `local.properties`, `functions/.env`, `*.jks`, `*.keystore` hay bất kỳ API key nào (Maps, LiveKit, Gemini) lên Git. GitHub Actions `secret-scan.yml` sẽ chặn PR nếu phát hiện file bí mật.

## 1. Công cụ cần cài

| Công cụ | Phiên bản / Ghi chú |
|---|---|
| Git | Bản mới nhất (Windows: Git for Windows) |
| Android Studio | Bản ổn định hỗ trợ AGP 9.4.1 (dùng JBR/JDK đi kèm hoặc JDK 21+) |
| Android SDK | `compileSdk = 37`, `targetSdk = 37`, `minSdk = 24` |
| Node.js + Firebase CLI | Node LTS (`20+`) + `npm i -g firebase-tools` (cần cho chạy Firebase Emulator & deploy `functions/`) |
| Thiết bị test | Máy Android thật (Kiên, Quỳnh, Tân) và AVD Emulator (`Pixel 8` / `Medium Phone`) |

> Phiên bản Gradle, AGP, Kotlin, Compose, Hilt, Room xem trực tiếp tại `gradle/libs.versions.toml` (nguồn duy nhất).

## 2. Clone & chạy bản Skeleton (`FAKE` mode)

1. Clone repo:
   ```bash
   git clone https://github.com/tkien-ngdinh/Glueck.git
   cd Glueck
   ```
2. Sao chép `local.properties.example` thành `local.properties` ở thư mục gốc (Android Studio sẽ tự thêm `sdk.dir=...`). Mặc định `USE_FIREBASE_EMULATOR=false` nên app chạy ngay ở chế độ `FAKE` mà chưa cần `google-services.json`.
   - **Bản đồ Vietmap (S24 · C24):** để hiển thị bản đồ nền Vietmap Light/Dark thay vì khung chờ khóa API, thêm dòng `VIETMAP_API_KEY=<key>` vào `local.properties` (file gitignored — tuyệt đối không commit key lên Git). Trên emulator, đặt GPS về Việt Nam (vd: TP.HCM `10.7626, 106.6602`).
3. Chạy kiểm tra cục bộ:
   ```bash
   ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
   ```
4. Lấy mã SHA-1 debug của máy bạn để gửi BE Lead (`doquynh1`) đăng ký vào Firebase Project:
   ```bash
   ./gradlew signingReport
   ```

### Build APK của một PR để review

Android CI chỉ xuất APK artifact cho `main`, nên để cài đúng mã của một PR thì build từ nhánh của PR đó (cần `local.properties` như ở trên và [GitHub CLI](https://cli.github.com)):

```bash
gh pr checkout <số-PR>
git rev-parse HEAD          # ghi SHA này vào bằng chứng review
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Nếu báo xung đột chữ ký với bản tải từ CI, xem ghi chú **Chữ ký debug** bên dưới.

### Tải Debug APK từ GitHub Actions

1. Mở [Android CI](https://github.com/tkien-ngdinh/Glueck/actions/workflows/android-ci.yml) và chọn lượt chạy thành công trên nhánh `main` ứng với commit cần thử. Có thể đối chiếu SHA ở đầu trang lượt chạy.
2. Trong **Artifacts**, tải `glueck-debug-apk` rồi giải nén `app-debug.apk`. Artifact được xuất từ lượt chạy do push lên `main` và lưu trong 14 ngày. Tài khoản GitHub cần quyền đọc repo.
3. Kết nối điện thoại Android, bật gỡ lỗi USB và chấp nhận thông báo cấp quyền trên máy. Chạy `adb devices` để xác nhận thiết bị ở trạng thái `device`, sau đó cài và mở Glueck.

   ```bash
   adb install -r app-debug.apk
   ```

   Nếu chữ ký xung đột với bản đã cài, dùng thiết bị test khác hoặc sao lưu dữ liệu và xác nhận trước khi gỡ bản cũ.
4. Ghi URL lượt CI, SHA, tên thiết bị, API Android và kết quả cài/mở app trong bằng chứng QA.

Nếu đã cài [GitHub CLI](https://cli.github.com), có thể tải APK không cần mở trình duyệt:

```bash
gh run list --workflow android-ci.yml --branch main --event push --status success --limit 5
gh run download <run-id> -n glueck-debug-apk
```

Không có cáp USB thì chép `app-debug.apk` sang điện thoại, mở file bằng trình quản lý tệp và cho phép "Cài ứng dụng không rõ nguồn gốc" cho ứng dụng đó.

> **Chữ ký debug:** mỗi máy build (kể cả mỗi lượt chạy CI) có thể dùng một debug keystore khác nhau. Khi cài đè bị báo xung đột chữ ký thì phải gỡ bản cũ trước, và dữ liệu trong app sẽ mất.

### Phát APK qua Firebase App Distribution (thủ công)

App Distribution dùng được trên gói Spark. CI hiện **không** tự đẩy bản build lên đây (repo chưa có secret service account), nên người có quyền **Editor** trên project Firebase phát hành bằng tay:

1. Tải `app-debug.apk` theo mục trên.
2. Mở [Firebase Console](https://console.firebase.google.com) → project Glueck → **App Distribution** → chọn app Android `com.glueck.app` (lần đầu bấm **Get started**).
3. Kéo thả `app-debug.apk` vào, thêm email tester hoặc nhóm tester.
4. Ghi chú phát hành gồm SHA commit và link lượt CI, rồi bấm **Distribute**.
5. Tester mở email mời, chấp nhận và tải app theo hướng dẫn trên điện thoại Android.

Không đưa file key service account hay token Firebase vào repo.

### Chạy thử 5 màn G1 ở chế độ `FAKE`

Mở tab **Hồ sơ**, chọn vai trò **Chủ hồ sơ** để đăng nhập thử, rồi mở từng màn:

| Màn | Thao tác thử nhanh |
|---|---|
| S01 Hồ sơ và dòng thời gian | Xem tiền sử, mở tài liệu nguồn, khai thêm một mục |
| S11 Cuộc gọi hai chiều | Chọn người gọi, dùng các nút "Chỉ có ở bản demo (FAKE)" để mô phỏng đầu bên kia |
| S16 Không gian riêng tư | Mở khóa (xác thực mô phỏng), thêm ghi chú; mở Recent Apps thì ghi chú bị ẩn (màn này cũng chặn chụp ảnh); về Home rồi quay lại sẽ bị khóa |
| S18 Tôi cần hỗ trợ | Nhận yêu cầu mẫu, hoặc gửi một yêu cầu mới |
| S19 Hồ sơ mang theo | Tạo gói; dùng nút demo để giả lỗi tải rồi tải tiếp phần thiếu |

Dữ liệu `FAKE` chỉ nằm trong bộ nhớ và mất khi đóng hẳn app. Cuộc gọi không truyền âm thanh/hình ảnh, xác thực sinh trắc là mô phỏng.

## 3. Chạy Firebase Emulator Suite (`EMULATOR` mode)

1. Đăng nhập Firebase CLI (nếu lần đầu): `firebase login`
2. Sao chép `functions/.env.example` thành `functions/.env` (điền key test cục bộ nếu cần).
3. Khởi động Emulator Suite (Auth `:9099`, Firestore `:8080`, Storage `:9199`, Functions `:5001`, UI `:4000`):
   ```bash
   firebase emulators:start --config firebase/firebase.json
   ```
4. Đặt `USE_FIREBASE_EMULATOR=true` trong `local.properties` (từ AVD Android, host mặc định `10.0.2.2`).
5. Seed hồ sơ `profile-self-001` và grant demo vào emulator, rồi đăng nhập OWNER / `VIEW_ONLY` trong app để thử quyền tài liệu. Bản debug cho phép HTTP tới emulator (`app/src/debug/AndroidManifest.xml`).

## 4. Lỗi thường gặp

- **Gradle sync lỗi JDK:** Đặt Gradle JDK trong Android Studio (`Settings > Build, Execution, Deployment > Build Tools > Gradle`) về JDK 21+ hoặc JBR đi kèm.
- **`firebase emulators:start` báo thiếu Java:** Đảm bảo `java -version` chạy được trong cùng cửa sổ terminal mở emulator.
- **CI báo lỗi `secret-scan`:** Gỡ ngay file bí mật khỏi Git (`git rm --cached <file>`) và xoay vòng key nếu đã lỡ push.

## 5. Thiết lập Firebase & Local Emulator Suite (Spark Plan - Miễn phí 100%)

> **Lưu ý hạ tầng (No-Blaze / Free Tier):**
> Project `glueck-app` giữ nguyên gói **Spark (miễn phí, không gắn thẻ thanh toán)**:
> - **Cloud (Firebase Console):** Chỉ bật **Authentication** (Email/Password + Google) và **Firestore** (`asia-southeast1`). Không bật Cloud Storage và không deploy Cloud Functions lên Firebase Cloud.
> - **Local Development:** Chạy toàn bộ Auth (`:9099`), Firestore (`:8080`), Functions (`:5001`), Storage (`:9199`) và UI (`:4000`) trên **Firebase Local Emulator Suite** (miễn phí 100%).
> - **Điều kiện hoàn thành (Spark AC):** Với gói Spark, tiêu chí hoàn thành cho Storage & Functions là chạy kiểm thử thành công trên **Local Emulator Suite** (thay cho phần triển khai Cloud chưa thực hiện do giữ gói miễn phí, đã được xác nhận).

### 1. Lấy `google-services.json` (chỉ lưu Local)
1. Chấp nhận lời mời quyền **Editor** gửi về Gmail.
2. Vào [Firebase Console](https://console.firebase.google.com) → chọn project `glueck-app`.
3. Vào **Project settings → General → Your apps → `com.glueck.app`** → bấm **Download `google-services.json`**.
4. Đặt file vào đường dẫn: `app/google-services.json`.
5. **Bảo mật:** Tuyệt đối KHÔNG commit `app/google-services.json` và `functions/.env` lên Git.
6. Muốn app chạy với project Firebase thật (`DataSourceMode.FIREBASE`): đặt `USE_FIREBASE_CLOUD=true` trong `local.properties` và `USE_FIREBASE_EMULATOR=false`. Build áp dụng Google Services khi có `app/google-services.json`. FAKE và CI chạy được khi thiếu file. Màn đăng nhập hỗ trợ email/mật khẩu, đăng ký, xác thực email và đặt lại mật khẩu.
   - Lưu ý gói Spark: Cloud Storage chưa bật trên project thật, nên đính/đọc **byte** tài liệu chỉ chạy ở `EMULATOR`; ở `FIREBASE` cần bật Storage (Blaze) trước.

### 2. Chạy Local Emulator Suite
**Yêu cầu:** Node.js (v20+), Java JDK (11+), `firebase-tools` (`npm install -g firebase-tools`).

```bash
cd functions && npm install && npm run build && cd ..
firebase emulators:start --config firebase/firebase.json --project glueck-app-60a0d
```

**Kiểm tra `healthz`:**

```bash
curl -i http://127.0.0.1:5001/glueck-app-60a0d/asia-southeast1/healthz
# Mong đợi: HTTP/1.1 200 OK
```
*(Android Emulator kết nối về máy host qua IP `10.0.2.2` thay vì `127.0.0.1`.)*
### Google Sign-In trên bản debug

1. Chạy `./gradlew signingReport` và lấy SHA-1 của variant debug. Xác nhận fingerprint đó đã đăng ký cho app Android `com.glueck.app` dưới **Project settings → General → Your apps**.
2. Trong **Authentication → Sign-in method**, bật **Email/Password** và **Google**. Tải lại `google-services.json` sau khi cấu hình OAuth và đặt tại `app/google-services.json`.
3. Plugin Google Services tạo resource `default_web_client_id` từ Web OAuth Client ID trong file. Credential Manager dùng Web Client ID để yêu cầu ID token. SHA-1 dùng cho đăng ký OAuth Android.
4. Chạy APK FIREBASE trên AVD có Google Play hoặc thiết bị thật. Dùng tài khoản thử để kiểm chuỗi Google → phiên → hồ sơ Firestore → S13.

## 6. Kết nối Backend HTTP chung trên Render Free Tier (Zero-Blaze · #109)

Để gửi Push FCM thật (`POST /dispatchPushEvent`) và dùng chung middleware xác thực `FirebaseAuth.verifyIdToken` (mở khóa cho C11 LiveKit #112 và các route Tuần 5) mà vẫn giữ Firebase gói **Spark ($0)**:

1. **Biến môi trường trên Render (Root: `functions`, Build: `npm install --no-audit --no-fund && npm run build`, Start: `npm start`, Health Check: `/healthz`):**
   - `NODE_VERSION=20`
   - `FIREBASE_SERVICE_ACCOUNT_JSON=<chuỗi JSON 1 dòng của Service Account project glueck-app-60a0d>`
   - C11 gọi thoại/video (#112): `LIVEKIT_URL=wss://<project>.livekit.cloud`, `LIVEKIT_API_KEY`, `LIVEKIT_API_SECRET` (lấy ở LiveKit Cloud, chỉ đặt trên Render, không commit). Thiếu thì `POST /calls/token` trả `NotFound`.
2. **Cấu hình Android trong `local.properties`:**
   - Chế độ `EMULATOR`: có thể để trống `GLUECK_BACKEND_BASE_URL=` — app tự fallback về `http://<FIREBASE_EMULATOR_HOST>:8081` (chạy bằng `cd functions && npm run serve:standalone`).
   - Chế độ `FIREBASE`: đặt `GLUECK_BACKEND_BASE_URL=https://glueck.onrender.com` (bắt buộc HTTPS). App tự đính kèm `Authorization: Bearer <Firebase ID Token>` khi gọi `POST /dispatchPushEvent`.
3. **Kiểm tra sức khỏe dịch vụ:**
   ```bash
   curl -i https://glueck.onrender.com/healthz
   # Mong đợi: HTTP/2 200 kèm {"ok":true,"service":"glueck-backend",...}
   ```


## 7. Contract Backend Render cho Supabase Storage (`/storage/*`) & Gemini AI (`/ai/*`) (#129)

Tất cả route bên dưới chạy chung trên `https://glueck.onrender.com` (Zero-Blaze · \$0), bắt buộc gửi header `Authorization: Bearer <Firebase ID Token>` và `Content-Type: application/json`.

### Biến môi trường bổ sung trên Render Dashboard
- `SUPABASE_URL`: Project URL của Supabase (vd: `https://<ref>.supabase.co`)
- `SUPABASE_SERVICE_ROLE_KEY`: Secret `service_role` key (chỉ đặt trên Render, tuyệt đối không đưa vào APK/repo)
- `SUPABASE_STORAGE_BUCKET`: Tên bucket riêng tư (mặc định `glueck-private`, tắt Public)
- `GEMINI_API_KEY`: API key từ Google AI Studio (chỉ đặt trên Render)
- `GEMINI_MODEL`: Tùy chọn (mặc định `gemini-2.5-flash`)

### A. Supabase Storage Proxy (`#130` — G1/G2/G3/G4)

- **Kiểm quyền C02 phía server trước khi gọi Supabase:**
  - `targetType = "PROFILE"`: kiểm `profiles/{targetId}.ownerAccountId` hoặc `profile_grants/PROFILE__{targetId}__{uid}` còn hiệu lực (`PROFILE_CORE`, `MEDICATION`, `VISITS_REPORTS`, `HEALTH_TRACKING`, `MATERNAL_CHILD`, `VACCINATION`, `CARE_TASKS_HANDOFF`, `EMERGENCY_CARD`).
  - `targetType = "HOUSEHOLD"`: kiểm `households/{targetId}.ownerAccountId` hoặc `profile_grants/HOUSEHOLD__{targetId}__{uid}` (`HOUSEHOLD_INVENTORY`, `SHARED_ASSETS` kèm kiểm tra `pairedDeviceId` còn `ACTIVE`).
  - `targetType = "CHANNEL"`: `scope = "CARE_CHAT"`, kiểm `care_chat_channels/{targetId}/members/{uid}` chưa bị gỡ (và kiểm thêm grant `CARE_CHAT` nếu kênh thuộc `CARE_ENGAGEMENT`).

| Route | Request JSON | Response `200` | Mã lỗi chính |
|---|---|---|---|
| `POST /storage/upload` | `{ targetType, targetId, scope, mimeType, contentBase64, objectId?, engagementId?, expectedSha256? }` (file ≤ 10 MB; MIME: `image/jpeg,png,webp,heic`, `application/pdf`, `text/plain`) | `{ ok: true, objectId, targetType, targetId, scope, mimeType, sizeBytes, sha256, uploadedAtUtc }` | `401 UNAUTHENTICATED`, `403 FORBIDDEN` / `GRANT_EXPIRED`, `400 SHA256_MISMATCH` / `UNSUPPORTED_MEDIA_TYPE`, `413 PAYLOAD_TOO_LARGE` |
| `POST /storage/download` | `{ objectId, mode?: "signed_url" \| "proxy", expiresInSeconds?: 30..300 }` (mặc định `signed_url`, TTL 120s — không cấp public URL vĩnh viễn) | `{ ok: true, objectId, mode, mimeType, sizeBytes, sha256, signedUrl?, expiresInSeconds?, contentBase64? }` | `401`, `403 FORBIDDEN` (ngay khi thu hồi grant), `404 NOT_FOUND` |
| `POST /storage/delete` | `{ objectId }` (chỉ chủ hồ sơ/hộ gia đình, hoặc chủ kênh/người tải lên với `CARE_CHAT`) | `{ ok: true, objectId, deleted: true }` | `401`, `403 FORBIDDEN`, `404 NOT_FOUND` |

### B. Gemini AI Gateway (`#133` — G5 C14 & C15)

| Route | Request JSON | Response `200` | Mã lỗi chính |
|---|---|---|---|
| `POST /ai/assistant` | `{ profileId, query, consentUseProfileContext?: boolean, language?: "vi" \| "en", contextSummary?: { activeMedicationCount?, upcomingDoseWindow?, lowStockCount?, hasEmergencyCard? } }` | `{ ok: true, messageId, profileId, replyText, actionProposal: null \| { actionId, requestId, profileId, targetId, kind, title, summary, detail, targetScreen, items, requiresConfirmation: true, expiresAtEpochMillis }, safetyFiltered, model, generatedAtUtc }` — `kind` allowlist đúng 4 giá trị: `CREATE_MEDICATION_REMINDER`, `LOG_VITAL_NOTE`, `OPEN_EMERGENCY_CARD`, `CHECK_CABINET_STOCK` | `401`, `403 FORBIDDEN`, `400 INVALID_PAYLOAD`, `429 RATE_LIMITED`, `504 AI_TIMEOUT` |
| `POST /ai/summarize` | `{ articleId, version?, title, body, sourceOrganization?, language?: "vi" \| "en" }` (`body` ≥ 80 ký tự; cache theo `articleId:version:sha256`) | `{ ok: true, articleId, version, contentHash, summary, isAiGenerated: true, cached, model, generatedAtUtc }` | `401`, `422 INSUFFICIENT_CONTENT`, `429 RATE_LIMITED`, `504 AI_TIMEOUT` |

### C. C10-T06 Ngắt phiên gọi C11 khi đóng/hủy đợt hỗ trợ

- `POST /calls/revoke-engagement`: Request `{ profileId, engagementId }` → kiểm quyền đóng đợt, gọi `revokeCall` + đóng phòng LiveKit cho toàn bộ cuộc gọi đang chạy gắn `engagementId`, trả `{ ok: true, profileId, engagementId, revokedCallIds, closedRooms }`.
