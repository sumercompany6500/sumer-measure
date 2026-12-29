"""End-to-end API, Offline Sync, Approval Workflow, and CAD/BOQ Export Verification Tests."""

from __future__ import annotations

import io
import json
import os
from pathlib import Path

import ezdxf
import openpyxl
import pytest
from fastapi.testclient import TestClient


@pytest.fixture()
def client(tmp_path: Path, monkeypatch: pytest.MonkeyPatch):
    db_file = tmp_path / "test_sumer.db"
    monkeypatch.setenv("SUMER_DB_PATH", str(db_file))
    from sumer_api.main import app

    with TestClient(app) as tc:
        yield tc


def test_health_and_seeded_hierarchy(client: TestClient):
    r = client.get("/api/health")
    assert r.status_code == 200
    assert r.json()["status"] == "ok"

    h = client.get("/api/hierarchy")
    assert h.status_code == 200
    companies = h.json()["companies"]
    assert len(companies) == 1
    assert companies[0]["code"] == "SUMER-ENG"
    sess = companies[0]["projects"][0]["districts"][0]["streets"][0]["sides"][0]["sessions"][0]
    assert sess["id"] == "ses-krd-001"
    assert sess["total_length_m"] == pytest.approx(90.0)
    assert sess["gross_area_m2"] == pytest.approx(159.55)


def test_session_bundle_and_exclusions_approval_workflow(client: TestClient):
    res = client.get("/api/sessions/ses-krd-001")
    assert res.status_code == 200
    data = res.json()
    calc = data["calculation"]
    # Pending AI exclusion (1.60 m²) MUST NOT be deducted until approved
    assert calc["pending_ai_exclusion_area_m2"] == pytest.approx(1.60)
    net_before = calc["net_horizontal_area_m2"]

    # Now engineer explicitly approves AI-suggested exclusion exc-krd-03
    upd = client.patch(
        "/api/sessions/ses-krd-001/exclusions/exc-krd-03/approve",
        json={"engineer_approved": True, "actor_name": "Eng. Ali Malik"},
    )
    assert upd.status_code == 200
    calc_after = upd.json()["calculation"]
    assert calc_after["pending_ai_exclusion_area_m2"] == pytest.approx(0.0)
    assert calc_after["net_horizontal_area_m2"] == pytest.approx(net_before - 1.60, abs=1e-3)


def test_update_stations_and_offline_sync_conflict_detection(client: TestClient):
    sess = client.get("/api/sessions/ses-krd-001").json()["session"]
    cur_ver = sess["server_version"]

    # Push valid offline mutation
    push1 = client.post(
        "/api/sync/push",
        json={
            "device_id": "android-field-01",
            "mutations": [
                {
                    "mutation_id": "mut-001",
                    "entity_type": "SESSION_STATIONS",
                    "entity_id": "ses-krd-001",
                    "base_server_version": cur_ver,
                    "payload": {
                        "author_name": "Field Surveyor",
                        "stations": [
                            {"segment_index": 1, "station_m": 0.0, "width_m": 1.0},
                            {"segment_index": 1, "station_m": 10.0, "width_m": 2.0},
                        ],
                    },
                }
            ],
        },
    )
    assert push1.status_code == 200
    assert push1.json()["results"][0]["status"] == "SYNCED"

    # Re-sending exact same mutation_id is idempotent
    push_dup = client.post(
        "/api/sync/push",
        json={
            "device_id": "android-field-01",
            "mutations": [
                {
                    "mutation_id": "mut-001",
                    "entity_type": "SESSION_STATIONS",
                    "entity_id": "ses-krd-001",
                    "base_server_version": cur_ver,
                    "payload": {"stations": []},
                }
            ],
        },
    )
    assert push_dup.json()["results"][0]["status"] == "ALREADY_SYNCED"

    # Stale base_server_version triggers CONFLICT (never silent overwrite!)
    push_stale = client.post(
        "/api/sync/push",
        json={
            "device_id": "ios-field-02",
            "mutations": [
                {
                    "mutation_id": "mut-002",
                    "entity_type": "SESSION_STATIONS",
                    "entity_id": "ses-krd-001",
                    "base_server_version": cur_ver,
                    "payload": {"stations": [{"segment_index": 1, "station_m": 0.0, "width_m": 3.0}]},
                }
            ],
        },
    )
    assert push_stale.json()["results"][0]["status"] == "CONFLICT"
    assert client.get("/api/sync/conflicts").json()["count"] == 1


def test_boq_catalog_and_approval_immutability(client: TestClient):
    cat = client.get("/api/boq/catalog").json()
    assert cat["count"] == 20

    # Add a BOQ item
    add_boq = client.post(
        "/api/sessions/ses-krd-001/boq",
        json={"work_item_code": "BASE_COURSE", "thickness_m": 0.15, "waste_pct": 4.0, "unit_rate": 20.0},
    )
    assert add_boq.status_code == 201
    assert add_boq.json()["calculated"]["unit"] == "m3"

    # Field engineer cannot finalize APPROVED
    forbid = client.post(
        "/api/sessions/ses-krd-001/approve",
        json={"actor_name": "Junior", "actor_role": "FIELD_ENGINEER", "new_status": "APPROVED"},
    )
    assert forbid.status_code == 403

    # Senior approver finalizes ENGINEER_APPROVED
    ok = client.post(
        "/api/sessions/ses-krd-001/approve",
        json={
            "actor_name": "Dr. Kareem Senior Eng.",
            "actor_role": "SENIOR_APPROVER",
            "new_status": "APPROVED",
            "comments": "Verified against field notebook",
        },
    )
    assert ok.status_code == 200
    assert ok.json()["session"]["accuracy_class"] == "ENGINEER_APPROVED"

    # Direct edits to approved session must return 409 Conflict
    blocked = client.put(
        "/api/sessions/ses-krd-001/stations",
        json={
            "stations": [
                {"segment_index": 1, "station_m": 0.0, "width_m": 1.0},
                {"segment_index": 1, "station_m": 10.0, "width_m": 1.0},
            ]
        },
    )
    assert blocked.status_code == 409


def test_all_six_engineering_exports_parse_cleanly(client: TestClient):
    # 1. Excel (.xlsx) with live formulas
    r_xlsx = client.get("/api/sessions/ses-krd-001/export/xlsx?lang=ar")
    assert r_xlsx.status_code == 200
    wb = openpyxl.load_workbook(io.BytesIO(r_xlsx.content), data_only=False)
    assert len(wb.sheetnames) == 5
    ws_st = wb.worksheets[1]
    assert str(ws_st["G3"].value).startswith("=")  # Live trapezoidal formula!

    # 2. PDF (.pdf)
    r_pdf = client.get("/api/sessions/ses-krd-001/export/pdf?lang=ar")
    assert r_pdf.status_code == 200
    assert r_pdf.content.startswith(b"%PDF-")
    assert len(r_pdf.content) > 2000

    # 3. AutoCAD DXF (.dxf)
    r_dxf = client.get("/api/sessions/ses-krd-001/export/dxf")
    assert r_dxf.status_code == 200
    dxf_doc = ezdxf.read(io.StringIO(r_dxf.content.decode("utf-8")))
    assert "SUMER_BOUNDARY" in dxf_doc.layers
    assert "SUMER_EXCLUSIONS" in dxf_doc.layers
    assert len(list(dxf_doc.modelspace())) > 15

    # 4. GeoJSON (.geojson)
    r_geo = client.get("/api/sessions/ses-krd-001/export/geojson")
    assert r_geo.status_code == 200
    fc = json.loads(r_geo.content.decode("utf-8"))
    assert fc["type"] == "FeatureCollection"
    assert fc["metadata"]["projected_crs_epsg"] == 32638
    assert fc["features"][0]["geometry"]["type"] == "Polygon"

    # 5. CSV (.csv UTF-8 BOM)
    r_csv = client.get("/api/sessions/ses-krd-001/export/csv")
    assert r_csv.status_code == 200
    assert r_csv.content.startswith(b"\xef\xbb\xbf")
    assert "0+000" in r_csv.content.decode("utf-8-sig")

    # 6. SVG 2D Engineering Plan (.svg)
    r_svg = client.get("/api/sessions/ses-krd-001/export/svg")
    assert r_svg.status_code == 200
    svg_txt = r_svg.content.decode("utf-8")
    assert "<svg" in svg_txt and "SUMER MEASURE" in svg_txt and "NET BILLABLE AREA" in svg_txt
