# Glueck — Hồ sơ và phối hợp chăm sóc gia đình

Ứng dụng Android (Kotlin + Jetpack Compose + Material 3 + Hilt + Room + Firebase) của **Nhóm 3 (CSC13009 – Mobile Application Development)**.

- Package / `applicationId`: `com.glueck.app`
- **GitHub Project Board (SSOT quản lý task):** https://github.com/users/tkien-ngdinh/projects/3
- **Google Sheet Tracking & QA:** https://docs.google.com/spreadsheets/d/1tLBeIywJNOXLRiAWWmXc-DDDozBXcVTjn2WeD5GcCGg/edit
- **Google Doc Hub & Báo cáo Môn học:** https://docs.google.com/document/d/1INEVTzQc4BSPfHBn0KjuGWkxI3GDutGdVkjXx4xeE5Y/edit
- Tài liệu cài môi trường chi tiết: [docs/SETUP.md](docs/SETUP.md)
- Quy ước code, Git, kiến trúc & song ngữ: [docs/CONVENTIONS.md](docs/CONVENTIONS.md)
- Tổng quan hợp đồng liên gói (Contracts): [docs/contracts/OVERVIEW.md](docs/contracts/OVERVIEW.md)
- Đặc tả 25 luồng nghiệp vụ C01–C25: [docs/flows/PROPOSAL_SPEC.md](docs/flows/PROPOSAL_SPEC.md)

---

## 1. Cấu trúc thư mục & phân công 5 gói (`G1–G5`)

```text
app/src/main/java/com/glueck/app/
├── GlueckApplication.kt           # @HiltAndroidApp
├── MainActivity.kt                # AppCompatActivity + per-app locale sync (VI/EN)
├── GlueckApp.kt                   # Shell v0.1 (TopAppBar + LanguagePicker + 5-tab NavigationBar)
├── core/
│   ├── auth/                      # T01 Auth & UserSession contract + FakeAuthRepository
│   ├── contracts/                 # Kotlin interfaces dùng chung liên gói (C02, C11, C24, T02a/b, T03...)
│   ├── data/                      # DataSourceMode (FAKE / EMULATOR / FIREBASE) & LanguageManager
│   ├── database/                  # Room DB (GlueckDatabase, SyncOutboxEntity cho T03)
│   ├── designsystem/              # Material 3 Theme, Palette & EasyTypography (chữ lớn)
│   ├── di/                        # CoreBindingsModule & DatabaseModule (Hilt)
│   ├── navigation/                # AppRoute & AppNavHost cho 5 gói
│   └── ui/                        # UiStateHost (4 trạng thái), DisclaimerBanner, ModulePlaceholderScreen
└── features/
    ├── g1_profile_comms/          # G1 (Uyên · CI/CD & Release Lead): C01, C11, C16, C18, C19 + T01
    ├── g2_medication/             # G2 (Tân · QA Auto & Data Lead): C03, C04, C05, C17, C21 + T02a
    ├── g3_tracking_chat/          # G3 (Kiên · PM & QC UAT Lead): C06, C07, C08, C20, C25
    ├── g4_care_coordination/      # G4 (Quỳnh · BE Lead & Security): C02, C09, C10, C22, C23 + T02b
    └── g5_experience_location/    # G5 (Diệp · FE Lead & Design System): C12, C13, C14, C15, C24 + T03
```

Bên trong mỗi gói `features/gX_*/` gồm: `ui/`, `viewmodel/`, `domain/`, `data/`, `di/`.
- **Tuyệt đối không** sửa file nội bộ của gói khác hoặc import trực tiếp tầng `data/` của gói khác.
- Giao tiếp liên gói đi qua Kotlin interface tại `core/contracts/` (hoặc `core/auth/`), cấu hình bind qua Hilt module riêng của từng gói (`GxDiModule`).

## 2. Chạy kiểm tra cục bộ trước khi mở PR

```bash
# Windows PowerShell dùng .\gradlew.bat
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```
