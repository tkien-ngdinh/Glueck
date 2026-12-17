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

`device_env_pixel8_api37.txt` records the AVD profile and locale. `instrumentation_issue77_pixel8_api37.log` records the G3 capture run (2 tests passed).

The repository's visual diff runner did not produce a diff report: the checked-in light Figma crops are 380 px wide (S25 is 378 px) while the validator requires 412 px. These PNGs are unmodified device captures; the width mismatch should be resolved before interpreting an automated pixel-diff score.
