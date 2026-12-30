"""Integration tests for OpenCV edge/corner/object detection and spatial/instrument APIs."""

from __future__ import annotations

import base64
from pathlib import Path

import cv2
import numpy as np
import pytest
from fastapi.testclient import TestClient


@pytest.fixture()
def client(tmp_path: Path, monkeypatch: pytest.MonkeyPatch):
    monkeypatch.setenv("SUMER_DB_PATH", str(tmp_path / "vision_test.db"))
    from sumer_api.main import app

    with TestClient(app) as tc:
        yield tc


def test_opencv_detects_brick_dimensions_with_calibrated_scale(client: TestClient):
    """Render a crisp 240px x 115px brick on neutral concrete at 1000 px/m (0.24m x 0.115m) and verify OpenCV recovery."""
    canvas = np.full((480, 640, 3), 210, dtype=np.uint8)
    # Brick rectangle: 240 x 115 px -> at 1000 px/m equals exact 0.240m x 0.115m
    cv2.rectangle(canvas, (200, 180), (440, 295), (65, 85, 165), thickness=-1)
    cv2.rectangle(canvas, (200, 180), (440, 295), (30, 40, 90), thickness=2)
    ok, png_buf = cv2.imencode(".png", canvas)
    assert ok
    b64 = base64.b64encode(png_buf.tobytes()).decode("ascii")

    # 1. Without scale -> MUST NOT fabricate metric dimensions
    r_uncal = client.post("/api/vision/analyze", json={"image_base64": b64})
    assert r_uncal.status_code == 200
    d_uncal = r_uncal.json()
    assert d_uncal["objects_detected"] >= 1
    assert d_uncal["objects"][0]["metric_estimate"] is None
    assert d_uncal["objects"][0]["engineer_approved"] is False

    # 2. With calibrated 1000 px/m scale + 0.075 m height
    r_cal = client.post(
        "/api/vision/analyze",
        json={"image_base64": b64, "pixels_per_meter": 1000.0, "assumed_height_m": 0.075},
    )
    assert r_cal.status_code == 200
    obj = r_cal.json()["objects"][0]
    est = obj["metric_estimate"]
    assert est["length_m"] == pytest.approx(0.24, abs=0.015)
    assert est["width_m"] == pytest.approx(0.115, abs=0.015)
    assert obj["provenance"] == "ESTIMATED_GEOMETRY"


def test_loop_closure_and_nmea_endpoints(client: TestClient):
    r_loop = client.post(
        "/api/calc/loop-closure",
        json={
            "points": [
                {"x": 0, "y": 0},
                {"x": 10, "y": 0},
                {"x": 10, "y": 10},
                {"x": 0, "y": 10},
                {"x": 0.1, "y": 0},
            ],
            "max_misclosure_pct": 1.0,
        },
    )
    assert r_loop.status_code == 200
    assert r_loop.json()["within_tolerance"] is True

    body = "GNGGA,081520.00,3317.8105,N,04425.2663,E,4,18,0.6,34.250,M,-12.4,M,1.0,0000"
    cs = 0
    for ch in body:
        cs ^= ord(ch)
    r_nmea = client.post("/api/calc/nmea-parse", json={"gga_sentence": f"${body}*{cs:02X}"})
    assert r_nmea.status_code == 200
    assert r_nmea.json()["gga"]["fix_quality"] == "FIX"
