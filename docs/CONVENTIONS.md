# Quy ước kỹ thuật, Git & Phối hợp nhóm Glueck

## 1. Quy ước kiến trúc Android
- **Mô hình:** `Compose Screen -> ViewModel (StateFlow<UiState<T>>) -> Repository Contract (core/contracts) -> Data Source (FAKE / EMULATOR / FIREBASE)`.
- **Cô lập gói:** Mỗi thành viên chỉ code trong `features/gX_*`. Tuyệt đối không sửa file nội bộ hoặc import `data/` của gói khác.
- **Hilt DI:** Mỗi gói đăng ký binding trong `features/gX_*/di/GxDiModule.kt`. Không dồn binding của nhiều gói vào 1 file chung.
- **Trạng thái UI:** Mọi màn hình chính hỗ trợ đủ `Loading`, `Empty`, `Error`, `Success` (dùng `UiStateHost` hoặc biến thể chuẩn) và phân biệt thêm `Offline / Pending Sync / Conflict / Forbidden` khi luồng có tương tác mạng & quyền.
- **Song ngữ & Trợ năng:**
  - Mặc định & fallback Tiếng Việt tại `res/values/strings.xml`, Tiếng Anh tại `res/values-en/strings.xml`. Không viết cứng text UI trong Kotlin.
  - Hỗ trợ chế độ chữ lớn / dễ dùng (`EasyMode` qua `GlueckTheme(easyMode = ...)`) cho luồng tiếp cận.

## 2. Quy trình GitHub Issues, Projects & Pull Request (SSOT)
- **Toàn bộ phân công task & bug nằm trên GitHub Issues + GitHub Project** (không nhập task thủ công sang Google Sheet).
- **Đặt tên nhánh:** `<loại>/<issue-id>-<mô-tả-ngắn>` (chữ thường, không dấu), ví dụ:
  - `feat/12-c02-access-checker`
  - `fix/34-c04-duplicate-dose`
  - `docs/5-c11-call-launcher-contract`
  - `chore/2-ci-setup`
  - Các loại nhánh: `feat/`, `fix/`, `hotfix/`, `refactor/`, `design/`, `data/`, `test/`, `docs/`, `chore/`, `spike/`.
- **Đặt tên Commit:** `<type>: <mô tả ngắn> (#<issue-id>)`, ví dụ `feat: add AccessChecker contract and fake impl (#12)`.
- **Pull Request:**
  - Luôn điền mẫu `.github/pull_request_template.md` và gắn `Closes #<issue-id>`.
  - `CODEOWNERS` tự động gắn Reviewer theo thư mục; ngoài ra giữ nhịp review cố định **2 đợt/tuần (Thứ 5 & Chủ nhật, hạn 23:59)**.
  - Bắt buộc CI (`android-ci`, `secret-scan`) xanh + tối thiểu 1 approval mới được merge vào `main`.

## 3. Quy tắc thay đổi Contract & Schema
- Mọi contract liên gói được mô tả tại `docs/contracts/<Tên>.md` và định nghĩa Kotlin interface tại `core/contracts/`.
- Mọi thay đổi breaking change trên contract hoặc Firestore schema (`docs/schemas/`) bắt buộc mở PR riêng hoặc kèm trong PR có sự **approve của chủ gói tiêu thụ (`Consumer`) và BE Lead (`G4`)**.
- Lịch sử Git PR là nhật ký thay đổi chính thức của dự án; các quyết định kiến trúc lớn lưu tại `docs/adr/`.
