"""
Builds data/processed/students_features.csv from the UCI Student
Performance dataset, or from synthetic data if the UCI file isn't there.

The UCI data comes from Portuguese secondary schools, so it doesn't have our
columns. The mapping below is an approximation (G1/G2 standing in for
internals, absences for attendance, and so on). It keeps the real
relationships between grades, failures and the final result, which is what
the model actually learns from.
"""

from pathlib import Path

import numpy as np
import pandas as pd

from features import FEATURE_NAMES
from generate_synthetic_data import generate

HERE = Path(__file__).resolve().parent
RAW_FILE = HERE / "data" / "raw" / "student-por.csv"
OUT_FILE = HERE / "data" / "processed" / "students_features.csv"
SOURCE_FILE = HERE / "data" / "processed" / "source.txt"

UCI_URL = "https://archive.ics.uci.edu/dataset/320/student+performance"
STUDY_HOURS = {1: 3, 2: 7, 3: 12, 4: 18}


def from_uci(raw):
    rng = np.random.default_rng(42)
    n = len(raw)

    g1 = raw["G1"].astype(float).to_numpy()
    g2 = raw["G2"].astype(float).to_numpy()
    failures = raw["failures"].astype(int).to_numpy()
    base_hours = raw["studytime"].map(STUDY_HOURS).to_numpy()

    # Absences run 0-93 but almost everyone is under 30. Cap there, turn it
    # into a 0-100 "presence" score, then squeeze into 40-100 because a
    # college attendance register basically never goes below 40%.
    presence = 100 - np.minimum(raw["absences"], 30) / 30 * 100
    attendance = np.clip(40 + presence * 0.6 + rng.normal(0, 2, n), 40, 100)

    internal3 = np.clip(g2 + rng.normal(0, 1, n), 0, 20)
    internal3[rng.random(n) < 0.40] = 0.0  # not conducted yet

    assignment = np.clip(1 + base_hours / 18 * 8 - failures * 1.2 + rng.normal(0, 0.8, n), 0, 10)
    lab = np.clip((g1 + g2) / 2 + rng.normal(0, 1.5, n), 0, 20)
    prev_cgpa = np.clip(g1 / 2 + rng.normal(0, 0.5, n), 0, 10)
    study_hours = np.clip(base_hours + rng.integers(-2, 3, n), 0, 40)

    df = pd.DataFrame({
        "attendance_percent": attendance.round(2),
        "internal1_avg": g1,
        "internal2_avg": g2,
        "internal3_avg": internal3.round(2),
        "assignment_avg": assignment.round(2),
        "lab_avg": lab.round(2),
        "prev_cgpa": prev_cgpa.round(2),
        "backlogs": np.clip(failures, 0, 10),
        "study_hours_per_week": study_hours.astype(int),
    })
    df = df[FEATURE_NAMES]
    df["at_risk"] = (raw["G3"] < 10).astype(int).to_numpy()
    return df


def main():
    OUT_FILE.parent.mkdir(parents=True, exist_ok=True)

    if RAW_FILE.exists():
        # The UCI CSVs are semicolon-separated.
        raw = pd.read_csv(RAW_FILE, sep=";")
        missing = {"absences", "G1", "G2", "G3", "studytime", "failures"} - set(raw.columns)
        if missing:
            raise SystemExit(f"{RAW_FILE.name} is missing columns: {sorted(missing)}")
        df = from_uci(raw)
        source = "UCI Student Performance dataset (student-por.csv)"
    else:
        print(f"Couldn't find {RAW_FILE.relative_to(HERE)}.")
        print(f"To train on real data, download it from {UCI_URL}")
        print("and drop student-por.csv into data/raw/. Using synthetic data for now.\n")
        df = generate()
        source = "Synthetic data (generate_synthetic_data.py, 800 rows, seed 42)"

    df.to_csv(OUT_FILE, index=False)
    SOURCE_FILE.write_text(source, encoding="utf-8")

    print(f"Source: {source}")
    print(f"Wrote {len(df)} rows to {OUT_FILE.relative_to(HERE)}")
    print(f"At-risk: {df['at_risk'].sum()} ({df['at_risk'].mean():.1%})")


if __name__ == "__main__":
    main()
