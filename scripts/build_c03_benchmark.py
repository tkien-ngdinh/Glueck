"""Draw the C03-T08 benchmark: synthetic prescriptions and receipts with ground truth from the DAV snapshot.

Medicines are drawn at random with a fixed seed, so nobody picks easy names. People, pharmacies, quantities and prices
are invented. Needs Pillow and the external catalog of docs/schemas/dav_catalog.md.
"""

import argparse
import json
import random
import re
import sqlite3
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

SEED = 126
DOCUMENTS = 30
WIDTH = 1080
FONTS = ("arial.ttf", "times.ttf", "calibri.ttf", "tahoma.ttf", "cour.ttf")
CONDITIONS = ("clean", "tilted", "blurred", "faded", "noisy")
UNITS = {"PRESCRIPTION": ("viên", "gói", "ống", "chai"), "RECEIPT": ("hộp", "vỉ", "chai", "gói")}


def medicines(catalog):
    with sqlite3.connect(f"file:{catalog.as_posix()}?mode=ro", uri=True) as db:
        rows = db.execute("SELECT source_id, medicine_name, strength_text FROM medicines ORDER BY source_id").fetchall()
    # Only what fits one printed line: the filter looks at length, never at how well a name is recognised or found.
    return [
        (source_id, name.strip(), strength.strip()) for source_id, name, strength in rows
        if strength and "\n" not in name + strength and 3 <= len(name.strip()) <= 28 and re.fullmatch(r"\d[\w.,/% ]{1,14}", strength.strip())
    ]


def squash(text):
    return re.sub(r"\s+", "", text).casefold()


def draw_document(rng, number, kind, items, condition, font_dir):
    font_name = FONTS[number % len(FONTS)]

    def font(size):
        return ImageFont.truetype(str(font_dir / font_name), size)

    image = Image.new("RGB", (WIDTH, 420 + 130 * len(items)), "white")
    draw = ImageDraw.Draw(image)
    title = "ĐƠN THUỐC" if kind == "PRESCRIPTION" else "HÓA ĐƠN BÁN LẺ"
    draw.text((WIDTH / 2, 50), title, font=font(46), fill="black", anchor="ma")
    draw.text((WIDTH / 2, 112), "MẪU GIẢ LẬP - KHÔNG CÓ GIÁ TRỊ SỬ DỤNG", font=font(24), fill="black", anchor="ma")
    who = f"Người bệnh: Người mẫu {number:02d}" if kind == "PRESCRIPTION" else f"Nhà thuốc Mẫu {number:02d}"
    draw.text((60, 170), who, font=font(28), fill="black")
    top, lines = 235, []
    for index, (source_id, name, strength) in enumerate(items, 1):
        label = name if squash(strength) in squash(name) else f"{name} {strength}"
        quantity, unit = rng.choice((1, 2, 3, 5) if kind == "RECEIPT" else (10, 14, 20, 28, 30)), rng.choice(UNITS[kind])
        if kind == "RECEIPT":
            text = f"{index}. {label} x {quantity} {unit}"
            draw.text((WIDTH - 60, top), f"{rng.randrange(12, 480)}.000", font=font(32), fill="black", anchor="ra")
        else:
            text = f"{index}. {label}   SL: {quantity} {unit}"
            draw.text((95, top + 48), "Cách dùng: theo chỉ dẫn của người kê đơn", font=font(26), fill="black")
        draw.text((60, top), text, font=font(32), fill="black")
        lines.append({"davId": source_id, "text": text, "name": name, "strength": strength,
                      "quantity": str(quantity), "unit": unit})
        top += 130 if kind == "PRESCRIPTION" else 90
    draw.text((60, top + 30), "Dữ liệu thử nghiệm Glueck", font=font(24), fill="black")
    return degrade(rng, image, condition), lines


def degrade(rng, image, condition):
    if condition == "tilted":
        return image.rotate(rng.choice((-4, -3, 3, 4)), expand=True, fillcolor="white", resample=Image.Resampling.BICUBIC)
    if condition == "blurred":
        return image.filter(ImageFilter.GaussianBlur(1.6))
    if condition == "faded":
        return image.point(lambda value: 150 + value * 80 // 255)
    if condition == "noisy":
        noise = Image.frombytes("L", image.size, rng.randbytes(image.width * image.height)).convert("RGB")
        return Image.blend(image, noise, 0.28)
    return image


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--catalog", type=Path, required=True)
    parser.add_argument("--fonts", type=Path, default=Path("C:/Windows/Fonts"))
    parser.add_argument("--output", type=Path, default=Path("app/src/androidTest/assets/c03-benchmark"))
    args = parser.parse_args()
    rng = random.Random(SEED)
    pool = medicines(args.catalog)
    args.output.mkdir(parents=True, exist_ok=True)
    documents = []
    for number in range(1, DOCUMENTS + 1):
        kind = "PRESCRIPTION" if number % 2 else "RECEIPT"
        condition = CONDITIONS[(number - 1) // 2 % len(CONDITIONS)]
        image, lines = draw_document(rng, number, kind, rng.sample(pool, rng.randint(1, 3)), condition, args.fonts)
        name = f"c03-{number:02d}.jpg"
        image.save(args.output / name, quality=80, optimize=True)
        documents.append({"file": name, "kind": kind, "condition": condition, "lines": lines})
    truth = {"seed": SEED, "eligibleMedicines": len(pool), "documents": documents}
    (args.output / "ground-truth.json").write_text(json.dumps(truth, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print(f"{len(documents)} documents, {sum(len(d['lines']) for d in documents)} medicines from {len(pool)} eligible rows")


if __name__ == "__main__":
    main()
