# Hướng dẫn đóng góp & Quy trình làm việc nhóm — Glueck

Tài liệu này quy định cách 5 thành viên phối hợp trên GitHub, viết code theo ranh giới gói và giữ chất lượng đồng bộ suốt 5 giai đoạn (`GĐ0–GĐ4`).

---

## 1. Quy trình làm việc trên GitHub Project (Kanban)

Toàn bộ phân công task và báo lỗi được quản lý tập trung tại **GitHub Project #3 (`Glueck · Quản lý Dự án`)** với 6 cột trạng thái:

1. **`Cần làm`**: Issue đã có đủ mô tả, tiêu chí hoàn thành, ước lượng giờ và sẵn sàng thực hiện.
2. **`Đang làm`**: Thành viên đã nhận Issue, tạo nhánh riêng từ `main` mới nhất và đang code/viết test.
3. **`Chờ review`**: Đã mở Pull Request vào `main`, gắn `Closes #<issue-id>` và vượt qua CI (`Android CI`, `Secret & Hygiene Scan`).
4. **`Đang sửa review`**: Reviewer yêu cầu chỉnh sửa (`Changes Requested`); tác giả đang cập nhật lại nhánh PR.
5. **`Bị chặn`**: Không thể tiếp tục vì chờ hợp đồng/PR của gói khác hoặc vướng API/thiết bị. Bắt buộc comment rõ trong Issue: **ai/Issue nào đang chặn mình**.
6. **`Hoàn thành`**: PR đã được Reviewer duyệt (`Approved`), CI xanh và đã merge vào `main`.

> **Quy tắc cập nhật:** Khi mở PR, luôn điền `Closes #<số-issue>` trong phần mô tả PR để GitHub liên kết trực tiếp Issue ↔ PR và tự động chuyển trạng thái.

---

## 2. Quy ước tạo Issue mới

- Luôn chọn đúng form trong `.github/ISSUE_TEMPLATE/` (**Nhiệm vụ**, **Báo lỗi**, hoặc **Đề xuất kỹ thuật**) hoặc tuân thủ mẫu chuẩn tại [`docs/templates/ISSUE_DESCRIPTION_TEMPLATE.md`](docs/templates/ISSUE_DESCRIPTION_TEMPLATE.md).
- Một Issue code không nên vượt quá **16 giờ công (~2 ngày)**; đầu việc lớn hơn cần tách thành nhiều Issue theo lát cắt dọc (Data/Contract → UI/Luồng chính → Edge case/Test máy thật) và ghi rõ phụ thuộc `Chờ xong #...`.
- Gắn đủ: **Assignee**, **Milestone (`GĐ0–GĐ4`)**, **Labels** (nhãn gói + loại việc + `Cần máy thật` nếu có), và điền các trường trên Project (`Gói phụ trách`, `Luồng / Nền`, `Ước lượng (giờ)`, `Người review`, `Đợt review`, `Giai đoạn`).

---

## 3. Quy ước nhánh (Branch) & Commit

### Tên nhánh
Định dạng: `<loại>/<issue-id>-<mô-tả-ngắn-không-dấu>`

| Tiền tố | Dùng khi | Ví dụ |
|---|---|---|
| `feat/` | Thêm màn hình, luồng nghiệp vụ hoặc contract mới | `feat/6-c02-access-checker` |
| `fix/` | Sửa lỗi logic, crash hoặc UI | `fix/24-c04-duplicate-dose` |
| `hotfix/` | Sửa lỗi nghiêm trọng trong giai đoạn đóng băng (`GĐ4`) | `hotfix/81-c11-revoke-crash` |
| `refactor/` | Tái cấu trúc nội bộ không đổi hành vi | `refactor/32-g2-dav-query` |
| `design/` | Chỉnh theme, tokens, layout, EasyMode | `design/15-design-tokens` |
| `data/` | Script dữ liệu DAV, seed Emulator, Rules/Indexes | `data/12-dav-catalog-import` |
| `test/` | Bổ sung unit test / instrumented test | `test/40-c02-rules-matrix` |
| `docs/` | Chỉ cập nhật tài liệu, contract `.md`, ADR | `docs/9-c11-contract-spec` |
| `chore/` | Cấu hình Gradle, CI/CD, thư viện | `chore/17-ci-distribution` |
| `spike/` | Thử nghiệm SDK nhanh (không merge trực tiếp vào `main`) | `spike/c11-livekit-audio` |

### Thông điệp Commit
Định dạng: `<type>: <mô tả ngắn gọn rõ nghĩa> (#<issue-id>)`
- Ví dụ đúng: `feat: implement AccessChecker contract and fake policy (#6)`
- Ví dụ đúng: `fix: prevent double inventory deduction on retry (#28)`
- Chia commit nhỏ theo từng việc hợp lý để Reviewer dễ đọc diff.

---

## 4. Luật cô lập gói (`G1–G5`) & Thay đổi Contract

1. **Không sửa chéo gói:** Mỗi thành viên chỉ làm việc trong `features/gX_*/` và file Hilt DI `GxDiModule.kt` của mình. Không import trực tiếp tầng `data/` của gói khác.
2. **Giao tiếp qua `core/contracts/`:** Khi gói A cần gọi nghiệp vụ của gói B, chỉ gọi qua Kotlin interface đã thống nhất trong `core/contracts/` (hoặc `core/auth/`).
3. **Thay đổi file dùng chung (`core/`, `firebase/`, `functions/`):**
   - Phải tách PR nhỏ gọn và có **Approve từ Code Owner** tương ứng trong [`.github/CODEOWNERS`](.github/CODEOWNERS).
   - Mọi thay đổi chữ ký Kotlin Interface trong `core/contracts/` bắt buộc cập nhật đồng thời file `.md` tương ứng trong `docs/contracts/` và tag các chủ gói tiêu thụ (`Consumer`) vào review.
4. **Quyết định kiến trúc lớn:** Tạo một file ADR mới trong `docs/adr/` (copy mẫu từ `0001-...`) để ghi lại bối cảnh và lựa chọn chốt.

---

## 5. Quy trình Pull Request & Nhịp Review (Thứ 5 & Chủ nhật)

- **Nhịp review cố định:** 2 đợt mỗi tuần vào **Thứ 5** và **Chủ nhật** (hạn mặc định 23:59). Các PR đóng băng Contract hoặc mở khóa gói khác được ưu tiên review sớm.
- **Trước khi bấm Create Pull Request:**
  1. Rebase hoặc merge `main` mới nhất vào nhánh của bạn.
  2. Chạy sạch kiểm tra cục bộ:
     ```bash
     ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
     ```
  3. Kiểm tra không có `google-services.json`, `local.properties`, `functions/.env`, `*.jks` hay API key thật.
  4. Điền đầy đủ mẫu [`.github/pull_request_template.md`](.github/pull_request_template.md), đính kèm ảnh/video nếu có thay đổi UI hoặc test thiết bị thật.
- **Tiêu chuẩn Merge:** Không tự merge PR khi chưa có ít nhất **1 Approve** từ Reviewer được chỉ định và cả 2 check CI (**`Android CI`**, **`Secret & Hygiene Scan`**) đều xanh.

---

## 6. Quy tắc bảo mật & Dữ liệu mẫu

- Dữ liệu demo/test chỉ dùng **dữ liệu giả lập**, không đưa thông tin sức khỏe thật của cá nhân ngoài nhóm.
- Không truyền dữ liệu y tế nhạy cảm (`PrivateNote`, đơn thuốc, tọa độ GPS thô) vào payload FCM Push (`T02b`), AI context ngoài phạm vi đồng ý (`C16`), hoặc logcat ở bản build release.
- Nếu lỡ commit nhầm secret/key: báo ngay BE Lead (`@doquynh1`) và PM (`@tkien-ngdinh`) để thu hồi key và làm sạch lịch sử Git.
