"""Copy an external DAV snapshot into an installed, debuggable Android app."""

import argparse
import base64
import re
import subprocess
from pathlib import Path

from build_dav_catalog import sha256


PACKAGE = "com.glueck.app"
DATABASE = "files/dav_catalog.sqlite"
SIDECAR = DATABASE + ".sha256"


def provision(adb_path, serial, catalog, checksum):
    contents = checksum.read_text(encoding="ascii").split()
    if not contents or not re.fullmatch(r"[a-fA-F0-9]{64}", contents[0]):
        raise ValueError("invalid SHA-256 sidecar")
    expected = contents[0].lower()
    if sha256(catalog) != expected:
        raise ValueError("local catalog SHA-256 does not match the sidecar")

    adb = [adb_path, "-s", serial, "shell", "-T"]
    run_as = f"run-as {PACKAGE}"
    subprocess.run([*adb, f"{run_as} mkdir -p files"], check=True)
    # Atomic reservation blocks new DAO readers before stopping existing readers.
    # A failed/interrupted transfer keeps the guard: explicit reprovision is required.
    subprocess.run([*adb, f"{run_as} mkdir files/.dav_provisioning"], check=True)
    stop_readers(adb)
    for source, destination in ((catalog, DATABASE), (checksum, SIDECAR)):
        # Windows adb can stop reading raw stdin at a Ctrl-Z byte.
        command = [*adb, f"{run_as} sh -c 'base64 -d > {destination}.incoming'"]
        with source.open("rb") as stream, subprocess.Popen(command, stdin=subprocess.PIPE) as process:
            base64.encode(stream, process.stdin)
        if process.returncode:
            raise subprocess.CalledProcessError(process.returncode, command)
    result = subprocess.run(
        [*adb, f"{run_as} sha256sum {DATABASE}.incoming"],
        check=True,
        capture_output=True,
        text=True,
    )
    transferred = result.stdout.split()
    if not transferred or transferred[0] != expected:
        raise ValueError("transferred catalog SHA-256 does not match the sidecar")
    stop_readers(adb)
    subprocess.run(
        [*adb, f"{run_as} sh -c 'mv {DATABASE}.incoming {DATABASE} && mv {SIDECAR}.incoming {SIDECAR}'"],
        check=True,
    )
    subprocess.run([*adb, f"{run_as} rmdir files/.dav_provisioning"], check=True)
    print(f"Provisioned {PACKAGE} on {serial}: sha256={expected}")


def stop_readers(adb):
    subprocess.run([*adb, f"am force-stop {PACKAGE}"], check=True)
    result = subprocess.run([*adb, f"pidof {PACKAGE}"], capture_output=True, text=True)
    if result.returncode not in (0, 1) or result.stdout.strip():
        raise RuntimeError("DAV reader process is still running; catalog was not replaced")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb", help="path to adb")
    parser.add_argument("--serial", required=True, help="device serial from adb devices")
    parser.add_argument("catalog", type=Path, help="generated dav_catalog.sqlite")
    parser.add_argument("--checksum", type=Path, help="defaults to <catalog>.sha256")
    args = parser.parse_args()
    checksum = args.checksum or args.catalog.with_name(args.catalog.name + ".sha256")
    try:
        provision(args.adb, args.serial, args.catalog, checksum)
    except (OSError, ValueError, RuntimeError, subprocess.CalledProcessError) as exc:
        parser.exit(1, f"DAV catalog provisioning failed: {exc}\n")


if __name__ == "__main__":
    main()
