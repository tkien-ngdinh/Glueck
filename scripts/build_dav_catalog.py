"""Build the immutable DAV FTS5 snapshot from the verified JSONL export."""

import argparse
import hashlib
import json
import os
import sqlite3
import sys
import tempfile
import unicodedata
from contextlib import closing
from pathlib import Path


SNAPSHOT_ROWS = 55_030
SNAPSHOT_SHA256 = "714c589d5f332cf7fefef9a3cdc95798d6191a87ab709d19db1da774a0e17e19"
SCHEMA_VERSION = "1"
FIELDS = (
    "source_id", "medicine_name", "normalized_name", "registration_number",
    "active_ingredient_text", "strength_text", "dosage_form",
    "manufacturer_name", "source_url", "retrieved_at_utc",
)
OPTIONAL = {"active_ingredient_text", "strength_text", "dosage_form", "manufacturer_name"}
ROOT = Path(__file__).resolve().parents[2] / "raw-datasets" / "GlueckFamily_DAV_Catalog"


def normalize(value):
    if value is None:
        return ""
    folded = unicodedata.normalize("NFKD", unicodedata.normalize("NFKC", value).casefold())
    return " ".join("".join(c if c.isalnum() else " " for c in folded if not unicodedata.combining(c)).split()).replace("đ", "d")


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def validate(row, line_number):
    if not isinstance(row, dict):
        raise ValueError(f"line {line_number}: expected JSON object")
    for field in FIELDS:
        if field not in row:
            raise ValueError(f"line {line_number}: missing {field}")
    source_id = row["source_id"]
    if isinstance(source_id, bool) or not isinstance(source_id, int) or source_id <= 0:
        raise ValueError(f"line {line_number}: invalid source_id")
    for field in FIELDS[1:]:
        value = row[field]
        if value is None and field in OPTIONAL:
            continue
        if not isinstance(value, str) or (field not in OPTIONAL and not value.strip()):
            raise ValueError(f"line {line_number}: invalid {field}")


def build(source, output, checksum, expected_rows, expected_input_sha256):
    if not source.is_file():
        raise ValueError(f"input JSONL not found: {source}")
    if source.resolve() in (output.resolve(), checksum.resolve()) or output.resolve() == checksum.resolve():
        raise ValueError("input, output and checksum must be different files")
    input_hash = sha256(source)
    if input_hash.lower() != expected_input_sha256.lower():
        raise ValueError(f"input SHA-256 mismatch: expected {expected_input_sha256}, got {input_hash}")
    output.parent.mkdir(parents=True, exist_ok=True)
    checksum.parent.mkdir(parents=True, exist_ok=True)

    fd, temporary_name = tempfile.mkstemp(prefix=".dav_catalog_", suffix=".sqlite", dir=output.parent)
    os.close(fd)
    temporary = Path(temporary_name)
    try:
        with closing(sqlite3.connect(temporary)) as db:
            db.execute("PRAGMA journal_mode=DELETE")
            db.execute("PRAGMA synchronous=FULL")
            db.executescript("""
                CREATE TABLE medicines (
                    source_id INTEGER PRIMARY KEY,
                    medicine_name TEXT NOT NULL,
                    normalized_name TEXT NOT NULL,
                    registration_number TEXT NOT NULL,
                    active_ingredient_text TEXT,
                    strength_text TEXT,
                    dosage_form TEXT,
                    manufacturer_name TEXT,
                    source_url TEXT NOT NULL,
                    retrieved_at_utc TEXT NOT NULL
                );
                CREATE TABLE catalog_metadata (key TEXT PRIMARY KEY, value TEXT NOT NULL);
                CREATE VIRTUAL TABLE medicines_fts USING fts5(
                    name, ingredient, strength, form, manufacturer,
                    content='', tokenize='unicode61 remove_diacritics 2'
                );
            """)
            count = 0
            null_counts = {field: 0 for field in OPTIONAL}
            first_snapshot = None
            last_snapshot = None
            with source.open("r", encoding="utf-8") as stream:
                for line_number, line in enumerate(stream, 1):
                    try:
                        row = json.loads(line)
                    except json.JSONDecodeError as exc:
                        raise ValueError(f"line {line_number}: invalid JSON: {exc.msg}") from exc
                    validate(row, line_number)
                    try:
                        db.execute(
                            "INSERT INTO medicines VALUES (?,?,?,?,?,?,?,?,?,?)",
                            tuple(row[field] for field in FIELDS),
                        )
                    except sqlite3.IntegrityError as exc:
                        raise ValueError(f"line {line_number}: duplicate source_id {row['source_id']}") from exc
                    db.execute(
                        "INSERT INTO medicines_fts(rowid,name,ingredient,strength,form,manufacturer) VALUES (?,?,?,?,?,?)",
                        (row["source_id"], normalize(row["normalized_name"]),
                         normalize(row["active_ingredient_text"]), normalize(row["strength_text"]),
                         normalize(row["dosage_form"]), normalize(row["manufacturer_name"])),
                    )
                    for field in OPTIONAL:
                        null_counts[field] += row[field] is None
                    snapshot = row["retrieved_at_utc"]
                    first_snapshot = min(first_snapshot, snapshot) if first_snapshot else snapshot
                    last_snapshot = max(last_snapshot, snapshot) if last_snapshot else snapshot
                    count += 1
            if count != expected_rows:
                raise ValueError(f"expected {expected_rows} rows, got {count}")
            metadata = {
                "schema_version": SCHEMA_VERSION,
                "input_sha256": input_hash,
                "row_count": str(count),
                "unique_source_ids": str(count),
                "snapshot_first_utc": first_snapshot,
                "snapshot_last_utc": last_snapshot,
                "null_counts_json": json.dumps(null_counts, sort_keys=True),
                "fts_version": "5",
            }
            db.executemany("INSERT INTO catalog_metadata VALUES (?,?)", metadata.items())
            if db.execute("PRAGMA integrity_check").fetchone()[0] != "ok":
                raise ValueError("SQLite integrity_check failed")
            db.commit()
        result_hash = sha256(temporary)  # Connection closed; DELETE journal has no WAL.
        os.replace(temporary, output)
        checksum.write_text(f"{result_hash}  {output.name}\n", encoding="ascii")
        print(json.dumps({"output": str(output), "checksum": str(checksum), "sha256": result_hash, **metadata}, ensure_ascii=False))
    finally:
        temporary.unlink(missing_ok=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, default=ROOT / "data" / "thuoc_dav.jsonl")
    parser.add_argument("--output", type=Path, default=ROOT / "generated" / "dav_catalog.sqlite")
    parser.add_argument("--checksum", type=Path, help="SHA-256 sidecar path (default: <output>.sha256)")
    parser.add_argument("--expected-rows", type=int, default=SNAPSHOT_ROWS)
    parser.add_argument("--expected-input-sha256", default=SNAPSHOT_SHA256)
    args = parser.parse_args()
    if args.expected_rows <= 0:
        parser.error("--expected-rows must be positive")
    try:
        build(args.input, args.output, args.checksum or Path(str(args.output) + ".sha256"), args.expected_rows, args.expected_input_sha256)
    except (ValueError, OSError, sqlite3.Error) as exc:
        parser.exit(1, f"DAV catalog build failed: {exc}\n")


if __name__ == "__main__":
    main()
