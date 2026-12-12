"""
Leakage-aware Scikit-learn evaluation utility for real consented institutional datasets.
Never trains on fabricated data to report fake real-world accuracy.
"""
from typing import Any
import numpy as np
from sklearn.dummy import DummyClassifier
from sklearn.ensemble import RandomForestClassifier
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import accuracy_score, f1_score, roc_auc_score
from sklearn.model_selection import StratifiedKFold, cross_val_predict


def evaluate_models_on_dataset(features: np.ndarray, labels: np.ndarray) -> dict[str, Any]:
    if len(labels) < 20 or len(np.unique(labels)) < 2:
        raise ValueError("At least 20 labeled samples across >= 2 classes are required for cross-validation.")

    cv = StratifiedKFold(n_splits=min(5, int(np.min(np.bincount(labels)))), shuffle=True, random_state=42)
    models = {
        "majority_baseline": DummyClassifier(strategy="most_frequent"),
        "logistic_regression": LogisticRegression(max_iter=1000, random_state=42),
        "random_forest": RandomForestClassifier(n_estimators=100, max_depth=6, random_state=42),
    }

    report: dict[str, Any] = {}
    for name, clf in models.items():
        preds = cross_val_predict(clf, features, labels, cv=cv)
        probs = cross_val_predict(clf, features, labels, cv=cv, method="predict_proba")[:, 1]
        report[name] = {
            "accuracy": round(float(accuracy_score(labels, preds)), 4),
            "f1": round(float(f1_score(labels, preds, zero_division=0)), 4),
            "roc_auc": round(float(roc_auc_score(labels, probs)), 4),
        }
    return report
