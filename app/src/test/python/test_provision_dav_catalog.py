import base64
import hashlib
import importlib.util
import io
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

SCRIPTS = Path(__file__).resolve().parents[4] / "scripts"
sys.path.insert(0, str(SCRIPTS))
import provision_dav_catalog as provisioner


class ProvisionDavCatalogTest(unittest.TestCase):
    def test_checksum_failure_never_touches_device(self):
        with tempfile.TemporaryDirectory(prefix="catalog with spaces ") as folder:
            db = Path(folder) / "catalog sample.sqlite"
            db.write_bytes(b"catalog")
            checksum = Path(str(db) + ".sha256")
            checksum.write_text("0" * 64)
            with patch.object(provisioner.subprocess, "run") as run:
                with self.assertRaises(ValueError):
                    provisioner.provision("adb path with spaces", "test-serial", db, checksum)
                run.assert_not_called()

    def test_running_reader_aborts_before_transfer_or_replacement(self):
        with patch.object(provisioner.subprocess, "run") as run:
            run.return_value = subprocess.CompletedProcess([], 0, stdout="1234")
            with self.assertRaises(RuntimeError):
                provisioner.stop_readers(["adb", "shell"])
            self.assertIn("am force-stop", run.call_args_list[0].args[0][-1])

    def test_restarted_reader_before_commit_keeps_guard_and_never_replaces(self):
        with tempfile.TemporaryDirectory(prefix="catalog with spaces ") as folder:
            db = Path(folder) / "source catalog.sqlite"
            db.write_bytes(b"catalog")
            digest = hashlib.sha256(db.read_bytes()).hexdigest()
            checksum = Path(str(db) + ".sha256")
            checksum.write_text(digest)
            commands = []
            checks = 0
            def run(args, **kwargs):
                nonlocal checks
                commands.append(args[-1])
                stdout = ""
                if args[-1].startswith("pidof"):
                    checks += 1
                    stdout = "" if checks == 1 else "4321"
                elif "sha256sum" in args[-1]:
                    stdout = digest + " incoming"
                return subprocess.CompletedProcess(args, 0, stdout=stdout)
            class Transfer:
                def __init__(self, *args, **kwargs):
                    self.stdin = io.BytesIO()
                    self.returncode = 0
                def __enter__(self): return self
                def __exit__(self, *args): return False
            with patch.object(provisioner.subprocess, "run", side_effect=run), patch.object(provisioner.subprocess, "Popen", Transfer):
                with self.assertRaises(RuntimeError):
                    provisioner.provision("adb path with spaces", "serial", db, checksum)
            self.assertTrue(any("mkdir files/.dav_provisioning" in x for x in commands))
            self.assertFalse(any("mv " in x or "rmdir" in x for x in commands))
