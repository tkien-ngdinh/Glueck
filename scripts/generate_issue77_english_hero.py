"""Create English copies of the onboarding art while retaining the supplied Vietnamese artwork."""

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont


ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "app/src/main/res"
FONT = RES / "font/plus_jakarta_sans_regular.ttf"
FONT_BOLD = RES / "font/plus_jakarta_sans_semibold.ttf"


def color(hex_value: str) -> tuple[int, int, int]:
    value = hex_value.removeprefix("#")
    return tuple(int(value[index : index + 2], 16) for index in (0, 2, 4))


def box(draw: ImageDraw.ImageDraw, size: tuple[int, int], bounds: tuple[float, float, float, float], fill: str) -> tuple[int, int, int, int]:
    width, height = size
    rect = (round(bounds[0] * width), round(bounds[1] * height), round(bounds[2] * width), round(bounds[3] * height))
    draw.rectangle(rect, fill=color(fill))
    return rect


def label(
    draw: ImageDraw.ImageDraw,
    size: tuple[int, int],
    bounds: tuple[float, float, float, float],
    text: str,
    *,
    fill: str,
    ink: str,
    font_size: int,
    bold: bool = False,
    align: str = "left",
    y_offset: int = 0,
    paint_background: bool = True,
) -> None:
    width, height = size
    if paint_background:
        rect = box(draw, size, bounds, fill)
    else:
        rect = tuple(round(v * edge) for v, edge in zip(bounds, (width, height, width, height)))
    font = ImageFont.truetype(str(FONT_BOLD if bold else FONT), font_size)
    text_box = draw.textbbox((0, 0), text, font=font)
    text_width = text_box[2] - text_box[0]
    if align == "center":
        x = rect[0] + (rect[2] - rect[0] - text_width) // 2
    elif align == "right":
        x = rect[2] - text_width
    else:
        x = rect[0]
    y = rect[1] + y_offset - text_box[1]
    draw.text((x, y), text, font=font, fill=color(ink))


def pill_label(
    draw: ImageDraw.ImageDraw,
    size: tuple[int, int],
    bounds: tuple[float, float, float, float],
    text: str,
    *,
    fill: str,
    ink: str,
    font_size: int,
) -> None:
    width, height = size
    rect = tuple(round(v * edge) for v, edge in zip(bounds, (width, height, width, height)))
    draw.rounded_rectangle(rect, radius=(rect[3] - rect[1]) // 2, fill=color(fill))
    font = ImageFont.truetype(str(FONT_BOLD), font_size)
    text_box = draw.textbbox((0, 0), text, font=font)
    x = rect[0] + (rect[2] - rect[0] - (text_box[2] - text_box[0])) // 2
    y = rect[1] + (rect[3] - rect[1] - (text_box[3] - text_box[1])) // 2 - text_box[1]
    draw.text((x, y), text, font=font, fill=color(ink))


def localized_pill(
    im: Image.Image,
    original: Image.Image,
    pill_bounds: tuple[float, float, float, float],
    icon_right: float,
    text_bounds: tuple[float, float, float, float],
    text: str,
    *,
    fill: str,
    ink: str,
    font_size: int,
    y_offset: int,
) -> None:
    width, height = im.size
    rect = tuple(round(v * edge) for v, edge in zip(pill_bounds, (width, height, width, height)))
    rect = (rect[0], rect[1], rect[2] - 1, rect[3] - 1)
    draw = ImageDraw.Draw(im)
    draw.rounded_rectangle(rect, radius=(rect[3] - rect[1]) // 2, fill=color(fill))
    icon_art_right = round(icon_right * width)
    icon_art = original.crop((rect[0], rect[1], icon_art_right, rect[3] + 1))
    im.paste(icon_art, (rect[0], rect[1]))
    label(
        ImageDraw.Draw(im),
        im.size,
        text_bounds,
        text,
        fill=fill,
        ink=ink,
        font_size=font_size,
        bold=True,
        y_offset=y_offset,
        paint_background=False,
    )


def erase_gradient_label(
    im: Image.Image,
    bounds: tuple[float, float, float, float],
) -> None:
    """Erase a label on a smooth gradient by interpolating its scanline colors."""
    width, height = im.size
    x0, y0, x1, y1 = (round(bounds[0] * width), round(bounds[1] * height), round(bounds[2] * width), round(bounds[3] * height))
    pixels = im.load()
    for y in range(y0, y1):
        left = pixels[x0, y]
        right = pixels[x1, y]
        span = max(1, x1 - x0)
        for fill_x in range(x0 + 1, x1):
            ratio = (fill_x - x0) / span
            pixels[fill_x, y] = tuple(round(left[i] * (1 - ratio) + right[i] * ratio) for i in range(3))


def localize(page: int, source: Path, destination: Path, dark: bool) -> None:
    im = Image.open(source).convert("RGB")
    original = im.copy()
    draw = ImageDraw.Draw(im)
    fg = "#F5F5F7" if dark else "#101827"
    muted = "#A4A4AB" if dark else "#667085"
    white = "#F5F5F7"
    black = "#101827"
    card = "#1C1C1E" if dark else "#FFFFFF"
    opposite = "#FFFFFF" if dark else "#101827"
    skip_fill = "#24494C" if not dark else "#24494C"

    if page == 1:
        skip_bounds = (0.79, 0.104, 0.95, 0.178) if not dark else (0.77, 0.104, 0.96, 0.178)
        pill_label(draw, im.size, skip_bounds, "Skip", fill=skip_fill, ink=white, font_size=12)
        if dark:
            pills = [
                ((0.07, 0.264, 0.425, 0.354), 0.17, (0.20, 0.282, 0.435, 0.324), "Family profile", card, fg, 12, 7),
                ((0.545, 0.352, 0.935, 0.442), 0.648, (0.674, 0.374, 0.953, 0.411), "Visit · 3:30 PM", card, fg, 11, 10),
                ((0.09, 0.744, 0.505, 0.832), 0.19, (0.204, 0.75, 0.50, 0.82), "Medication reminder", card, fg, 11, 9),
                ((0.585, 0.844, 0.92, 0.934), 0.682, (0.715, 0.86, 0.92, 0.92), "Ask Glueck", opposite, black, 11, 8),
            ]
        else:
            pills = [
                ((0.046, 0.266, 0.422, 0.354), 0.145, (0.16, 0.294, 0.415, 0.324), "Family profile", card, fg, 13, 7),
                ((0.548, 0.354, 0.961, 0.44), 0.655, (0.666, 0.374, 0.953, 0.411), "Visit · 3:30 PM", card, fg, 11, 10),
                ((0.067, 0.744, 0.507, 0.832), 0.174, (0.183, 0.75, 0.50, 0.82), "Medication reminder", card, fg, 11, 9),
                ((0.595, 0.844, 0.948, 0.934), 0.695, (0.713, 0.86, 0.92, 0.92), "Ask Glueck", opposite, white, 11, 8),
            ]
        for pill, icon_right, text_bounds, text, fill, ink, size, y_offset in pills:
            localized_pill(
                im,
                original,
                pill,
                icon_right,
                text_bounds,
                text,
                fill=fill,
                ink=ink,
                font_size=size,
                y_offset=y_offset,
            )

    elif page == 2:
        skip_bounds = (0.79, 0.104, 0.95, 0.178) if not dark else (0.77, 0.104, 0.96, 0.178)
        pill_label(draw, im.size, skip_bounds, "Skip", fill=skip_fill, ink=white, font_size=12)
        bubble_fill = "#F5F5F7" if dark else "#101827"
        bubble_ink = "#101827" if dark else "#F5F5F7"
        for bounds, text, y_offset in [
            ((0.34, 0.34, 0.92, 0.39), "Remind me to prepare the records", 7),
            ((0.34, 0.39, 0.92, 0.44), "and tell Ha about Mum's visit.", 3),
        ]:
            label(draw, im.size, bounds, text, fill=bubble_fill, ink=bubble_ink, font_size=12, y_offset=y_offset)

        # The card is flat inside its rounded border. Repaint only the text column so no
        # Vietnamese glyph fragments remain when an English phrase is shorter.
        draw.rectangle((round(0.205 * im.width), round(0.496 * im.height), round(0.93 * im.width), round(0.84 * im.height)), fill=color(card))
        rows = [
            ((0.217, 0.49, 0.62, 0.54), "Prepare records", fg, True, 6),
            ((0.217, 0.54, 0.62, 0.59), "Documents to bring", muted, False, 4),
            ((0.80, 0.50, 0.95, 0.56), "1 file", fg, True, 10),
            ((0.217, 0.61, 0.62, 0.66), "Follow-up visit", fg, True, 6),
            ((0.217, 0.66, 0.62, 0.71), "Today", muted, False, 4),
            ((0.80, 0.62, 0.95, 0.68), "4:00 PM", fg, True, 10),
            ((0.217, 0.75, 0.62, 0.80), "Message Ha", fg, True, 6),
            ((0.217, 0.80, 0.62, 0.85), "Family chat", muted, False, 4),
            ((0.80, 0.76, 0.95, 0.82), "1 msg", fg, True, 10),
        ]
        for bounds, text, ink, bold, y_offset in rows:
            label(draw, im.size, bounds, text, fill=card, ink=ink, font_size=11 if not bold else 12, bold=bold, y_offset=y_offset, paint_background=False)
        button = tuple(round(v * edge) for v, edge in zip((0.07, 0.848, 0.93, 0.946), (im.width, im.height, im.width, im.height)))
        draw.rounded_rectangle(button, radius=(button[3] - button[1]) // 2, fill=color(opposite))
        button_text = "Review and confirm"
        font = ImageFont.truetype(str(FONT_BOLD), 12)
        bounds = draw.textbbox((0, 0), button_text, font=font)
        x = button[0] + (button[2] - button[0] - (bounds[2] - bounds[0])) // 2
        y = button[1] + (button[3] - button[1] - (bounds[3] - bounds[1])) // 2 - bounds[1]
        draw.text((x, y), button_text, font=font, fill=color(black if dark else white))

    elif page == 3:
        skip_bounds = (0.79, 0.104, 0.95, 0.178) if not dark else (0.77, 0.104, 0.96, 0.178)
        pill_label(draw, im.size, skip_bounds, "Skip", fill=skip_fill, ink=white, font_size=12)
        erase_gradient_label(im, (0.325, 0.386, 0.675, 0.424))
        erase_gradient_label(im, (0.37, 0.55, 0.63, 0.596))
        for bounds, text, y_offset in [
            ((0.27, 0.38, 0.73, 0.44), "Next dose in", 10),
            ((0.32, 0.54, 0.68, 0.60), "minutes", 8),
        ]:
            font = ImageFont.truetype(str(FONT), 12)
            text_width = draw.textlength(text, font=font)
            x = (im.width - text_width) / 2
            y = round(bounds[1] * im.height) + y_offset
            draw.text((x, y), text, font=font, fill=color("#E6EAF1"))
        draw.rectangle((round(0.19 * im.width), round(0.856 * im.height), round(0.80 * im.width), round(0.94 * im.height)), fill=color(card))
        label(draw, im.size, (0.196, 0.86, 0.48, 0.90), "Today", fill=card, ink=fg, font_size=12, bold=True, y_offset=5, paint_background=False)
        label(
            draw,
            im.size,
            (0.196, 0.90, 0.90, 0.97),
            "Open Minh Anh's profile to view schedule.",
            fill=card,
            ink=muted,
            font_size=10,
            y_offset=3,
            paint_background=False,
        )

    destination.parent.mkdir(parents=True, exist_ok=True)
    im.save(destination, optimize=True)


for theme, source_dir, output_dir in [
    ("light", RES / "drawable-nodpi", RES / "drawable-en-nodpi"),
    ("dark", RES / "drawable-night-nodpi", RES / "drawable-en-night-nodpi"),
]:
    for page in range(1, 4):
        source = source_dir / f"intro_0{page}_hero.png"
        localize(page, source, output_dir / source.name, dark=theme == "dark")
