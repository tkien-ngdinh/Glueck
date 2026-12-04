import hashlib
import json
import sqlite3
import subprocess
import sys
import tempfile
import unittest
from contextlib import closing
from pathlib import Path


SCRIPT = Path(__file__).resolve().parents[4] / "scripts" / "build_dav_catalog.py"


class BuildDavCatalogTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.source = self.root / "source.jsonl"
        self.output = self.root / "catalog.sqlite"
        self.checksum = self.root / "catalog.sha256"
        self.rows = [
            dict(source_id=1, medicine_name="Thuốc A", normalized_name="thuoc a", registration_number="R1", active_ingredient_text="Cefixime", strength_text="100mg", dosage_form="viên nén", manufacturer_name="Hãng A", source_url="https://example.test/1", retrieved_at_utc="2026-11-27T00:00:00Z"),
            dict(source_id=2, medicine_name="Thuốc A", normalized_name="thuoc a", registration_number="R2", active_ingredient_text="Cefixime", strength_text="200mg", dosage_form="viên nang", manufacturer_name=None, source_url="https://example.test/2", retrieved_at_utc="2026-11-27T00:00:00Z"),
        ]

    def write_rows(self, rows):
        self.source.write_text("".join(json.dumps(row, ensure_ascii=False) + "\n" for row in rows), encoding="utf-8")

    def build(self, expected_rows=2, extra=()):
        return subprocess.run([sys.executable, "-B", str(SCRIPT), "--input", str(self.source), "--output", str(self.output), "--checksum", str(self.checksum), "--expected-rows", str(expected_rows), "--expected-input-sha256", hashlib.sha256(self.source.read_bytes()).hexdigest(), *extra], text=True, capture_output=True)

    def test_preserves_null_originals_and_distinct_ids(self):
        self.write_rows(self.rows)
        result = self.build()
        self.assertEqual(0, result.returncode, result.stderr)
        with closing(sqlite3.connect(self.output)) as db:
            self.assertEqual("ok", db.execute("PRAGMA integrity_check").fetchone()[0])
            self.assertIn("fts5", db.execute("SELECT sql FROM sqlite_master WHERE name='medicines_fts'").fetchone()[0].lower())
            self.assertEqual([(1, "Thuốc A", "100mg", "viên nén", "Hãng A"), (2, "Thuốc A", "200mg", "viên nang", None)], db.execute("SELECT source_id, medicine_name, strength_text, dosage_form, manufacturer_name FROM medicines ORDER BY source_id").fetchall())
            self.assertEqual(2, db.execute("SELECT count(*) FROM medicines").fetchone()[0])
            self.assertEqual(2, db.execute("SELECT count(*) FROM medicines_fts").fetchone()[0])
        self.assertEqual(hashlib.sha256(self.output.read_bytes()).hexdigest(), self.checksum.read_text().split()[0])

    def test_rejects_duplicate_id_without_publishing_output(self):
        self.write_rows([self.rows[0], {**self.rows[1], "source_id": 1}])
        result = self.build()
        self.assertNotEqual(0, result.returncode)
        self.assertIn("duplicate source_id", result.stderr)
        self.assertFalse(self.output.exists())

    def test_rejects_missing_field_and_invalid_json(self):
        self.write_rows([{k: v for k, v in self.rows[0].items() if k != "source_url"}, self.rows[1]])
        self.assertIn("source_url", self.build().stderr)
        self.source.write_text("not json\n", encoding="utf-8")
        self.assertIn("JSON", self.build(expected_rows=1).stderr)

    def test_rejects_wrong_snapshot_size(self):
        self.write_rows(self.rows)
        result = self.build(expected_rows=55030)
        self.assertNotEqual(0, result.returncode)
        self.assertIn("expected 55030", result.stderr)

    def test_fts5_distinguishes_same_name_with_strength_and_form(self):
        self.write_rows(self.rows)
        self.assertEqual(0, self.build().returncode)
        sql = "SELECT m.source_id FROM medicines_fts JOIN medicines m ON m.source_id=medicines_fts.rowid WHERE medicines_fts MATCH ? ORDER BY bm25(medicines_fts,8.0,4.0,3.0,2.0,1.0),m.source_id LIMIT 5"
        with closing(sqlite3.connect(self.output)) as db:
            self.assertEqual(2, db.execute(sql, ('"200mg" AND "nang"',)).fetchone()[0])
            self.assertEqual([], db.execute(sql, ('"missingmedicine"',)).fetchall())


if __name__ == "__main__":
    unittest.main()
