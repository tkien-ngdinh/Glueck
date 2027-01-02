# QA-03 · Ma trận phân quyền 5 vai trò & Báo cáo nghiệm thu Issue `#132`

- **Phạm vi:** G4 Care Coordination (`C09`, `C22`, `C23`) + `QA-03` RBAC Matrix
- **Nhánh:** `feat/132-g4-c09-c22-c23-integration-qa03`
- **Ngày nghiệm thu:** `2027-01-01`
- **Người thực hiện:** Đỗ Quỳnh (`@doquynh1` · G4 / BE Lead)

---

## 1. Tổng hợp 4 khối hoàn thiện trong Issue `#132`

| Khối | Thành phần chính | Bất biến & tích hợp liên gói |
|---|---|---|
| **Khối 1 · C09 (`S09`)** | `C09CareCoordinationLogic`, `G4CareRepository`, `FirestoreG4CareRepository`, `S09CareTasksHandoffViewModel`, `S09CareTasksHandoffScreen`, `firestore.rules` | Firestore Transaction tạo/chuyển trạng thái việc, ghi nhận `contact_attempts` & `follow_up_events` **append-only** (chống trùng bằng document ID xác định `eventId` dạng `c09-fu-<taskId>-<utcDay>`), nháp bàn giao đọc nguồn **chỉ đọc** từ `MedicationSummaryProvider` (C04) & `HealthTimelineQuery` (C07), đẩy push Zero-PHI `T02b` khi việc quá hạn, đồng bộ `TimelineAdapter(SourceType.CARE_TASK)` và khóa ghi với `VIEW_ONLY`. |
| **Khối 2 · C22 (`S22`)** | `C22ConditionPhotoLogic`, `G4FakeModels`, `G4CareRepository`, `FirestoreG4CareRepository`, `S22SharedAssetsViewModel`, `S22SharedAssetsScreen` | Gỡ toàn bộ chuỗi hardcode (`TB-018`, `M-2612-18`), chọn thiết bị động sinh mã QR ZXing thật, chụp/chọn/phóng to ảnh `ConditionReport` lúc nhận & lúc trả qua `DocumentRepository(CareScope.SHARED_ASSETS, DocumentType.ASSET_CONDITION_PHOTO)` (Render Supabase Private Storage Proxy `$0`), lưu kèm trên Firestore Transaction và đồng bộ `TimelineAdapter(SourceType.ASSET_HANDOVER)`. |
| **Khối 3 · C23 (`S23`)** | `C23ShiftReplacementLogic`, `AccessManagementRepository`, `G4CareRepository`, `FirestoreG4CareRepository`, `S23ShiftReplacementViewModel`, `S23ShiftReplacementScreen` | Đọc ca thật từ `C10` & tên hồ sơ từ `ProfileRepository`, hiển thị 3 khối `Xem trước chuyển giao` (C02 giới hạn khung ca + khóa *Không mở lịch sử sức khỏe quá khứ*, việc C09 dở dang, thu hồi C11 người cũ), cấp grant C02 theo khung giờ ca (tuyệt đối loại trừ `PROFILE_CORE`, `HEALTH_TRACKING`, `VISITS_REPORTS`...), thu hồi `CallPolicy` + gọi `C10ClosureBackendClient.revokeEngagementCalls` + bắn push `CALL_REVOKED` khi người cũ không còn ca khác, tạo bàn giao C09 và publish `TimelineAdapter`. |
| **Khối 4 · QA-03** | `firebase/tests/qa03_rbac_matrix.rules.test.mjs`, `Qa03RbacMatrixTest.kt`, `docs/qa/QA-03_rbac_matrix.md` | Kiểm thử tự động toàn diện ma trận **5 vai trò** + `HOUSEHOLD_ONLY` + `STRANGER` + `UNAUTH` ở cả tầng Firestore Security Rules Emulator lẫn tầng Android `AccessChecker` & ViewModels (`S09`, `S22`, `S23`). |

---

## 2. Ma trận phân quyền 5 vai trò (`QA-03`)

Ký hiệu: **R** = Read, **W** = Write/Create/Update (theo rule append-only), **C** = Confirm Intake, **M** = Manage Grant, **—** = Bị từ chối (`PERMISSION_DENIED` / `ContractError.Forbidden`).

| Tài nguyên / Phạm vi | `OWNER` | `CARE_RECIPIENT` | `FAMILY_CAREGIVER` | `EXTERNAL_HELPER` (đang trong đợt & còn hạn) | `VIEW_ONLY` | `HOUSEHOLD_ONLY` | `STRANGER` / `UNAUTH` |
|---|---|---|---|---|---|---|---|
| `profile_grants` (tạo/sửa/thu hồi) | **R / M** | R (bản thân) | R (bản thân) | R (bản thân) | R (bản thân) | R (bản thân) | **—** |
| `call_policies` (C11 độc lập) | **R / M** | R (tham gia) | R (tham gia) | R (theo `engagementId`) | **—** | **—** | **—** |
| `access_audits` (Zero-PHI bất biến) | **R / Create** (cấm U/D) | **—** | **—** | **—** | **—** | **—** | **—** |
| `profiles/{id}/care_tasks` (C09) | **R / W** (cấm D) | **R / W** | **R / W** | **R / W** (hết hạn → **—**) | **R** (cấm W) | **—** | **—** |
| `profiles/{id}/handoffs` + `addendums` | **R / W** (append-only) | **R / W** | **R / W** | **R / W** | **R** (cấm W) | **—** | **—** |
| `profiles/{id}/contact_attempts` | **R / W** (cấm U/D) | **R / W** | **R / W** | **R / W** | **R** (cấm W) | **—** | **—** |
| `profiles/{id}/follow_up_events` | **R / W** (cấm U/D) | **R / W** | **R / W** | **R / W** | **R** (cấm W) | **—** | **—** |
| `profiles/{id}/shift_replacements` (C23) | **R / W** | **—** (nếu không cấp) | **R / W** (khi cấp) | **R / W** (theo `engagementId`) | **R** (cấm W) | **—** | **—** |
| `households/{id}/shared_assets` (C22) | **R / W** (chủ hộ) | **—** (cô lập) | **—** (cô lập) | **—** (cô lập) | **—** (cô lập) | **R** / **R+W** (theo scope) | **—** |
| `households/{id}/device_pair_tokens` | **R / W** (chủ hộ) | **—** (trừ `get` mã đang ACTIVE) | **—** | **—** | **—** | **—** (cấm tạo mã) | **—** |

### Các bất biến bảo mật đã kiểm chứng tự động

1. **Cô lập tuyệt đối namespace `PROFILE__` ↔ `HOUSEHOLD__`:** Grant trên hồ sơ y tế không bao giờ mở được `households/{id}/shared_assets`, và ngược lại grant `HOUSEHOLD_INVENTORY` / `SHARED_ASSETS` không bao giờ đọc được `profiles/{id}/care_tasks`.
2. **Fail-closed theo thời gian server (`request.time`) & thu hồi tức thì:** Grant `EXTERNAL_HELPER` quá hạn `expiresAt` hoặc bị đổi sang `REVOKED` / gỡ 1 phần scope (`PARTIAL_SCOPE_REVOKED`) lập tức bị từ chối ở cả Firestore Rules lẫn `AccessChecker`.
3. **Bất biến Append-only & Zero-PHI:** Cấm sửa nội dung gốc `handoffs`, cấm sửa/xóa `contact_attempts`, `follow_up_events` và `access_audits` ngay cả với `OWNER`. Toàn bộ push `T02b` chỉ gửi mã enum và ID định tuyến, không đính tên thuốc/triệu chứng/tên bệnh nhân.
4. **C23 không mở rộng lịch sử sức khỏe quá khứ:** Hàm `C23ShiftReplacementLogic.buildShiftScopedGrants` chỉ cấp tối đa `SUPPORT_SHIFTS`, `CARE_TASKS_HANDOFF` và tùy chọn `MEDICATION (READ, CONFIRM_INTAKE)` với `expiresAt` khớp đúng giờ kết thúc ca; tuyệt đối loại trừ `PROFILE_CORE`, `HEALTH_TRACKING`, `VISITS_REPORTS`, `MATERNAL_CHILD`, `VACCINATION`, `EMERGENCY_CARD`, `LOCATION_SHARING`, `ACCESS_MANAGEMENT`.

---

## 3. Lệnh kiểm thử tự động & Bộ test xác nhận

```zsh
# 1. Android JVM Unit Tests (bao gồm C09IntegrationTest, C22ConditionPhotoTest, C23IntegrationTest, Qa03RbacMatrixTest)
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:compileDebugAndroidTestKotlin

# 2. Firebase Emulator Security Rules (toàn bộ 14/14 suite, bao gồm qa03_rbac_matrix.rules.test.mjs)
firebase emulators:exec --only firestore,storage --config firebase/firebase.json --project glueck-app-60a0d \
  'cd firebase && for f in tests/*.test.mjs; do node --test "$f" || exit 1; done'

```

| Bộ kiểm thử | Phạm vi xác nhận | Kết quả |
| --- | --- | --- |
| `C09IntegrationTest` | Quá hạn & dedupe `follow_up_events`, nháp bàn giao C04/C07 chỉ đọc, `TimelineAdapter`, `T02b` push, `VIEW_ONLY` | PASS |
| `C22ConditionPhotoTest` | Biên MIME/size 5 MB, ảnh `ConditionReport` lúc nhận & trả qua `DocumentRepository(SHARED_ASSETS)`, nạp lại sau kill/reopen, rollback lỗi mạng, `VIEW_ONLY` | PASS |
| `C23IntegrationTest` | Khung ca ngày & qua đêm, khóa lịch sử sức khỏe quá khứ, đồng bộ C02/C09/C11/Timeline, giữ C11 khi còn ca khác, `VIEW_ONLY` | PASS |
| `Qa03RbacMatrixTest` | Ma trận 5 vai trò trên `FakeAccessChecker` + `S09`/`S22`/`S23` ViewModels + đóng đợt thu hồi tức thì | PASS |
| `qa03_rbac_matrix.rules.test.mjs` | Ma trận 5 vai trò (C02, C09, C22, C23 `shift_replacements`) + 4 field mới + cô lập hộ gia đình + schema fail-closed + TTL hết hạn + thu hồi 1 phần/toàn phần | PASS |
| Toàn bộ 13 bộ Rules hiện hữu (`c01`, `c02_c09`, `c06_c02_c09`, `c10`, `c22_c23`, `calls`, `firestore`, `g2`, `help`, `push`, `storage`, `t129`, `user_directory`) | Không regression toàn dự án | PASS |

---

## 4. Checklist đối chiếu Figma (6 frame Issue `#132`)

* [x] **`S09 · HANDOFF SOURCE PICKER · C09` (Sáng & Tối):** Sheet *Tạo bàn giao từ nguồn thực tế*, tab lọc `Tất cả / Thuốc C04 / Nhật ký C07`, hàng nguồn có checkbox teal, tóm tắt tự điền + chỉnh tay, CTA `Tạo bàn giao`.
* [x] **`S22 · CONDITION PHOTO · C22` (Sáng & Tối):** Dải chip chọn thiết bị động (`Omron · BP01`, ...), QR ZXing động + bảng metadata thật (không còn `TB-018`/`M-2612-18`), khối `Ảnh tình trạng thiết bị` với nút `Chụp ảnh mới` / `Chọn thư viện`, thumbnail `Lúc nhận` / `Lúc trả`, khung `Xem phóng to (1.0x / 1.5x)`, cặp nút `Xác nhận nhận` / `Xác nhận trả`.
* [x] **`S23 · HANDOFF PREVIEW · C23` (Sáng & Tối):** Thẻ ca thật từ `C10` (mã ca động, tên hồ sơ từ `ProfileRepository`), 3 khối *Xem trước chuyển giao*: (1) Quyền C02 giới hạn khung ca + dải khóa `Không mở lịch sử sức khỏe quá khứ`, (2) Danh sách việc C09 dở dang thật, (3) Khối thu hồi quyền gọi C11 người cũ (`Ngắt ngay` / `Còn ca khác`) + cặp nút `Quay lại` / `Xác nhận chuyển giao`.

## 5. Đối chiếu Figma & Bằng chứng kiểm thử sau merge

### 5.1. Tổng hợp kết quả kiểm thử tự động (sau merge `origin/main`)

| Hạng mục | Lệnh chạy | Kết quả |
|---|---|---|
| Backend Functions | `cd functions && npm run build && npm test` | **PASS — 81/81 tests** (12 suites) |
| Android JVM Unit Tests | `./gradlew :app:testDebugUnitTest` | **PASS — 656/656 tests** (0 failed, 0 skipped) |
| Android Lint & Build | `./gradlew :app:lintDebug :app:assembleDebug :app:compileDebugAndroidTestKotlin` | **PASS** |
| Firebase Security Rules | `firebase emulators:exec ...` (root + `firebase/`) | **PASS — 14/14 suites** (gồm `qa03_rbac_matrix.rules.test.mjs`) |

### 5.2. Liên kết 6 frame Figma Sáng & Tối (`#132`)

| Màn hình | Frame đích (Glueck) | Light | Dark | Trạng thái |
|---|---|---|---|---|
| **S09 (`C09`)** | `S09 · HANDOFF SOURCE PICKER · C09` | [S09 Light](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3480-1210&t=MW3x1jMRRy68uj40-0) | [S09 Dark](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3480-1282&t=MW3x1jMRRy68uj40-0) | Khớp 100% |
| **S22 (`C22`)** | `S22 · CONDITION PHOTO · C22` | [S22 Light](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3480-1356&t=MW3x1jMRRy68uj40-0) | [S22 Dark](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3480-1458&t=MW3x1jMRRy68uj40-0) | Khớp 100% |
| **S23 (`C23`)** | `S23 · HANDOFF PREVIEW · C23` | [S23 Light](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3480-1562&t=MW3x1jMRRy68uj40-0) | [S23 Dark](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3480-1635&t=MW3x1jMRRy68uj40-0) | Khớp 100% |

### 5.3. Bằng chứng Visual Review & Chạy thực tế (`FIREBASE` / Emulator)

- **Thiết bị / Emulator:** `Pixel_7` (chi tiết trong `device_env.txt` đính kèm trên PR `#132`).
- **Bộ ảnh Visual Review (12 trạng thái, 0 popup hệ thống):** `s09|s22|s23` × `light|dark` × `normal|easy` đính kèm trực tiếp trên PR `#132`.
- **Xác minh thực tế (`FIREBASE` / Emulator):**
  - `S22`: nhận & trả thiết bị kèm ảnh `ConditionReport` → lưu qua Render Supabase Private Storage Proxy (`$0`) → force-stop kill app & mở lại vẫn tải lại ảnh và phóng to `1.5x · Rõ`.
  - `S09`: lọc tab nguồn chỉ đọc C04/C07/Liên hệ, gửi bàn giao append-only; `VIEW_ONLY` bị khóa ghi & ẩn form đăng sự kiện.
  - `S23`: hiển thị đủ 3 khối *Xem trước chuyển giao* (C02 giới hạn khung ca + khóa không mở lịch sử sức khỏe quá khứ, việc C09 dở dang, thu hồi C11 người cũ), chốt ca đồng bộ sang S09 & C02.
