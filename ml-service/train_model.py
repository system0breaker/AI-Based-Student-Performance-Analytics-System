"""
Trains the at-risk classifier and writes everything the Flask app and the
README need: the model, the scaler, the feature list and a metrics report.

Logistic regression is the model we ship. The decision tree is only here as
a sanity check - if a shallow tree crushed it, that would be worth knowing.
"""

import json
from pathlib import Path

import joblib
import matplotlib

matplotlib.use("Agg")  # no display needed, we only save to a file
import matplotlib.pyplot as plt
import numpy as np
import pandas as pd
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import (
    ConfusionMatrixDisplay,
    accuracy_score,
    confusion_matrix,
    f1_score,
    precision_score,
    recall_score,
)
from sklearn.model_selection import train_test_split
from sklearn.preprocessing import StandardScaler
from sklearn.tree import DecisionTreeClassifier

from features import FEATURE_NAMES

HERE = Path(__file__).resolve().parent
DATA_FILE = HERE / "data" / "processed" / "students_features.csv"
SOURCE_FILE = HERE / "data" / "processed" / "source.txt"
MODELS = HERE / "models"
REPORTS = HERE / "reports"


def score(name, y_true, y_pred):
    tn, fp, fn, tp = confusion_matrix(y_true, y_pred).ravel()
    return {
        "name": name,
        "accuracy": accuracy_score(y_true, y_pred),
        "precision": precision_score(y_true, y_pred, zero_division=0),
        "recall": recall_score(y_true, y_pred, zero_division=0),
        "f1": f1_score(y_true, y_pred, zero_division=0),
        "cm": (tn, fp, fn, tp),
    }


def format_scores(s):
    tn, fp, fn, tp = s["cm"]
    return "\n".join([
        s["name"],
        "-" * len(s["name"]),
        f"  Recall (at-risk)    {s['recall']:.4f}   <- primary metric",
        f"  Precision (at-risk) {s['precision']:.4f}",
        f"  F1 (at-risk)        {s['f1']:.4f}",
        f"  Accuracy            {s['accuracy']:.4f}",
        "",
        "  Confusion matrix      predicted",
        "                     not-risk  at-risk",
        f"    actual not-risk  {tn:8d} {fp:8d}",
        f"    actual at-risk   {fn:8d} {tp:8d}",
        "",
    ])


def main():
    MODELS.mkdir(exist_ok=True)
    REPORTS.mkdir(exist_ok=True)

    if not DATA_FILE.exists():
        raise SystemExit("No processed data yet - run prepare_data.py first.")

    df = pd.read_csv(DATA_FILE)
    source = SOURCE_FILE.read_text(encoding="utf-8").strip() if SOURCE_FILE.exists() else "unknown"

    X = df[FEATURE_NAMES].to_numpy(dtype=float)
    y = df["at_risk"].to_numpy()

    X_train, X_test, y_train, y_test = train_test_split(
        X, y, test_size=0.2, stratify=y, random_state=42
    )

    # Fit the scaler on the training split only, otherwise test-set
    # statistics leak into training and the scores look better than they are.
    scaler = StandardScaler().fit(X_train)
    X_train_s = scaler.transform(X_train)
    X_test_s = scaler.transform(X_test)

    # At-risk students are the minority class, and for us a missed at-risk
    # student (false negative) costs far more than a false alarm - a faculty
    # member spending ten minutes on a student who was fine is cheap.
    # class_weight='balanced' up-weights the minority class so the model
    # doesn't win by predicting "fine" for everyone.
    logreg = LogisticRegression(class_weight="balanced", max_iter=1000)
    logreg.fit(X_train_s, y_train)

    tree = DecisionTreeClassifier(max_depth=5, random_state=42)
    tree.fit(X_train_s, y_train)

    lr_scores = score("Logistic Regression (primary model)", y_test, logreg.predict(X_test_s))
    dt_scores = score("Decision Tree, max_depth=5 (baseline)", y_test, tree.predict(X_test_s))

    report = "\n".join([
        "Student at-risk model - training report",
        "",
        f"Data source : {source}",
        f"Rows        : {len(df)} ({int(y.sum())} at-risk, {y.mean():.1%})",
        f"Split       : {len(y_train)} train / {len(y_test)} test, stratified, random_state=42",
        "",
        "Recall on the at-risk class is the number we optimise for: every",
        "at-risk student the model misses is one nobody reaches out to.",
        "",
        format_scores(lr_scores),
        format_scores(dt_scores),
    ])
    (REPORTS / "metrics.txt").write_text(report, encoding="utf-8")
    print(report)

    fig, axes = plt.subplots(1, 2, figsize=(10, 4.2))
    for ax, s in zip(axes, (lr_scores, dt_scores)):
        tn, fp, fn, tp = s["cm"]
        ConfusionMatrixDisplay(np.array([[tn, fp], [fn, tp]]), display_labels=["not at risk", "at risk"]).plot(
            ax=ax, cmap="Blues", colorbar=False
        )
        ax.set_title(s["name"].split(" (")[0])
    fig.tight_layout()
    fig.savefig(REPORTS / "confusion_matrix.png", dpi=130)
    plt.close(fig)

    coefficients = dict(zip(FEATURE_NAMES, (round(float(c), 4) for c in logreg.coef_[0])))
    (REPORTS / "feature_importance.json").write_text(json.dumps(coefficients, indent=2), encoding="utf-8")

    joblib.dump(logreg, MODELS / "model.pkl")
    joblib.dump(scaler, MODELS / "scaler.pkl")
    (MODELS / "feature_names.json").write_text(json.dumps(FEATURE_NAMES, indent=2), encoding="utf-8")

    print("Coefficients (on scaled features, + means more risk):")
    for name, c in sorted(coefficients.items(), key=lambda kv: -abs(kv[1])):
        print(f"  {name:22s} {c:+.4f}")
    print(f"\nSaved model, scaler and feature list to {MODELS.name}/, reports to {REPORTS.name}/")


if __name__ == "__main__":
    main()
