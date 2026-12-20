"""Synthetic information comparison. Run from anywhere with Python 3."""
import csv
from itertools import product
from collections import defaultdict
from pathlib import Path

def compare():
    # Same independent expected table as DecisionTableTest. MARK means known active wound.
    rows, groups = [], defaultdict(set)
    for nerve, toe, photo in product(
        ["ok", "reduced", "failed", "failed again", "unreliable", "unreliable again"],
        ["captured", "flat", "one-sided", "unreadable", "skipped"],
        ["clear", "known wound", "skipped"]
    ):
        missing = (nerve not in ("ok", "reduced"), toe in ("unreadable", "skipped"), photo == "skipped")
        if photo == "known wound":
            status = "Refer"
        elif nerve in ("failed", "unreliable"):
            status = "Repeat"
        elif nerve == "reduced":
            status = "Refer"
        elif nerve == "ok" and toe == "captured" and photo == "clear":
            status = "Normal"
        else:
            status = "Monitor"
        groups[status].add(missing)
        rows.append((nerve, toe, photo, status, *map(int, missing)))
    assert len(rows) == 90
    assert sum(any(r[4:]) for r in rows) == 78
    assert not any(r[3] == "Normal" and any(r[4:]) for r in rows)
    recoverable = sum(len(groups[r[3]]) == 1 for r in rows)
    print("Unique missing-check pattern from status alone", recoverable, "of", len(rows))
    print("Unique pattern when all three fields retained", len(rows), "of", len(rows))
    with Path(__file__).with_name("synthetic-comparison.csv").open("w", newline="") as file:
        writer = csv.writer(file, lineterminator="\n")
        writer.writerow(["nerve", "toe", "photo", "expected", "nerve_unknown", "toe_missing", "photo_missing"])
        writer.writerows(rows)

if __name__ == "__main__":
    compare()
