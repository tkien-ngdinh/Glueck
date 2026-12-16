# Kết quả kiểm giao diện PR #89

Xem [cách chạy lại](../../UI_VISUAL_REVIEW.md). Ba lượt độc lập trên AVD API 37, 1080×2400, 420 dpi, vi-VN và font scale 1.0 đều đạt 24 test và ghi 38 PNG mỗi lượt. Hai lượt sau dùng ảnh của lượt đầu làm baseline. Bảng dưới dùng ảnh từ lượt 3.

| Lượt | Instrumentation | PNG | Thời gian chạy instrumentation |
| --- | --- | --- | --- |
| 1 | 24/24 | 38 | 90,404 s |
| 2 | 24/24 | 38 | 93,174 s |
| 3 | 24/24 | 38 | 201,819 s |

| Vùng | Android Sáng / Tối | Đối chiếu Sáng / Tối |
| --- | --- | --- |
| Thanh Thuốc qua MainActivity | [Sáng](vi_APP-NAV_light_normal.png) / [Tối](vi_APP-NAV_dark_normal.png) | [Sáng](diff/APP-NAV_light_nav_diff.png) / [Tối](diff/APP-NAV_dark_nav_diff.png) |
| S01 | [Sáng](vi_S01_light_normal.png) / [Tối](vi_S01_dark_normal.png) | [Sáng](diff/S01_light_compare.png) / [Tối](diff/S01_dark_compare.png) |
| S04 | [Sáng](vi_S04_light_normal.png) / [Tối](vi_S04_dark_normal.png) | [Sáng](diff/S04_light_compare.png) / [Tối](diff/S04_dark_compare.png) |
| S07 | [Sáng](vi_S07_light_normal.png) / [Tối](vi_S07_dark_normal.png) | [Sáng](diff/S07_light_compare.png) / [Tối](diff/S07_dark_compare.png) |
| S12 | [Sáng](vi_S12_light_normal.png) / [Tối](vi_S12_dark_normal.png) | [Sáng](diff/S12_light_compare.png) / [Tối](diff/S12_dark_compare.png) |
| S13 | [Sáng](vi_S13_light_normal.png) / [Tối](vi_S13_dark_normal.png) | [Sáng](diff/S13_light_compare.png) / [Tối](diff/S13_dark_compare.png) |

[S07 với bàn phím mở](vi_S07_ime_light_normal.png) · [S07 EasyMode với bàn phím mở](vi_S07_ime_light_easy.png)

Ảnh Figma trong báo cáo là mốc trước khi chốt kính Light, icon Thuốc 24 dp và pill chọn 88×56 dp. Các quyết định này đã được ghi trong tài liệu nền. Ảnh Android có thể khác vài điểm ở phần inset trên so với Figma. So hình theo từng vùng và ghi sai khác có chủ đích.

Hai ảnh `S07_empty` giữ làm minh họa trạng thái Compose thiếu avatar. Trạng thái này cần cặp frame Figma của chính nó để chạy đối chiếu. Mẫu đầy đủ từ Loopra qua Glueck đến Compose trong đợt này là S01.
