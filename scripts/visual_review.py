#!/usr/bin/env python3
"""
Glueck end-to-end visual verification helper (Figma vs Android + Baseline regression).

Separates top viewport content (0..780dp) from the floating bottom nav bar (bottom 104dp)
and scrolled bottom content on tall screens (S01, S04, S13) so the bottom bar never overlaps
middle-page Figma layers during comparison.
"""

from __future__ import annotations

import argparse
import html
import sys
from pathlib import Path
from typing import Iterable

from PIL import Image, ImageChops, ImageDraw, ImageStat


TARGET_WIDTH = 412
DEFAULT_VIEWPORT_HEIGHT = 915
ANDROID_CAPTURE_SIZE = (1080, 2400)
TOP_CONTENT_HEIGHT = 780
NAV_STRIP_HEIGHT = 104


def parse_csv(raw: str) -> list[str]:
    return [item.strip() for item in raw.split(",") if item.strip()]


def load_scaled_android(path: Path, target_width: int = TARGET_WIDTH, target_height: int = DEFAULT_VIEWPORT_HEIGHT) -> Image.Image:
    im = Image.open(path).convert("RGB")
    if im.size != ANDROID_CAPTURE_SIZE:
        raise ValueError(f"{path} has size {im.size}; expected {ANDROID_CAPTURE_SIZE}")
    if im.size != (target_width, target_height):
        im = im.resize((target_width, target_height), Image.Resampling.LANCZOS)
    return im


def make_panel_strip(
    left_img: Image.Image,
    right_img: Image.Image,
    left_label: str,
    right_label: str,
) -> tuple[Image.Image, float, float]:
    w, h = left_img.size
    if right_img.size != (w, h):
        right_img = right_img.resize((w, h), Image.Resampling.LANCZOS)

    overlay = Image.blend(left_img, right_img, 0.5)
    diff = ImageChops.difference(left_img, right_img)
    diff_x3 = diff.point(lambda p: min(255, p * 3))

    stat = ImageStat.Stat(diff)
    mean_rgb = sum(stat.mean) / 3.0
    diff_gray = diff.convert("L")
    px_total = w * h
    px_gt_15 = sum(1 for v in diff_gray.tobytes() if v > 15)
    pct_gt_15 = (100.0 * px_gt_15 / px_total) if px_total else 0.0

    header_h = 28
    gap = 6
    canvas = Image.new("RGB", (w * 4 + gap * 3, h + header_h), (24, 24, 27))
    draw = ImageDraw.Draw(canvas)
    titles = [
        left_label,
        right_label,
        "50% Overlay",
        f"3x |Δ RGB| (mean {mean_rgb:.1f}, >15: {pct_gt_15:.1f}%)",
    ]
    panels = [left_img, right_img, overlay, diff_x3]
    for idx, (title, panel) in enumerate(zip(titles, panels)):
        x = idx * (w + gap)
        draw.text((x + 8, 7), title, fill=(228, 228, 231))
        canvas.paste(panel, (x, header_h))

    return canvas, mean_rgb, pct_gt_15


def build_html_report(
    out_dir: Path,
    rows: list[dict[str, str]],
    reg_rows: list[dict[str, str]],
) -> None:
    def render_rows(items: Iterable[dict[str, str]]) -> str:
        chunks = []
        for item in items:
            img_rel = html.escape(item["image"])
            chunks.append(
                f"<tr>"
                f"<td><b>{html.escape(item['screen'])}</b></td>"
                f"<td>{html.escape(item['theme'])}</td>"
                f"<td>{html.escape(item['region'])}</td>"
                f"<td>{html.escape(item['mean_diff'])}</td>"
                f"<td>{html.escape(item['pct_gt_15'])}</td>"
                f"<td><a href='{img_rel}'><img src='{img_rel}' style='max-width:960px;width:100%;border:1px solid #333;'/></a></td>"
                f"</tr>"
            )
        return "\n".join(chunks)

    reg_section = ""
    if reg_rows:
        reg_section = (
            "<h2>Android Baseline Regression</h2>"
            "<table><thead><tr><th>File</th><th>Theme/Variant</th><th>Scope</th><th>Mean Δ RGB</th><th>Pixels &gt; 15</th><th>Diff</th></tr></thead>"
            f"<tbody>{render_rows(reg_rows)}</tbody></table>"
        )

    doc = f"""<!doctype html>
<html lang="vi">
<head>
<meta charset="utf-8" />
<title>Glueck Visual Review Report</title>
<style>
body {{ font-family: system-ui, sans-serif; background: #111112; color: #f5f5f7; margin: 24px; }}
table {{ border-collapse: collapse; width: 100%; margin-top: 16px; }}
th, td {{ border: 1px solid #2e2e32; padding: 10px; vertical-align: top; text-align: left; }}
th {{ background: #1c1c1e; }}
a {{ color: #49c8c3; }}
</style>
</head>
<body>
<h1>Glueck Visual Review (Figma vs Android)</h1>
<p>Crops separated on tall scrollable screens into <b>top (0..{TOP_CONTENT_HEIGHT}dp)</b>, <b>nav (bottom {NAV_STRIP_HEIGHT}dp)</b>, and <b>scroll (bottom {DEFAULT_VIEWPORT_HEIGHT}dp)</b>.</p>
<table>
<thead><tr><th>Screen</th><th>Theme</th><th>Region</th><th>Mean Δ RGB</th><th>Pixels &gt; 15</th><th>Side-by-Side / Overlay / Diff</th></tr></thead>
<tbody>
{render_rows(rows)}
</tbody>
</table>
{reg_section}
</body>
</html>
"""
    (out_dir / "index.html").write_text(doc, encoding="utf-8")


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate Figma vs Android visual diffs and optional baseline regression checks.")
    parser.add_argument("--screens", default="S01,S04,S07,S12,S13", help="Comma-separated screen codes (e.g. S01,S04,S07,S12,S13)")
    parser.add_argument("--themes", default="light,dark", help="Comma-separated themes (light,dark)")
    parser.add_argument("--android-dir", default="build/review89/android", help="Directory containing pulled Android PNGs")
    parser.add_argument("--figma-dir", default="docs/assets/figma", help="Directory containing Figma 1x PNG references")
    parser.add_argument("--out-dir", default="build/review89/diff", help="Output directory for diff images and index.html")
    parser.add_argument("--baseline-dir", default="", help="Optional directory of approved Android baseline PNGs")
    parser.add_argument("--nav-screens", default="S01,S04,S13", help="Tall screens with a floating bottom nav")
    parser.add_argument("--require-easy", action="store_true", help="Require EasyMode evidence in addition to Normal")
    args = parser.parse_args()

    screens = parse_csv(args.screens)
    themes = [t.lower() for t in parse_csv(args.themes)]
    android_dir = Path(args.android_dir)
    figma_dir = Path(args.figma_dir)
    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    nav_screens = set(parse_csv(args.nav_screens))

    rows: list[dict[str, str]] = []
    required_captures: set[Path] = set()
    missing_evidence = False

    print(f"{'Screen':<10} {'Theme':<6} {'Region':<8} {'Mean dRGB':>10} {'>15 (%)':>9}  Output")
    print("-" * 78)

    for screen in screens:
        for theme in themes:
            production_nav = screen == "APP-NAV"
            reference = "S04" if production_nav else screen
            figma_path = figma_dir / f"{reference}_{theme}.png"
            android_path = android_dir / f"vi_{screen}_{theme}_normal.png"
            scroll_path = android_dir / f"vi_{screen}_{theme}_normal_scroll.png"

            if not figma_path.is_file():
                print(f"[MISSING FIGMA] {figma_path}", file=sys.stderr)
                missing_evidence = True
                continue

            figma_im = Image.open(figma_path).convert("RGB")
            fw, fh = figma_im.size
            if fw != TARGET_WIDTH or fh < DEFAULT_VIEWPORT_HEIGHT:
                raise ValueError(f"{figma_path} must be a 1x frame of width {TARGET_WIDTH} and height ≥{DEFAULT_VIEWPORT_HEIGHT}")
            long_layout = fh > DEFAULT_VIEWPORT_HEIGHT + 5 and not production_nav
            expected = [android_path]
            if long_layout:
                expected.append(scroll_path)
            if args.require_easy and not production_nav and screen != "S07_empty":
                expected.append(android_dir / f"vi_{screen}_{theme}_easy.png")
                if long_layout:
                    expected.append(android_dir / f"vi_{screen}_{theme}_easy_scroll.png")
                if screen == "S07":
                    expected.append(android_dir / f"vi_{screen}_{theme}_easy_scroll.png")
                    if theme == "light":
                        expected.extend(android_dir / f"vi_S07_ime_light_{mode}.png" for mode in ("normal", "easy"))
            required_captures.update(expected)
            missing = [path for path in expected if not path.is_file()]
            if missing:
                for path in missing:
                    print(f"[MISSING ANDROID] {path}", file=sys.stderr)
                missing_evidence = True
                continue
            for path in expected[1:]:
                with Image.open(path) as capture:
                    if capture.size != ANDROID_CAPTURE_SIZE:
                        raise ValueError(f"{path} has size {capture.size}; expected {ANDROID_CAPTURE_SIZE}")
                    capture.verify()
            android_im = load_scaled_android(android_path, fw, DEFAULT_VIEWPORT_HEIGHT)

            if production_nav:
                nav_fig = figma_im.crop((0, fh - NAV_STRIP_HEIGHT, fw, fh))
                nav_and = android_im.crop((0, android_im.height - NAV_STRIP_HEIGHT, fw, android_im.height))
                sheet, mean, pct = make_panel_strip(nav_fig, nav_and, f"Figma {reference} {theme} nav", "Android MainActivity nav")
                name = f"{screen}_{theme}_nav_diff.png"
                sheet.save(out_dir / name)
                rows.append({"screen": screen, "theme": theme, "region": "production nav",
                             "mean_diff": f"{mean:.2f}", "pct_gt_15": f"{pct:.2f}%", "image": name})
                print(f"{screen:<10} {theme:<6} {'nav':<8} {mean:>10.2f} {pct:>8.2f}%  {name}")
            elif long_layout:
                has_nav = screen in nav_screens
                top_h = TOP_CONTENT_HEIGHT if has_nav else DEFAULT_VIEWPORT_HEIGHT
                top_fig = figma_im.crop((0, 0, fw, top_h))
                top_and = android_im.crop((0, 0, fw, top_h))
                top_sheet, mean_top, pct_top = make_panel_strip(
                    top_fig, top_and, f"Figma {screen} {theme} (top)", f"Android {screen} {theme} (top)"
                )
                top_name = f"{screen}_{theme}_top_diff.png"
                top_sheet.save(out_dir / top_name)
                print(f"{screen:<10} {theme:<6} {'top':<8} {mean_top:>10.2f} {pct_top:>8.2f}%  {top_name}")
                rows.append({
                    "screen": screen, "theme": theme, "region": f"top (0..{top_h}dp)",
                    "mean_diff": f"{mean_top:.2f}", "pct_gt_15": f"{pct_top:.2f}%", "image": top_name,
                })

                scroll_and = load_scaled_android(scroll_path, fw, DEFAULT_VIEWPORT_HEIGHT)
                nav_h = NAV_STRIP_HEIGHT if has_nav else 0
                if has_nav:
                    nav_fig = figma_im.crop((0, fh - nav_h, fw, fh))
                    nav_and = scroll_and.crop((0, scroll_and.height - nav_h, fw, scroll_and.height))
                    nav_sheet, mean_nav, pct_nav = make_panel_strip(
                        nav_fig, nav_and, f"Figma {screen} {theme} (nav)", f"Android {screen} {theme} (nav)"
                    )
                    nav_name = f"{screen}_{theme}_nav_diff.png"
                    nav_sheet.save(out_dir / nav_name)
                    print(f"{screen:<10} {theme:<6} {'nav':<8} {mean_nav:>10.2f} {pct_nav:>8.2f}%  {nav_name}")
                    rows.append({
                        "screen": screen, "theme": theme, "region": f"nav (bottom {nav_h}dp)",
                        "mean_diff": f"{mean_nav:.2f}", "pct_gt_15": f"{pct_nav:.2f}%", "image": nav_name,
                    })
                scroll_and = scroll_and.crop((0, 0, fw, DEFAULT_VIEWPORT_HEIGHT - nav_h))
                scroll_fig = figma_im.crop((0, fh - DEFAULT_VIEWPORT_HEIGHT, fw, fh - nav_h))
                sheet, mean, pct = make_panel_strip(scroll_fig, scroll_and, f"Figma {screen} {theme} (bottom)", "Android scrolled content")
                name = f"{screen}_{theme}_scroll_diff.png"
                sheet.save(out_dir / name)
                print(f"{screen:<10} {theme:<6} {'scroll':<8} {mean:>10.2f} {pct:>8.2f}%  {name}")
                rows.append({"screen": screen, "theme": theme, "region": "scrolled content",
                             "mean_diff": f"{mean:.2f}", "pct_gt_15": f"{pct:.2f}%", "image": name})
            else:
                full_sheet, mean_full, pct_full = make_panel_strip(
                    figma_im, android_im, f"Figma {screen} {theme}", f"Android {screen} {theme}"
                )
                full_name = f"{screen}_{theme}_full_diff.png"
                full_sheet.save(out_dir / full_name)
                print(f"{screen:<10} {theme:<6} {'full':<8} {mean_full:>10.2f} {pct_full:>8.2f}%  {full_name}")
                rows.append({
                    "screen": screen, "theme": theme, "region": f"full ({fw}x{fh}dp)",
                    "mean_diff": f"{mean_full:.2f}", "pct_gt_15": f"{pct_full:.2f}%", "image": full_name,
                })

    reg_rows: list[dict[str, str]] = []
    if args.baseline_dir:
        baseline_dir = Path(args.baseline_dir)
        if not baseline_dir.is_dir():
            print(f"[MISSING BASELINE DIRECTORY] {baseline_dir}", file=sys.stderr)
            missing_evidence = True
        else:
            print("\nBaseline regression comparison:")
            for cur_file in sorted(path for path in required_captures if path.is_file()):
                base_file = baseline_dir / cur_file.name
                if not base_file.is_file():
                    print(f"[MISSING BASELINE] {base_file}", file=sys.stderr)
                    missing_evidence = True
                    continue
                cur_im = Image.open(cur_file).convert("RGB")
                base_im = Image.open(base_file).convert("RGB")
                if base_im.size != cur_im.size:
                    raise ValueError(f"Baseline size mismatch for {base_file}: {base_im.size} != {cur_im.size}")
                reg_sheet, mean_reg, pct_reg = make_panel_strip(
                    base_im.resize((TARGET_WIDTH, DEFAULT_VIEWPORT_HEIGHT), Image.Resampling.LANCZOS),
                    cur_im.resize((TARGET_WIDTH, DEFAULT_VIEWPORT_HEIGHT), Image.Resampling.LANCZOS),
                    f"Baseline ({cur_file.name})",
                    f"Current ({cur_file.name})",
                )
                reg_name = f"reg_{cur_file.stem}.png"
                reg_sheet.save(out_dir / reg_name)
                print(f"  {cur_file.name:<34} mean dRGB={mean_reg:.2f}, >15={pct_reg:.2f}% -> {reg_name}")
                reg_rows.append({
                    "screen": cur_file.stem, "theme": "-", "region": "baseline vs current",
                    "mean_diff": f"{mean_reg:.2f}", "pct_gt_15": f"{pct_reg:.2f}%", "image": reg_name,
                })

    build_html_report(out_dir, rows, reg_rows)
    print(f"\nReport written to: {out_dir / 'index.html'}")
    return 1 if missing_evidence or not rows else 0


if __name__ == "__main__":
    sys.exit(main())
