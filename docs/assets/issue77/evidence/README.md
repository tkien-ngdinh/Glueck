# Issue #77 screenshot evidence

Captured from the debug app on the Pixel 8 AVD profile: API 37, 1080×2400, 420 dpi, `vi-VN`, font scale 1.0. G3 captures were taken after opening each route through the app; the Intro pages were captured through the first-run pager. Splash captures show the app's `GlueckSplashScreen`.

## G3 screens

| Screen | Light | Dark |
| --- | --- | --- |
| S06 · Visit summary | [S06 light](S06_light_api37.png) | [S06 dark](S06_dark_api37.png) |
| S07 · Health log | [S07 light](S07_light_api37.png) | [S07 dark](S07_dark_api37.png) |
| S08 · Child growth | [S08 light](S08_light_api37.png) | [S08 dark](S08_dark_api37.png) |
| S20 · Weekly goals | [S20 light](S20_light_api37.png) | [S20 dark](S20_dark_api37.png) |
| S25 · Family chat | [S25 light](S25_light_api37.png) | [S25 dark](S25_dark_api37.png) |

## Splash and Intro

| Screen | Light | Dark |
| --- | --- | --- |
| APP-SPLASH | [Splash light](APP-SPLASH_light_api37.png) | [Splash dark](APP-SPLASH_dark_api37.png) |
| APP-INTRO-01 | [Intro 01 light](APP-INTRO-01_light_api37.png) | [Intro 01 dark](APP-INTRO-01_dark_api37.png) |
| APP-INTRO-02 | [Intro 02 light](APP-INTRO-02_light_api37.png) | [Intro 02 dark](APP-INTRO-02_dark_api37.png) |
| APP-INTRO-03 | [Intro 03 light](APP-INTRO-03_light_api37.png) | [Intro 03 dark](APP-INTRO-03_dark_api37.png) |

`device_env_pixel8_api37.txt` records the AVD profile and locale (`emulator-5554`, API 37, `1080×2400`, `420 dpi`, `vi-VN`, font scale `1.0`). `instrumentation_issue77_pixel8_api37.log` records the final instrumentation runs after all code edits (`Issue77VisualCaptureTest` 2/2, `Issue77IntroCaptureTest` 2/2, `ProductionNavCaptureTest` 2/2, and `S06RouteUiTest` 1/1 passing).

`scripts/visual_review.py` ran cleanly on the 412 px dark Figma frames (`Mean dRGB`: `APP-SPLASH` 2.42, `APP-INTRO-01` 9.05, `APP-INTRO-02` 10.13, `APP-INTRO-03` 8.60, `S06` 16.49, `S07` 9.73, `S08` 18.17, `S20` 15.45, `S25` 20.53; `>15 (%)`: `APP-SPLASH` 2.53%, `APP-INTRO-01` 8.75%, `APP-INTRO-02` 9.94%, `APP-INTRO-03` 8.53%, `S06` 15.67%, `S07` 9.42%, `S08` 27.05%, `S20` 23.15%, `S25` 16.47%), and also on light `APP-SPLASH` (`Mean dRGB` 1.11, `>15` 1.57%). The remaining checked-in light Figma crops (`APP-INTRO-01..03` at 388 px, `S06`/`S07`/`S08`/`S20` at 380 px, and `S25` at 378 px) are narrower than `visual_review.py`'s 412 px requirement; these PNGs are unmodified device captures and were not stretched to satisfy the width validator.
