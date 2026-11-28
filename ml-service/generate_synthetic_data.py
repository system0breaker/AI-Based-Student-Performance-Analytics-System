"""
Generates a fake-but-believable cohort of 800 students for when the UCI
dataset isn't available.

Each student gets a hidden "ability" score and every feature is derived from
it plus its own noise, so features correlate the way you'd expect (good
attendance tends to go with good internals) without being copies of each
other. The label is drawn from a noisy logistic function of the features,
which means some strong students still fail and some weak ones scrape
through. That's on purpose: a perfectly separable dataset would make any
model look brilliant and tell us nothing.
"""

import numpy as np
import pandas as pd

from features import FEATURE_NAMES

N_STUDENTS = 800
SEED = 42


def generate(n=N_STUDENTS, seed=SEED):
    rng = np.random.default_rng(seed)

    ability = rng.beta(2.5, 2.0, size=n)

    def noisy(scale, offset, sd, lo, hi):
        return np.clip(ability * scale + offset + rng.normal(0, sd, n), lo, hi)

    attendance = noisy(55, 45, 7, 40, 100)
    internal1 = noisy(15, 3, 2.5, 0, 20)
    internal2 = noisy(15, 2, 2.8, 0, 20)

    # Around 40% of the cohort hasn't sat internal 3 yet. The model has to
    # cope with that, because faculty will run predictions mid-semester.
    internal3 = noisy(15, 2, 3.0, 0, 20)
    internal3[rng.random(n) < 0.40] = 0.0

    assignment = noisy(7, 2, 1.3, 0, 10)
    lab = noisy(14, 4, 2.2, 0, 20)
    prev_cgpa = noisy(6.5, 3, 0.8, 0, 10)
    backlogs = np.clip(np.round((1 - ability) * 3.2 + rng.normal(0, 0.9, n) - 0.6), 0, 10).astype(int)
    study_hours = np.clip(np.round(ability * 22 + 3 + rng.normal(0, 4, n)), 0, 40).astype(int)

    # Internal 3 only counts for students who actually sat it - a zero there
    # means "not conducted", not "scored zero", so it shouldn't add risk.
    logit = (
        8.9
        - 0.055 * attendance
        - 0.11 * internal1
        - 0.10 * internal2
        - 0.08 * internal3
        - 0.12 * assignment
        - 0.06 * lab
        - 0.35 * prev_cgpa
        + 0.55 * backlogs
        - 0.04 * study_hours
        + rng.normal(0, 1.0, n)
    )
    at_risk = (rng.random(n) < 1 / (1 + np.exp(-logit))).astype(int)

    df = pd.DataFrame({
        "attendance_percent": attendance.round(2),
        "internal1_avg": internal1.round(2),
        "internal2_avg": internal2.round(2),
        "internal3_avg": internal3.round(2),
        "assignment_avg": assignment.round(2),
        "lab_avg": lab.round(2),
        "prev_cgpa": prev_cgpa.round(2),
        "backlogs": backlogs,
        "study_hours_per_week": study_hours,
    })
    df = df[FEATURE_NAMES]
    df["at_risk"] = at_risk
    return df


if __name__ == "__main__":
    data = generate()
    print(data.describe().round(2).T)
    print(f"\nat-risk share: {data['at_risk'].mean():.1%}")
