"""Real-snapshot tests; set DAV_JSONL, DAV_CATALOG_DB and DAV_CATALOG_SHA256."""

import hashlib
import json
import os
import sqlite3
import statistics
import time
import unittest
from contextlib import closing
from pathlib import Path


FIELDS = ("source_id", "medicine_name", "normalized_name", "registration_number", "active_ingredient_text", "strength_text", "dosage_form", "manufacturer_name", "source_url", "retrieved_at_utc")
SEARCH = "SELECT m.source_id FROM medicines_fts JOIN medicines m ON m.source_id=medicines_fts.rowid WHERE medicines_fts MATCH ? ORDER BY bm25(medicines_fts,8.0,4.0,3.0,2.0,1.0),m.source_id LIMIT 5"


class DavSnapshotTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        names = ("DAV_JSONL", "DAV_CATALOG_DB", "DAV_CATALOG_SHA256")
        if not all(os.environ.get(name) and Path(os.environ[name]).is_file() for name in names):
            raise unittest.SkipTest("real DAV JSONL/DB/checksum outside Git not supplied")
        cls.source, cls.catalog, cls.checksum = (Path(os.environ[name]) for name in names)

    def test_full_snapshot_preserves_all_original_columns(self):
        expected = self.checksum.read_text(encoding="ascii").split()[0]
        self.assertEqual(expected, hashlib.sha256(self.catalog.read_bytes()).hexdigest())
        with closing(sqlite3.connect(self.catalog.as_uri() + "?mode=ro&immutable=1", uri=True)) as db:
            self.assertEqual("ok", db.execute("PRAGMA integrity_check").fetchone()[0])
            self.assertEqual((55030, 55030), db.execute("SELECT count(*),count(distinct source_id) FROM medicines").fetchone())
            self.assertEqual(55030, db.execute("SELECT count(*) FROM medicines_fts").fetchone()[0])
            self.assertIn("fts5", db.execute("SELECT sql FROM sqlite_master WHERE name='medicines_fts'").fetchone()[0].lower())
            source_ids = set()
            with self.source.open(encoding="utf-8") as stream:
                for line in stream:
                    row = json.loads(line)
                    source_ids.add(row["source_id"])
                    actual = db.execute("SELECT " + ",".join(FIELDS) + " FROM medicines WHERE source_id=?", (row["source_id"],)).fetchone()
                    self.assertEqual(tuple(row[field] for field in FIELDS), actual)
            self.assertEqual(55030, len(source_ids))
            self.assertEqual((192, 18790, 6247, 2, 5), db.execute("SELECT sum(active_ingredient_text is null),sum(strength_text is null),sum(dosage_form is null),sum(manufacturer_name is null),sum(manufacturer_name='') FROM medicines").fetchone())

    def test_known_real_candidates_and_search_boundaries(self):
        with closing(sqlite3.connect(self.catalog.as_uri() + "?mode=ro&immutable=1", uri=True)) as db:
            self.assertEqual(65588, db.execute(SEARCH, ('"cephalothin" AND "2000mg"',)).fetchone()[0])
            self.assertEqual(23235, db.execute(SEARCH, ('"cefixime" AND "200mg"',)).fetchone()[0])
            self.assertEqual(1, db.execute(SEARCH, ('"chymotrypsin" AND "5000iu"',)).fetchone()[0])
            self.assertEqual([], db.execute(SEARCH, ('"zzzxxyyqq"',)).fetchall())

    def test_python_top_five_benchmark_not_android(self):
        queries = ('"cephalothin" AND "2000mg"', '"cefixime" AND "200mg"', '"chymotrypsin" AND "5000iu"', '"thuoc" AND "a"', '"200mg"')
        with closing(sqlite3.connect(self.catalog.as_uri() + "?mode=ro&immutable=1", uri=True)) as db:
            for query in queries:
                for _ in range(30):
                    db.execute(SEARCH, (query,)).fetchall()
                samples = []
                for _ in range(100):
                    started = time.perf_counter_ns()
                    result = db.execute(SEARCH, (query,)).fetchall()
                    samples.append((time.perf_counter_ns() - started) / 1_000_000)
                    self.assertLessEqual(len(result), 5)
                p95 = sorted(samples)[94]
                print(f"PYTHON ONLY sqlite={sqlite3.sqlite_version} query={query!r} warmup=30 runs=100 median_ms={statistics.median(samples):.3f} p95_ms={p95:.3f} max_ms={max(samples):.3f}")
                self.assertLess(p95, 50.0)


if __name__ == "__main__":
    unittest.main()
