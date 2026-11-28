#!/usr/bin/env python3
"""
Đồng bộ snapshot GitHub Issues & Pull Requests sang Google Sheet (tab `GitHub Sync`)
bằng `gh` CLI và `gsheets` CLI (không nhân bản nhập tay).

Cách chạy:
  python scripts/sync_github_to_sheet.py --repo tkien-ngdinh/Glueck --sheet-id <SPREADSHEET_ID>
"""

import argparse
import json
import shutil
import subprocess
import sys
from datetime import datetime, timezone


def run_cmd(cmd: list[str]) -> str:
    resolved = [shutil.which(cmd[0]) or cmd[0], *cmd[1:]]
    res = subprocess.run(resolved, capture_output=True, text=True, encoding="utf-8")
    if res.returncode != 0:
        raise RuntimeError(f"Command failed ({' '.join(cmd)}): {res.stderr.strip()}")
    return res.stdout


def main() -> int:
    parser = argparse.ArgumentParser(description="Sync GitHub Issues to Glueck Tracking Sheet")
    parser.add_argument("--repo", default="tkien-ngdinh/Glueck")
    parser.add_argument("--sheet-id", required=True)
    args = parser.parse_args()

    raw_issues = run_cmd([
        "gh", "issue", "list",
        "--repo", args.repo,
        "--state", "all",
        "--limit", "300",
        "--json", "number,title,state,assignees,labels,milestone,updatedAt,url",
    ])
    issues = json.loads(raw_issues)

    rows = [[
        "Số Issue", "Tiêu đề", "Trạng thái", "Phụ trách", "Nhãn (Labels)",
        "Mốc (Milestone)", "Cập nhật (UTC)", "Link GitHub"
    ]]
    for item in sorted(issues, key=lambda x: x["number"]):
        assignees = ", ".join(a["login"] for a in item.get("assignees", [])) or "Chưa gán"
        labels = ", ".join(lb["name"] for lb in item.get("labels", []))
        milestone = (item.get("milestone") or {}).get("title") or "Chưa gắn"
        state_vi = "Đã đóng" if item["state"] == "CLOSED" else "Đang mở"
        rows.append([
            f"#{item['number']}",
            item["title"],
            state_vi,
            assignees,
            labels,
            milestone,
            item["updatedAt"][:16].replace("T", " "),
            item["url"],
        ])

    sync_stamp = datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M UTC")
    payload = [
        {"op": "clear", "range": "GitHub Sync!A1:H400"},
        {"op": "write", "range": "GitHub Sync!A1", "data": [[f"Đồng bộ tự động từ GitHub ({args.repo}) lúc {sync_stamp}"]]},
        {"op": "write", "range": "GitHub Sync!A2", "data": rows},
    ]

    tmp_file = "sync_batch_tmp.json"
    with open(tmp_file, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False)

    try:
        run_cmd(["gsheets", "mutate", "batch", args.sheet_id, "-f", tmp_file])
    finally:
        import os
        if os.path.exists(tmp_file):
            os.remove(tmp_file)

    print(f"Synced {len(issues)} issues to sheet {args.sheet_id}.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
