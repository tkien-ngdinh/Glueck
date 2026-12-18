# Tổng quan Hợp đồng API liên gói (Contracts) — Glueck

> Mọi interface liên gói đặt file `.kt` tại `app/src/main/java/com/glueck/app/core/contracts/` (riêng Auth đặt tại `core/auth/`) và tài liệu đặc tả `.md` tương ứng ngay trong thư mục `docs/contracts/`.  
> Các mã lỗi chuẩn bắt buộc dùng `ContractError` (`Unauthenticated`, `Forbidden`, `Expired`, `Conflict`, `Busy`, `NotFound`, `Network`, `Retryable`).

## Bảng ma trận Contract cốt lõi (Đóng băng Tuần 1–2)

| Mã / Tên Contract | Bên cung cấp | Bên tiêu thụ chính | File đặc tả | Trạng thái |
|---|---|---|---|---|
| `T01 – AuthRepository & ProfileContext` | **G1 (Uyên)** | Toàn nhóm | `docs/contracts/T01_auth_session.md` | Có starter `AuthRepository` |
| `C11 – CallLauncher` | **G1 (Uyên)** | G3 (`C25`), G1 (`C18`) | `docs/contracts/C11_call_launcher.md` | Chờ task GĐ0 |
| `C01 – Document & Timeline API` | **G1 (Uyên)** | G2 (`C03/C21`), G3 (`C06/C25`), G4 (`C22`), G5 (`C12/C19`) | `docs/contracts/C01_profile_document.md` | Chờ task GĐ0 |
| `T02a – LocalReminderScheduler` | **G2 (Tân)** | G2 (`C04/C21`), G3, G4, G5 (`C13`) | `docs/contracts/T02a_local_scheduler.md` | Chờ task GĐ0 |
| `C03/C04 – MedicationSummary & Action` | **G2 (Tân)** | G3 (`C06/C08`), G5 (`C12/C13/C14`) | `docs/contracts/G2_medication_api.md` | Chờ task GĐ1 |
| `C21 – VaccinationScheduleQuery` | **G2 (Tân)** | G3 (`C08`) | `docs/contracts/G2_medication_api.md` (mục C21 → C08) | `#108` |
| `C06/C07 – HealthSummary & VisitReport` | **G3 (Kiên)** | G3 (`C20`), G5 (`C12/C14`), G1 (`C19`) | `docs/contracts/G3_health_report_api.md` | Chờ task GĐ1 |
| `C02 – AccessChecker & CallPolicy` | **G4 (Quỳnh)** | Toàn nhóm (`G1..G5` & `Functions`) | `docs/contracts/C02_access_checker.md` | Chờ task GĐ0 |
| `T02b – PushEventRouter` | **G4 (Quỳnh)** | G1 (`C11/C18`), G3 (`C25`), G2/G5 | `docs/contracts/T02b_push_router.md` | Chờ task GĐ0 |
| `T03 – SyncCore & ConflictEnvelope` | **G5 (Diệp)** | Toàn nhóm (adapter từng gói) | `docs/contracts/T03_sync_core.md` | Có `SyncContracts`, `FakeSyncEngine`, `SyncConflictDialog` & khung `WorkManager` (`#32`) |
| `C24 – LocationShareContract` | **G5 (Diệp)** | G3 (`C25`), G1 (`C18`) | `docs/contracts/C24_location_share.md` | Chờ task GĐ0 |
