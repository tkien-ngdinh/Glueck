# Ảnh Tham Chiếu Figma (`28:106 · Glueck Android · Bản triển khai`)

Thư mục này chứa đầy đủ ảnh PNG xuất trực tiếp từ trang `28:106` của Figma **Glueck** cho toàn bộ **25 màn nghiệp vụ (`S01–S25`)** và **14 màn chung (`APP-*`)** ở cả **Sáng / Tối**, giúp các thành viên (`G1–G5`) và AI agent đối chiếu bố cục, màu sắc, khoảng cách, icon mà không cần mở Figma.

## Danh mục ảnh theo gói

| Gói / Nhóm | Tệp ảnh trong `docs/assets/figma/` | Các màn hình bên trong (Sáng / Tối) |
| :--- | :--- | :--- |
| **Tổng quan** | `figma_28_106_overview.png` | Toàn bộ trang `28:106` |
| **G1** | `S01_light.png`, `S01_dark.png`<br>`S11_light.png`, `S11_dark.png`<br>`S16_light.png`, `S16_dark.png`<br>`S18_light.png`, `S18_dark.png`<br>`S19_light.png`, `S19_dark.png` | `S01`, `S11`, `S16`, `S18`, `S19` |
| **G2** | `G2_board.png`, `S04_light.png`, `S04_dark.png` | `S03`, `S04`, `S05`, `S17`, `S21` |
| **G3** | `G3_board.png`, `S07_light.png`, `S07_dark.png` | `S06`, `S07`, `S08`, `S20`, `S25` |
| **G4** | `G4_board.png` | `S02`, `S09`, `S10`, `S22`, `S23` |
| **G5** | `G5_board.png`, `S12_light.png`, `S12_dark.png`, `S13_light.png`, `S13_dark.png` | `S12`, `S13`, `S14`, `S15`, `S24` |
| **APP (Màn chung)** | `APP_board.png`, `APP-SPLASH_light.png` | `APP-SPLASH`, `APP-INTRO-01..03`, `APP-LOGIN`, `APP-SIGNUP`, `APP-FORGOT`, `APP-RESET-SENT`, `APP-VERIFY-EMAIL`, `APP-PROFILE`, `APP-PERMISSIONS`, `APP-SETTINGS`, `APP-TERMS`, `APP-PRIVACY` |

## Quy tắc sử dụng
- Trước khi dựng hoặc sửa bất kỳ màn hình nào, mở đúng tệp ảnh tương ứng ở trên để đối chiếu bố cục, phân cấp chữ, màu sắc, khoảng cách và icon; đồng thời áp dụng `GlueckTheme`, `core/ui/` và `DesignSystemShowcase.kt`.
- **Ghi chú `S11` (Cuộc gọi chăm sóc):** Hai file `S11_light.png` ([node `2062:5607`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-5607)) và `S11_dark.png` ([node `2062:5737`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-5737)) giống nhau từng byte do hai frame nguồn trong `.fig` đều dùng chung một giao diện cuộc gọi nền tối (`137` layer giống nhau).
