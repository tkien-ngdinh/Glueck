# Contract: AccessChecker (`C02`)

- **Chủ sở hữu (Provider):** `Quỳnh - G4`
- **Bên tiêu thụ (Consumers):** `Toàn bộ G1 (C01, C11, C16, C18, C19), G2 (C03, C04, C05, C17, C21), G3 (C06, C07, C08, C20, C25), G4 (C09, C10, C22, C23, T02b), G5 (C12, C13, C14, C24, T03)`
- **Issue GitHub:** `#25`
- **Vị trí Kotlin Interface:** `core/contracts/AccessChecker.kt`
- **Trạng thái:** `[x] Chốt chữ ký (Interface) - [x] Bản Fake - [x] Bản Emulator/Firebase (`FirestoreAccessChecker` + Firestore/Storage Rules & Indexes `#54`)`

---

## 1. Mục đích & Ranh giới sở hữu
- `AccessChecker` (`C02`) là hợp đồng kiểm soát quyền truy cập và chính sách gọi 1–1 dùng chung cho toàn ứng dụng Glueck.
- **Dữ liệu do G4 sở hữu:** `Invitation`, `Consent`, `ProfileGrant`, `CallPolicy`, `CareContact`, `AccessAudit` (collection `profile_grants`, `call_policies`, `invitations`, `access_audits`). Các gói Consumer tuyệt đối không ghi thẳng vào các collection/table này.
- **Nguyên tắc tách bạch quyền bắt buộc:**
    1. **Quyền gọi điện/video (`CallPolicy`) tách biệt hoàn toàn với quyền đọc dữ liệu sức khỏe:** Có quyền gọi không tự cấp quyền xem hồ sơ; có quyền xem hồ sơ không tự cấp quyền gọi.
    2. **Quyền kho thuốc gia đình (`HOUSEHOLD_INVENTORY` - C05) và thiết bị dùng chung (`SHARED_ASSETS` - C22) tách biệt với hồ sơ sức khỏe:** Xem tồn kho/thiết bị không tự cấp quyền xem bệnh sử hay tên người nhận thuốc.
    3. **Quyền vị trí (`LOCATION_SHARING` - C24) và kênh chat (`CARE_CHAT` - C25) độc lập với quyền hồ sơ y tế.**
    4. **Không gian riêng tư (`PrivateNote` - C16):** Tuyệt đối không thuộc bất kỳ `CareScope` nào; không bao giờ được chia sẻ qua C02.

---

## 2. Kotlin Interface & DTO

```kotlin
package com.glueck.app.core.contracts

import kotlinx.coroutines.flow.Flow

interface AccessChecker {
    suspend fun checkAccess(
        actorId: String,
        profileId: String,
        scope: CareScope,
        action: CareAction,
        engagementId: String? = null,
        serverNowEpochMillis: Long? = null,
    ): Result<AccessDecision>

    suspend fun listVisibleProfiles(
        actorId: String,
        requiredScope: CareScope? = null,
        serverNowEpochMillis: Long? = null,
    ): Result<List<ProfileGrant>>

    suspend fun canCall(
        callerAccountId: String,
        calleeAccountId: String,
        context: CallContextRef? = null,
        serverNowEpochMillis: Long? = null,
    ): Result<CallDecision>

    fun observeAccessChanged(actorId: String): Flow<AccessChangedEvent>
}
```

- Chi tiết đầy đủ các enum và DTO (`CareScope`, `CareAction`, `GrantStatus`, `CallPolicy`, `ProfileGrant`, `AccessDecision`, `CallContextRef`, `CallDecision`, `AccessChangeReason`, `AccessChangedEvent`) nằm tại `core/contracts/AccessChecker.kt`.

- `CareRole` dùng chung từ `com.glueck.app.core.auth.CareRole` (T01)

---

## 3. Ma trận Scope × Action theo 5 vai trò

> **Lưu ý:** Bảng dưới là **trần quyền mặc định (upper bound)** của từng vai trò. Quyền thực tế luôn là **phép giao** giữa `ProfileGrant.scopes` được chủ hồ sơ cấp cụ thể, khoảng thời gian hiệu lực (`effectiveFromEpochMillis <= serverNow < expiresAtEpochMillis`), và trạng thái đợt hỗ trợ (`engagementId`).

| CareScope | `OWNER` | `CARE_RECIPIENT` | `FAMILY_CAREGIVER` | `EXTERNAL_HELPER` *(theo đợt C10)* | `VIEW_ONLY` |
|---|---|---|---|---|---|
| `PROFILE_CORE` (C01) | `READ`, `WRITE`, `EXPORT_REPORT` | `READ`, `WRITE` *(theo năng lực)* | `READ`, `WRITE` *(nếu được cấp)* | `READ` *(phần tối thiểu của đợt)* | `READ` |
| `MEDICATION` (C03, C04, C17) | `READ`, `WRITE`, `CONFIRM_INTAKE` | `READ`, `CONFIRM_INTAKE` | `READ`, `WRITE`, `CONFIRM_INTAKE` *(theo grant)* | `READ`, `CONFIRM_INTAKE` *(chỉ trong đợt)* | `READ` |
| `HOUSEHOLD_INVENTORY` (C05) | `READ`, `WRITE` | `READ` *(nếu được cấp)* | `READ`, `WRITE` *(quyền kho riêng)* | *(Không mặc định)* | `READ` *(nếu được cấp)* |
| `VISITS_REPORTS` (C06) | `READ`, `WRITE`, `EXPORT_REPORT` | `READ`, `EXPORT_REPORT` | `READ`, `WRITE`, `EXPORT_REPORT` *(theo grant)* | `READ` *(nếu được cấp)* | `READ` |
| `HEALTH_TRACKING` (C07, C20) | `READ`, `WRITE` | `READ`, `WRITE` | `READ`, `WRITE` *(theo grant)* | `READ`, `WRITE` *(chỉ bản ghi ca)* | `READ` |
| `MATERNAL_CHILD` (C08) | `READ`, `WRITE` | `READ` | `READ`, `WRITE` *(theo grant)* | `READ` *(nếu được cấp)* | `READ` |
| `VACCINATION` (C21) | `READ`, `WRITE`, `EXPORT_REPORT` | `READ` | `READ`, `WRITE` *(theo grant)* | *(Không mặc định)* | `READ` |
| `CARE_TASKS_HANDOFF` (C09) | `READ`, `WRITE` | `READ`, `WRITE` | `READ`, `WRITE` | `READ`, `WRITE` *(task thuộc đợt)* | `READ` |
| `SUPPORT_SHIFTS` (C10, C23) | `READ`, `WRITE` | `READ` | `READ`, `WRITE` *(nếu ủy quyền)* | `READ`, `WRITE` *(đề xuất/nhận ca của mình)* | *(Từ chối)* |
| `EMERGENCY_CARD` (C12) | `READ`, `WRITE`, `EXPORT_REPORT` | `READ`, `EXPORT_REPORT` | `READ`, `EXPORT_REPORT` *(theo grant)* | `READ` *(nếu được cấp)* | `READ` |
| `SHARED_ASSETS` (C22) | `READ`, `WRITE` | `READ` | `READ`, `WRITE` | `READ`, `WRITE` *(nếu mượn trong ca)* | `READ` |
| `LOCATION_SHARING` (C24) | `READ`, `WRITE` *(chính thiết bị)* | `READ`, `WRITE` *(chính thiết bị)* | `READ` *(khi được chọn)* | `READ` *(khi được chọn & còn đợt)* | `READ` *(khi được chọn)* |
| `CARE_CHAT` (C25) | `READ`, `WRITE` | `READ`, `WRITE` | `READ`, `WRITE` *(kênh tham gia)* | `READ`, `WRITE` *(chỉ kênh chăm sóc đợt)* | `READ` |
| `ACCESS_MANAGEMENT` (C02) | `READ`, `WRITE`, `MANAGE_GRANT` | `READ` *(chỉ xem grant của mình)* | *(Từ chối)* | *(Từ chối)* | *(Từ chối)* |
| **Gọi 1–1 (`CallPolicy`)** | Kiểm riêng qua `canCall()` | Kiểm riêng qua `canCall()` | Kiểm riêng qua `canCall()` | Kiểm riêng qua `canCall()` *(gắn `engagementId`)* | Kiểm riêng qua `canCall()` |

`canCall()` hỏi từ phía người gọi (phiên đăng nhập là caller). `canReceiveCall()` là cùng quyết định đó (vẫn chiều caller → callee) hỏi từ phía người nhận, dùng khi mở push cuộc gọi đến (#112).

---

## 4. Quy tắc quyền, Idempotency & Mã lỗi
- **Nguồn xác thực:** Luôn lấy `actorId` từ Firebase Auth token (`request.auth.uid` ở Firestore Rules / Functions). Không bao giờ lấy role gửi từ client làm bằng chứng.
- **Kiểm tra thời gian:** So sánh `effectiveFromEpochMillis <= serverNow < expiresAtEpochMillis` bằng **giờ máy chủ** (`request.time` trên Firestore Rules). Không tin đồng hồ thiết bị client.
- **Thu hồi & phát sự kiện:** Khi thu hồi một phần scope, thu hồi toàn bộ grant, hết hạn hoặc đóng đợt (`C10 Closure`), `observeAccessChanged` phát `AccessChangedEvent` để:
    - **G1 (`C01`, `C11`, `C19`):** khóa màn hồ sơ, ngắt RTC server/client, dọn tệp tạm.
    - **G2 (`C04`, `T02a`):** hủy lịch nhắc cục bộ liên quan.
    - **G3 (`C25`):** khóa listener kênh chăm sóc và dọn cache.
    - **G5 (`C12`, `C13`, `C24`):** khóa thẻ khẩn cấp/home/marker vị trí.
- **Map lỗi chuẩn về `ContractError`:**
    - `ContractError.Unauthenticated`: `actorId` rỗng hoặc chưa đăng nhập / phiên không hợp lệ.
    - `ContractError.Expired`: Grant hoặc `CallPolicy` đã quá `expiresAtEpochMillis` hoặc trạng thái `GrantStatus.EXPIRED`.
    - `ContractError.Forbidden`: Không tìm thấy grant, grant đang `PENDING_EFFECTIVE` hoặc `REVOKED`, thiếu `scope`/`action`, sai `engagementId`, hoặc `CallPolicy` không cho phép gọi / đã bị thu hồi.

---

## 5. Hành vi Fake Implementation
- Trong Tuần 1 (`DataSourceMode.FAKE`), `FakeAccessChecker` (đặt trong `features/g4_care_coordination/`) nạp sẵn bộ dữ liệu mẫu cho đủ 5 vai trò (`OWNER`, `CARE_RECIPIENT`, `FAMILY_CAREGIVER`, `EXTERNAL_HELPER`, `VIEW_ONLY`) cùng `CallPolicy` tách biệt và hỗ trợ thao tác in-memory: cấp quyền, thu hồi một phần scope, thu hồi toàn bộ, hết hạn theo đồng hồ giả lập, và phát `AccessChangedEvent` qua `MutableSharedFlow`.
- Mọi kết quả từ bản Fake gắn `isSimulated = true`.

---

## 6. Ký duyệt giữa Provider & Consumers
- [ ] Provider (Quỳnh - G4) mở Draft PR chốt chữ ký `AccessChecker.kt` + `C02_access_checker.md`
- [ ] Reviewer kỹ thuật (`@TLXT`) duyệt chữ ký Contract & thiết kế Rules
- [ ] Chủ gói G1 xác nhận đủ cho `C01`, `C11`, `C18`, `C19`
- [ ] Chủ gói G3 (`@tkien-ngdinh` / PM) xác nhận đủ cho `C06`, `C07`, `C08`, `C20`, `C25`
- [ ] Chủ gói G5 xác nhận đủ cho `C12`, `C13`, `C14`, `C24`, `T03`
