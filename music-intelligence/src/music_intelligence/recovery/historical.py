"""Historical Untitled0.ipynb numbers. Reference only, not ground truth."""

from __future__ import annotations

HISTORICAL_LAYER_SEPARATION = (
    {"layer": "H0", "within": 0.9149, "between": 0.8226, "gap": 0.0922},
    {"layer": "H1", "within": 0.8754, "between": 0.7375, "gap": 0.1379},
    {"layer": "H2", "within": 0.8698, "between": 0.7203, "gap": 0.1495},
    {"layer": "H3", "within": 0.8690, "between": 0.7310, "gap": 0.1380},
    {"layer": "H4", "within": 0.8710, "between": 0.7370, "gap": 0.1340},
    {"layer": "H5", "within": 0.8701, "between": 0.7411, "gap": 0.1290},
    {"layer": "H6", "within": 0.8815, "between": 0.7544, "gap": 0.1271},
    {"layer": "H7", "within": 0.8890, "between": 0.7646, "gap": 0.1243},
    {"layer": "H8", "within": 0.9026, "between": 0.7958, "gap": 0.1068},
    {"layer": "H9", "within": 0.9045, "between": 0.8021, "gap": 0.1024},
    {"layer": "H10", "within": 0.9013, "between": 0.8089, "gap": 0.0924},
    {"layer": "H11", "within": 0.8640, "between": 0.7514, "gap": 0.1126},
    {"layer": "H12", "within": 0.8928, "between": 0.8153, "gap": 0.0775},
)

HISTORICAL_RETRIEVAL = (
    {"layer": "H2", "precision_at_4": 0.87, "recall_at_4": 0.87, "mrr": 1.00},
    {"layer": "H9", "precision_at_4": 0.85, "recall_at_4": 0.85, "mrr": 1.00},
    {"layer": "H12", "precision_at_4": 0.78, "recall_at_4": 0.78, "mrr": 1.00},
)

HISTORICAL_PER_TRACK_P4 = {
    "acdc": {"H2": 0.70, "H9": 0.70, "H12": 0.65},
    "john_denver": {"H2": 1.00, "H9": 1.00, "H12": 1.00},
    "einaudi": {"H2": 0.95, "H9": 0.90, "H12": 0.80},
    "skrillex": {"H2": 0.70, "H9": 0.75, "H12": 0.60},
    "tame_impala": {"H2": 1.00, "H9": 0.90, "H12": 0.85},
}

HISTORICAL_NOTEBOOK = {
    "path": r"C:\Users\gabri\Downloads\Untitled0.ipynb",
    "pytorch": "2.14.1+cu130",
    "transformers": "5.24.1",
    "librosa": "0.11.0",
    "device": "Tesla T4",
    "model_id": "m-a-p/MERT-v1-95M",
    "revision": None,
}
