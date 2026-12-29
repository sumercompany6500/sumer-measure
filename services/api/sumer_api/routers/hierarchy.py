"""Hierarchy router: Company -> Project -> District -> Street -> Side -> Sessions."""

from __future__ import annotations

from fastapi import APIRouter, HTTPException

from ..db import db_connection
from ..schemas import (
    CompanyCreate,
    DistrictCreate,
    ProjectCreate,
    SessionCreate,
    StreetCreate,
    StreetSideCreate,
)
from ..service import new_id, rows_to_dicts, utc_now_iso

router = APIRouter(prefix="/api", tags=["hierarchy"])


@router.get("/hierarchy")
def get_full_hierarchy() -> dict:
    """Return full nested engineering hierarchy tree."""
    with db_connection() as conn:
        companies = rows_to_dicts(conn.execute("SELECT * FROM companies ORDER BY created_at ASC").fetchall())
        projects = rows_to_dicts(conn.execute("SELECT * FROM projects ORDER BY created_at ASC").fetchall())
        districts = rows_to_dicts(conn.execute("SELECT * FROM districts ORDER BY created_at ASC").fetchall())
        streets = rows_to_dicts(conn.execute("SELECT * FROM streets ORDER BY created_at ASC").fetchall())
        sides = rows_to_dicts(conn.execute("SELECT * FROM street_sides ORDER BY created_at ASC").fetchall())
        sessions = rows_to_dicts(
            conn.execute(
                """
                SELECT id, street_side_id, session_code, title_ar, title_en, engineer_name,
                       primary_method, calculation_basis, accuracy_class, approval_status,
                       total_length_m, gross_area_m2, exclusion_area_m2, net_area_m2,
                       revision_number, server_version, measured_at
                FROM measurement_sessions
                ORDER BY created_at DESC
                """
            ).fetchall()
        )
        control_points = rows_to_dicts(
            conn.execute("SELECT * FROM survey_control_points ORDER BY created_at ASC").fetchall()
        )

    sessions_by_side: dict[str, list[dict]] = {}
    for s in sessions:
        sessions_by_side.setdefault(s["street_side_id"], []).append(s)

    sides_by_street: dict[str, list[dict]] = {}
    for sd in sides:
        sd["sessions"] = sessions_by_side.get(sd["id"], [])
        sides_by_street.setdefault(sd["street_id"], []).append(sd)

    streets_by_district: dict[str, list[dict]] = {}
    for st in streets:
        st["sides"] = sides_by_street.get(st["id"], [])
        streets_by_district.setdefault(st["district_id"], []).append(st)

    districts_by_project: dict[str, list[dict]] = {}
    for d in districts:
        d["streets"] = streets_by_district.get(d["id"], [])
        districts_by_project.setdefault(d["project_id"], []).append(d)

    cps_by_project: dict[str, list[dict]] = {}
    for cp in control_points:
        cps_by_project.setdefault(cp["project_id"], []).append(cp)

    projects_by_company: dict[str, list[dict]] = {}
    for p in projects:
        p["districts"] = districts_by_project.get(p["id"], [])
        p["control_points"] = cps_by_project.get(p["id"], [])
        projects_by_company.setdefault(p["company_id"], []).append(p)

    for c in companies:
        c["projects"] = projects_by_company.get(c["id"], [])

    return {"companies": companies}


@router.post("/companies", status_code=201)
def create_company(payload: CompanyCreate) -> dict:
    cid = new_id("cmp-")
    now = utc_now_iso()
    with db_connection() as conn:
        conn.execute(
            """
            INSERT INTO companies (id, code, name_ar, name_en, default_lang, default_crs_epsg, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (cid, payload.code, payload.name_ar, payload.name_en, payload.default_lang, payload.default_crs_epsg, now, now),
        )
    return {"id": cid, **payload.model_dump()}


@router.post("/projects", status_code=201)
def create_project(payload: ProjectCreate) -> dict:
    pid = new_id("prj-")
    now = utc_now_iso()
    with db_connection() as conn:
        if not conn.execute("SELECT 1 FROM companies WHERE id = ?", (payload.company_id,)).fetchone():
            raise HTTPException(status_code=404, detail="Company not found")
        conn.execute(
            """
            INSERT INTO projects (
                id, company_id, code, name_ar, name_en, client_name, location_text,
                crs_epsg, tolerance_linear_pct, tolerance_area_pct, tolerance_max_drift_m,
                created_at, updated_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                pid,
                payload.company_id,
                payload.code,
                payload.name_ar,
                payload.name_en,
                payload.client_name,
                payload.location_text,
                payload.crs_epsg,
                payload.tolerance_linear_pct,
                payload.tolerance_area_pct,
                payload.tolerance_max_drift_m,
                now,
                now,
            ),
        )
    return {"id": pid, **payload.model_dump()}


@router.post("/districts", status_code=201)
def create_district(payload: DistrictCreate) -> dict:
    did = new_id("dst-")
    with db_connection() as conn:
        if not conn.execute("SELECT 1 FROM projects WHERE id = ?", (payload.project_id,)).fetchone():
            raise HTTPException(status_code=404, detail="Project not found")
        conn.execute(
            "INSERT INTO districts (id, project_id, code, name_ar, name_en, created_at) VALUES (?, ?, ?, ?, ?, ?)",
            (did, payload.project_id, payload.code, payload.name_ar, payload.name_en, utc_now_iso()),
        )
    return {"id": did, **payload.model_dump()}


@router.post("/streets", status_code=201)
def create_street(payload: StreetCreate) -> dict:
    sid = new_id("str-")
    with db_connection() as conn:
        if not conn.execute("SELECT 1 FROM districts WHERE id = ?", (payload.district_id,)).fetchone():
            raise HTTPException(status_code=404, detail="District not found")
        conn.execute(
            "INSERT INTO streets (id, district_id, code, name_ar, name_en, design_length_m, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
            (sid, payload.district_id, payload.code, payload.name_ar, payload.name_en, payload.design_length_m, utc_now_iso()),
        )
    return {"id": sid, **payload.model_dump()}


@router.post("/sides", status_code=201)
def create_street_side(payload: StreetSideCreate) -> dict:
    side_id = new_id("sid-")
    with db_connection() as conn:
        if not conn.execute("SELECT 1 FROM streets WHERE id = ?", (payload.street_id,)).fetchone():
            raise HTTPException(status_code=404, detail="Street not found")
        conn.execute(
            "INSERT INTO street_sides (id, street_id, side_type, label_ar, label_en, created_at) VALUES (?, ?, ?, ?, ?, ?)",
            (side_id, payload.street_id, payload.side_type, payload.label_ar, payload.label_en, utc_now_iso()),
        )
    return {"id": side_id, **payload.model_dump()}


@router.post("/sessions", status_code=201)
def create_session(payload: SessionCreate) -> dict:
    now = utc_now_iso()
    with db_connection() as conn:
        if payload.client_mutation_id:
            existing = conn.execute(
                "SELECT id FROM measurement_sessions WHERE client_mutation_id = ?",
                (payload.client_mutation_id,),
            ).fetchone()
            if existing:
                return {"id": existing["id"], "deduplicated": True}

        if not conn.execute("SELECT 1 FROM street_sides WHERE id = ?", (payload.street_side_id,)).fetchone():
            raise HTTPException(status_code=404, detail="Street side not found")

        sess_id = new_id("ses-")
        conn.execute(
            """
            INSERT INTO measurement_sessions (
                id, street_side_id, engineer_name, session_code, title_ar, title_en,
                session_type, primary_method, crs_epsg, start_point_label, start_lat, start_lon,
                device_model, notes, client_mutation_id, measured_at, created_at, updated_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                sess_id,
                payload.street_side_id,
                payload.engineer_name,
                payload.session_code,
                payload.title_ar,
                payload.title_en,
                payload.session_type,
                payload.primary_method.value,
                payload.crs_epsg,
                payload.start_point_label,
                payload.start_lat,
                payload.start_lon,
                payload.device_model,
                payload.notes,
                payload.client_mutation_id,
                now,
                now,
                now,
            ),
        )
    return {"id": sess_id, "deduplicated": False, **payload.model_dump()}
