"""
Small Flask wrapper around the trained model.

    GET  /health   -> {"status": "UP", "model_loaded": true}
    POST /predict  -> risk level, probability and top 3 factors per student

The Spring Boot backend sends the whole cohort in one request and handles
this service being down on its own (rule-based fallback), so all this side
needs to do is be correct and fail loudly on bad input.
"""

import json
import logging
import math
import os
from pathlib import Path

import joblib
import numpy as np
from flask import Flask, jsonify, request

HERE = Path(__file__).resolve().parent
log = logging.getLogger("ml-service")
logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")

app = Flask(__name__)

# Loaded once at startup. If anything is missing we still start, so /health
# can report model_loaded=false instead of the process just dying.
model = scaler = feature_names = None
try:
    model = joblib.load(HERE / "models" / "model.pkl")
    scaler = joblib.load(HERE / "models" / "scaler.pkl")
    feature_names = json.loads((HERE / "models" / "feature_names.json").read_text(encoding="utf-8"))
    if len(feature_names) != model.coef_.shape[1]:
        raise ValueError(f"feature_names.json has {len(feature_names)} entries, model expects {model.coef_.shape[1]}")
    log.info("Model loaded with features: %s", ", ".join(feature_names))
except Exception as e:  # noqa: BLE001 - we really do want to catch anything here
    model = None
    log.error("Could not load model artifacts (%s). Run train_model.py first.", e)


def risk_level(p):
    if p >= 0.65:
        return "HIGH"
    if p >= 0.35:
        return "MEDIUM"
    return "LOW"


def top_factors(scaled_row, k=3):
    # For logistic regression the log-odds are intercept + sum(coef * x), so
    # coef * x is exactly how much each feature pushed this student's score
    # up (towards risk) or down. A raw coefficient alone would say nothing
    # about this particular student.
    contributions = model.coef_[0] * scaled_row
    biggest = np.argsort(-np.abs(contributions))[:k]
    return [{"feature": feature_names[i], "contribution": round(float(contributions[i]), 4)} for i in biggest]


def bad_request(message):
    return jsonify({"error": message}), 400


@app.get("/health")
def health():
    return jsonify({"status": "UP", "model_loaded": model is not None})


@app.post("/predict")
def predict():
    if model is None:
        return jsonify({"error": "Model is not loaded"}), 503

    body = request.get_json(silent=True)
    if not isinstance(body, dict) or not isinstance(body.get("students"), list):
        return bad_request("Expected a JSON body like {\"students\": [{\"student_id\": 1, \"features\": [...]}]}")
    if not body["students"]:
        return bad_request("'students' is empty")

    expected = len(feature_names)
    ids, rows = [], []
    for i, entry in enumerate(body["students"]):
        if not isinstance(entry, dict) or "student_id" not in entry:
            return bad_request(f"students[{i}] has no student_id")
        sid = entry["student_id"]
        feats = entry.get("features")
        if not isinstance(feats, list) or len(feats) != expected:
            got = len(feats) if isinstance(feats, list) else "none"
            return bad_request(f"student_id {sid}: expected {expected} features, got {got}")
        # bool is a subclass of int in Python, so rule it out explicitly.
        if not all(isinstance(v, (int, float)) and not isinstance(v, bool) and math.isfinite(v) for v in feats):
            return bad_request(f"student_id {sid}: every feature must be a finite number")
        ids.append(sid)
        rows.append(feats)

    X = scaler.transform(np.array(rows, dtype=float))
    probs = model.predict_proba(X)[:, 1]

    return jsonify({
        "predictions": [
            {
                "student_id": sid,
                "probability": round(float(p), 4),
                "risk_level": risk_level(p),
                "top_factors": top_factors(row),
            }
            for sid, p, row in zip(ids, probs, X)
        ]
    })


if __name__ == "__main__":
    app.run(host="0.0.0.0", port=int(os.environ.get("ML_PORT", 5000)))
