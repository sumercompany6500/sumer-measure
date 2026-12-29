"""Session recalculation and database helper service."""

from __future__ import annotations

import json
import sqlite3
import uuid
from datetime import datetime, timezone
from typing import Any

from sumer_calc import (
    AccuracyClass,
    ExclusionZone,
    GnssFixQuality,
    MeasurementMethod,
    Point2D,
    Point3D,
    ProjectToleranceConfig,
    SidewalkCalculationResult,
    SidewalkStation,
    TrackingState,
    calculate_sidewalk,
    determine_accuracy_class,
)


def utc_now_iso() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def new_id(prefix: str = "") -> str:
    uid = str(uuid.uuid4())
    return f"{prefix}{uid}" if prefix else uid


def row_to_dict(row: sqlite3.Row | None) -> dict[str, Any] | None:
    if row is None:
        return None
    return dict(row)


def rows_to_dicts(rows: list[sqlite3.Row]) -> list[dict[str, Any]]:
    return [dict(r) for r in rows]


def get_project_tolerances_for_session(conn: sqlite3.Connection, session_id: str) -> ProjectToleranceConfig:
    row = conn.execute(
        """
        SELECT p.tolerance_linear_pct, p.tolerance_area_pct, p.require_control_check
        FROM measurement_sessions ms
        JOIN street_sides ss ON ms.street_side_id = ss.id
        JOIN streets st ON ss.street_id = st.id
        JOIN districts d ON st.district_id = d.id
        JOIN projects p ON d.project_id = p.id
        WHERE ms.id = ?
        """,
        (session_id,),
    ).fetchone()
    if not row:
        return ProjectToleranceConfig()
    return ProjectToleranceConfig(
        tolerance_linear_pct=float(row["tolerance_linear_pct"]),
        tolerance_area_pct=float(row["tolerance_area_pct"]),
        require_control_check_for_verified=bool(row["require_control_check"]),
    )


def load_calc_models_for_session(
    conn: sqlite3.Connection, session_id: str
) -> tuple[list[SidewalkStation], list[ExclusionZone]]:
    st_rows = conn.execute(
        """
        SELECT * FROM sidewalk_stations
        WHERE session_id = ?
        ORDER BY segment_index ASC, sequence_order ASC, station_m ASC
        """,
        (session_id,),
    ).fetchall()

    stations: list[SidewalkStation] = []
    for r in st_rows:
        p1 = (
            Point3D(x=r["p1_x"], y=r["p1_y"], z=r["p1_z"] or 0.0)
            if r["p1_x"] is not None and r["p1_y"] is not None
            else None
        )
        p2 = (
            Point3D(x=r["p2_x"], y=r["p2_y"], z=r["p2_z"] or 0.0)
            if r["p2_x"] is not None and r["p2_y"] is not None
            else None
        )
        stations.append(
            SidewalkStation(
                station_m=float(r["station_m"]),
                width_m=float(r["width_m"]),
                segment_index=int(r["segment_index"]),
                elevation_m=float(r["elevation_m"] or 0.0),
                cross_slope_pct=float(r["cross_slope_pct"] or 0.0),
                curve_radius_m=float(r["curve_radius_m"]) if r["curve_radius_m"] is not None else None,
                boundary_change_reason=r["boundary_change_reason"],
                method=MeasurementMethod(r["method"]),
                is_manual_override=bool(r["is_manual_override"]),
                raw_width_m=float(r["raw_width_m"]) if r["raw_width_m"] is not None else None,
                p1=p1,
                p2=p2,
                uncertainty_m=float(r["uncertainty_m"]) if r["uncertainty_m"] is not None else None,
                tracking_state=TrackingState(r["tracking_state"] or "N/A"),
                gnss_fix_quality=GnssFixQuality(r["gnss_fix_quality"]) if r["gnss_fix_quality"] else None,
                notes=r["notes"],
            )
        )

    ex_rows = conn.execute(
        "SELECT * FROM exclusion_zones WHERE session_id = ? ORDER BY created_at ASC",
        (session_id,),
    ).fetchall()

    exclusions: list[ExclusionZone] = []
    for r in ex_rows:
        poly_pts = None
        if r["polygon_json"]:
            raw_poly = json.loads(r["polygon_json"])
            poly_pts = [Point2D(x=pt["x"], y=pt["y"]) for pt in raw_poly]
        exclusions.append(
            ExclusionZone(
                label=r["label_en"],
                category=r["category"],
                shape_type=r["shape_type"],
                length_m=float(r["length_m"]) if r["length_m"] is not None else None,
                width_m=float(r["width_m"]) if r["width_m"] is not None else None,
                radius_m=float(r["radius_m"]) if r["radius_m"] is not None else None,
                polygon=poly_pts,
                direct_area_m2=float(r["computed_area_m2"]) if r["shape_type"] == "DIRECT_AREA" else None,
                is_ai_suggested=bool(r["is_ai_suggested"]),
                engineer_approved=bool(r["engineer_approved"]),
            )
        )

    return stations, exclusions


def recalculate_and_persist_session(
    conn: sqlite3.Connection,
    session_id: str,
    *,
    bump_version: bool = True,
) -> SidewalkCalculationResult | None:
    """Recompute deterministic metrics via sumer_calc and persist summary fields."""
    sess = conn.execute("SELECT * FROM measurement_sessions WHERE id = ?", (session_id,)).fetchone()
    if not sess:
        return None

    stations, exclusions = load_calc_models_for_session(conn, session_id)
    if len(stations) < 2:
        conn.execute(
            """
            UPDATE measurement_sessions
            SET total_length_m = 0, gross_area_m2 = 0, exclusion_area_m2 = 0, net_area_m2 = 0,
                updated_at = ?
            WHERE id = ?
            """,
            (utc_now_iso(), session_id),
        )
        return None

    calc = calculate_sidewalk(stations, exclusions)

    # Re-evaluate non-approved accuracy class honestly from method & calibration state
    current_acc = AccuracyClass(sess["accuracy_class"])
    if current_acc != AccuracyClass.ENGINEER_APPROVED:
        tolerances = get_project_tolerances_for_session(conn, session_id)
        computed_acc = determine_accuracy_class(
            method=MeasurementMethod(sess["primary_method"]),
            calibration_passed=bool(sess["calibration_passed"]),
            tracking_loss_count=int(sess["tracking_loss_count"] or 0),
            drift_warning=bool(sess["drift_warning_flag"]),
            tolerances=tolerances,
        )
        acc_to_save = computed_acc.value
    else:
        acc_to_save = current_acc.value

    new_server_ver = int(sess["server_version"]) + (1 if bump_version else 0)
    conn.execute(
        """
        UPDATE measurement_sessions
        SET calculation_basis = ?,
            accuracy_class = ?,
            total_length_m = ?,
            gross_area_m2 = ?,
            exclusion_area_m2 = ?,
            net_area_m2 = ?,
            estimated_uncertainty_m2 = ?,
            uncertainty_pct = ?,
            server_version = ?,
            updated_at = ?
        WHERE id = ?
        """,
        (
            calc.calculation_basis,
            acc_to_save,
            calc.total_horizontal_length_m,
            calc.gross_horizontal_area_m2,
            calc.approved_exclusion_area_m2,
            calc.net_horizontal_area_m2,
            calc.estimated_uncertainty_m2,
            calc.uncertainty_pct,
            new_server_ver,
            utc_now_iso(),
            session_id,
        ),
    )
    return calc


def create_revision_snapshot(
    conn: sqlite3.Connection,
    session_id: str,
    author_name: str,
    change_summary: str,
) -> int:
    """Persist an immutable JSON snapshot of the session into session_revisions."""
    sess = row_to_dict(conn.execute("SELECT * FROM measurement_sessions WHERE id = ?", (session_id,)).fetchone())
    if not sess:
        raise ValueError(f"Session {session_id} not found.")

    stations = rows_to_dicts(
        conn.execute(
            "SELECT * FROM sidewalk_stations WHERE session_id = ? ORDER BY segment_index, sequence_order",
            (session_id,),
        ).fetchall()
    )
    exclusions = rows_to_dicts(
        conn.execute("SELECT * FROM exclusion_zones WHERE session_id = ?", (session_id,)).fetchall()
    )
    boq = rows_to_dicts(
        conn.execute("SELECT * FROM quantity_items WHERE session_id = ?", (session_id,)).fetchall()
    )

    max_rev_row = conn.execute(
        "SELECT COALESCE(MAX(revision_number), 0) AS max_rev FROM session_revisions WHERE session_id = ?",
        (session_id,),
    ).fetchone()
    next_rev = int(max_rev_row["max_rev"]) + 1

    snapshot = {
        "session": sess,
        "stations": stations,
        "exclusions": exclusions,
        "quantity_items": boq,
    }
    conn.execute(
        """
        INSERT INTO session_revisions (id, session_id, revision_number, author_name, change_summary, snapshot_json, created_at)
        VALUES (?, ?, ?, ?, ?, ?, ?)
        """,
        (
            new_id("rev-"),
            session_id,
            next_rev,
            author_name,
            change_summary,
            json.dumps(snapshot, ensure_ascii=False),
            utc_now_iso(),
        ),
    )
    conn.execute(
        "UPDATE measurement_sessions SET revision_number = ? WHERE id = ?",
        (next_rev, session_id),
    )
    return next_rev


def fetch_full_session_bundle(conn: sqlite3.Connection, session_id: str) -> dict[str, Any] | None:
    """Return complete engineering session bundle including hierarchy context and live sumer_calc output."""
    row = conn.execute(
        """
        SELECT
            ms.*,
            ss.side_type, ss.label_ar AS side_label_ar, ss.label_en AS side_label_en,
            st.id AS street_id, st.code AS street_code, st.name_ar AS street_name_ar, st.name_en AS street_name_en,
            d.id AS district_id, d.code AS district_code, d.name_ar AS district_name_ar, d.name_en AS district_name_en,
            p.id AS project_id, p.code AS project_code, p.name_ar AS project_name_ar, p.name_en AS project_name_en,
            p.client_name, p.location_text, p.tolerance_linear_pct, p.tolerance_area_pct,
            c.id AS company_id, c.code AS company_code, c.name_ar AS company_name_ar, c.name_en AS company_name_en
        FROM measurement_sessions ms
        JOIN street_sides ss ON ms.street_side_id = ss.id
        JOIN streets st ON ss.street_id = st.id
        JOIN districts d ON st.district_id = d.id
        JOIN projects p ON d.project_id = p.id
        JOIN companies c ON p.company_id = c.id
        WHERE ms.id = ?
        """,
        (session_id,),
    ).fetchone()
    if not row:
        return None

    session_dict = dict(row)
    stations_rows = rows_to_dicts(
        conn.execute(
            """
            SELECT * FROM sidewalk_stations
            WHERE session_id = ?
            ORDER BY segment_index ASC, sequence_order ASC, station_m ASC
            """,
            (session_id,),
        ).fetchall()
    )
    exclusions_rows = rows_to_dicts(
        conn.execute("SELECT * FROM exclusion_zones WHERE session_id = ? ORDER BY created_at ASC", (session_id,)).fetchall()
    )
    boq_rows = rows_to_dicts(
        conn.execute("SELECT * FROM quantity_items WHERE session_id = ? ORDER BY created_at ASC", (session_id,)).fetchall()
    )
    calibrations = rows_to_dicts(
        conn.execute(
            "SELECT * FROM calibration_records WHERE session_id = ? ORDER BY performed_at DESC", (session_id,)
        ).fetchall()
    )
    approvals = rows_to_dicts(
        conn.execute(
            "SELECT * FROM approval_history WHERE session_id = ? ORDER BY created_at DESC", (session_id,)
        ).fetchall()
    )
    revisions = rows_to_dicts(
        conn.execute(
            """
            SELECT id, session_id, revision_number, author_name, change_summary, created_at
            FROM session_revisions WHERE session_id = ? ORDER BY revision_number DESC
            """,
            (session_id,),
        ).fetchall()
    )

    stations_calc, exclusions_calc = load_calc_models_for_session(conn, session_id)
    calculation = calculate_sidewalk(stations_calc, exclusions_calc).model_dump() if len(stations_calc) >= 2 else None

    return {
        "session": session_dict,
        "stations": stations_rows,
        "exclusions": exclusions_rows,
        "quantity_items": boq_rows,
        "calibrations": calibrations,
        "approvals": approvals,
        "revisions": revisions,
        "calculation": calculation,
    }
