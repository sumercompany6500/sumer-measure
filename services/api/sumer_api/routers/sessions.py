"""Measurement sessions, sidewalk stations, exclusions, calibrations, and approval workflow router."""

from __future__ import annotations

import json

from fastapi import APIRouter, HTTPException

from sumer_calc import (
    AccuracyClass,
    CalibrationCheckInput,
    ExclusionZone,
    MeasurementMethod,
    SumerCalcError,
    ToleranceViolationError,
    compute_exclusion_area,
    determine_accuracy_class,
    evaluate_calibration_check,
)

from ..db import db_connection
from ..schemas import (
    ApprovalTransitionRequest,
    CalibrationCreate,
    ExclusionApprovalUpdate,
    ExclusionCreate,
    QuantityItemCreate,
    StationsBulkUpdate,
)
from ..service import (
    create_revision_snapshot,
    fetch_full_session_bundle,
    get_project_tolerances_for_session,
    new_id,
    recalculate_and_persist_session,
    utc_now_iso,
)
from sumer_calc import calculate_work_item_quantity

router = APIRouter(prefix="/api/sessions", tags=["sessions"])


@router.get("/{session_id}")
def get_session(session_id: str) -> dict:
    with db_connection() as conn:
        bundle = fetch_full_session_bundle(conn, session_id)
    if not bundle:
        raise HTTPException(status_code=404, detail="Measurement session not found")
    return bundle


@router.put("/{session_id}/stations")
def replace_session_stations(session_id: str, payload: StationsBulkUpdate) -> dict:
    """Replace variable-spacing sidewalk stations, recalculate deterministically, and record revision."""
    with db_connection() as conn:
        sess = conn.execute("SELECT * FROM measurement_sessions WHERE id = ?", (session_id,)).fetchone()
        if not sess:
            raise HTTPException(status_code=404, detail="Measurement session not found")

        if sess["approval_status"] == "APPROVED":
            raise HTTPException(
                status_code=409,
                detail="Approved sessions are immutable. Reopen or request revision before editing stations.",
            )

        if (
            payload.expected_server_version is not None
            and int(sess["server_version"]) != payload.expected_server_version
        ):
            raise HTTPException(
                status_code=409,
                detail=f"Version conflict: client base {payload.expected_server_version} != server {sess['server_version']}.",
            )

        conn.execute("DELETE FROM sidewalk_stations WHERE session_id = ?", (session_id,))
        now = utc_now_iso()
        for seq_idx, st in enumerate(payload.stations, start=1):
            conn.execute(
                """
                INSERT INTO sidewalk_stations (
                    id, session_id, segment_index, sequence_order, station_m, width_m, raw_width_m,
                    elevation_m, cross_slope_pct, curve_radius_m, boundary_change_reason,
                    method, is_manual_override, p1_x, p1_y, p1_z, p2_x, p2_y, p2_z,
                    latitude, longitude, gnss_fix_quality, uncertainty_m, tracking_state, notes, captured_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (
                    new_id("stn-"),
                    session_id,
                    st.segment_index,
                    seq_idx,
                    st.station_m,
                    st.width_m,
                    st.raw_width_m if st.raw_width_m is not None else st.width_m,
                    st.elevation_m,
                    st.cross_slope_pct,
                    st.curve_radius_m,
                    st.boundary_change_reason,
                    st.method.value,
                    1 if st.is_manual_override else 0,
                    st.p1_x,
                    st.p1_y,
                    st.p1_z,
                    st.p2_x,
                    st.p2_y,
                    st.p2_z,
                    st.latitude,
                    st.longitude,
                    st.gnss_fix_quality.value if st.gnss_fix_quality else None,
                    st.uncertainty_m,
                    st.tracking_state.value,
                    st.notes,
                    now,
                ),
            )

        try:
            recalculate_and_persist_session(conn, session_id, bump_version=True)
        except SumerCalcError as exc:
            raise HTTPException(status_code=422, detail=str(exc)) from exc

        create_revision_snapshot(conn, session_id, payload.author_name, payload.change_summary)
        bundle = fetch_full_session_bundle(conn, session_id)
    assert bundle is not None
    return bundle


@router.post("/{session_id}/exclusions", status_code=201)
def add_exclusion(session_id: str, payload: ExclusionCreate) -> dict:
    try:
        ex_model = ExclusionZone(
            label=payload.label_en,
            category=payload.category,
            shape_type=payload.shape_type,
            length_m=payload.length_m,
            width_m=payload.width_m,
            radius_m=payload.radius_m,
            polygon=payload.polygon,
            direct_area_m2=payload.direct_area_m2,
            is_ai_suggested=payload.is_ai_suggested,
            engineer_approved=payload.engineer_approved if not payload.is_ai_suggested else False,
        )
        computed_area = compute_exclusion_area(ex_model)
    except SumerCalcError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc

    ex_id = new_id("exc-")
    with db_connection() as conn:
        if not conn.execute("SELECT 1 FROM measurement_sessions WHERE id = ?", (session_id,)).fetchone():
            raise HTTPException(status_code=404, detail="Measurement session not found")
        conn.execute(
            """
            INSERT INTO exclusion_zones (
                id, session_id, label_ar, label_en, category, shape_type,
                station_from_m, station_to_m, length_m, width_m, radius_m, polygon_json,
                computed_area_m2, is_ai_suggested, engineer_approved, notes, created_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                ex_id,
                session_id,
                payload.label_ar,
                payload.label_en,
                payload.category,
                payload.shape_type,
                payload.station_from_m,
                payload.station_to_m,
                payload.length_m,
                payload.width_m,
                payload.radius_m,
                json.dumps([p.model_dump() for p in payload.polygon]) if payload.polygon else None,
                round(computed_area, 4),
                1 if payload.is_ai_suggested else 0,
                1 if ex_model.engineer_approved else 0,
                payload.notes,
                utc_now_iso(),
            ),
        )
        recalculate_and_persist_session(conn, session_id, bump_version=True)
        bundle = fetch_full_session_bundle(conn, session_id)
    assert bundle is not None
    return {"created_exclusion_id": ex_id, "bundle": bundle}


@router.patch("/{session_id}/exclusions/{exclusion_id}/approve")
def set_exclusion_approval(session_id: str, exclusion_id: str, payload: ExclusionApprovalUpdate) -> dict:
    """Explicit engineer approval/rejection of AI-suggested or field exclusion zones."""
    with db_connection() as conn:
        row = conn.execute(
            "SELECT * FROM exclusion_zones WHERE id = ? AND session_id = ?",
            (exclusion_id, session_id),
        ).fetchone()
        if not row:
            raise HTTPException(status_code=404, detail="Exclusion zone not found")
        conn.execute(
            "UPDATE exclusion_zones SET engineer_approved = ? WHERE id = ?",
            (1 if payload.engineer_approved else 0, exclusion_id),
        )
        recalculate_and_persist_session(conn, session_id, bump_version=True)
        create_revision_snapshot(
            conn,
            session_id,
            payload.actor_name,
            f"{'Approved' if payload.engineer_approved else 'Unapproved'} exclusion '{row['label_en']}'",
        )
        bundle = fetch_full_session_bundle(conn, session_id)
    assert bundle is not None
    return bundle


@router.delete("/{session_id}/exclusions/{exclusion_id}")
def delete_exclusion(session_id: str, exclusion_id: str) -> dict:
    with db_connection() as conn:
        cur = conn.execute(
            "DELETE FROM exclusion_zones WHERE id = ? AND session_id = ?",
            (exclusion_id, session_id),
        )
        if cur.rowcount == 0:
            raise HTTPException(status_code=404, detail="Exclusion zone not found")
        recalculate_and_persist_session(conn, session_id, bump_version=True)
        bundle = fetch_full_session_bundle(conn, session_id)
    assert bundle is not None
    return bundle


@router.post("/{session_id}/boq", status_code=201)
def add_quantity_item(session_id: str, payload: QuantityItemCreate) -> dict:
    with db_connection() as conn:
        sess = conn.execute("SELECT * FROM measurement_sessions WHERE id = ?", (session_id,)).fetchone()
        if not sess:
            raise HTTPException(status_code=404, detail="Measurement session not found")

        gross_area = (
            payload.gross_area_m2
            if payload.gross_area_m2 is not None
            else (float(sess["gross_area_m2"]) if payload.use_session_net_area else 0.0)
        )
        deduct_area = (
            payload.deduction_area_m2
            if payload.deduction_area_m2 is not None
            else (float(sess["exclusion_area_m2"]) if payload.use_session_net_area else 0.0)
        )
        length = (
            payload.length_m
            if payload.length_m is not None
            else (float(sess["total_length_m"]) if payload.use_session_length else 0.0)
        )

        try:
            calc = calculate_work_item_quantity(
                payload.work_item_code,
                gross_area_m2=gross_area,
                deduction_area_m2=deduct_area,
                length_m=length,
                deduction_length_m=payload.deduction_length_m,
                height_m=payload.height_m,
                thickness_m=payload.thickness_m,
                width_m=payload.width_m,
                volume_m3=payload.volume_m3,
                displacement_volume_m3=payload.displacement_volume_m3,
                count=payload.count,
                waste_pct=payload.waste_pct,
                density_t_per_m3=payload.density_t_per_m3,
                unit_override=payload.unit_override,
                unit_rate=payload.unit_rate,
                notes=payload.specification_notes,
            )
        except SumerCalcError as exc:
            raise HTTPException(status_code=422, detail=str(exc)) from exc

        item_id = new_id("boq-")
        conn.execute(
            """
            INSERT INTO quantity_items (
                id, session_id, work_item_code, description_ar, description_en,
                unit, formula_expression, parameters_json,
                gross_quantity, deduction_quantity, net_quantity,
                unit_rate, total_cost, specification_notes, created_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                item_id,
                session_id,
                calc.work_item_code,
                payload.description_ar or calc.name_ar,
                payload.description_en or calc.name_en,
                calc.unit,
                calc.formula_expression,
                json.dumps(calc.parameters, ensure_ascii=False),
                calc.gross_quantity,
                calc.deduction_quantity,
                calc.net_quantity,
                calc.unit_rate,
                calc.total_cost,
                calc.notes,
                utc_now_iso(),
            ),
        )
        bundle = fetch_full_session_bundle(conn, session_id)
    assert bundle is not None
    return {"created_item_id": item_id, "calculated": calc.model_dump(), "bundle": bundle}


@router.delete("/{session_id}/boq/{item_id}")
def delete_quantity_item(session_id: str, item_id: str) -> dict:
    with db_connection() as conn:
        cur = conn.execute(
            "DELETE FROM quantity_items WHERE id = ? AND session_id = ?",
            (item_id, session_id),
        )
        if cur.rowcount == 0:
            raise HTTPException(status_code=404, detail="Quantity item not found")
        bundle = fetch_full_session_bundle(conn, session_id)
    assert bundle is not None
    return bundle


@router.post("/{session_id}/calibrations", status_code=201)
def record_calibration(session_id: str, payload: CalibrationCreate) -> dict:
    with db_connection() as conn:
        sess = conn.execute("SELECT * FROM measurement_sessions WHERE id = ?", (session_id,)).fetchone()
        if not sess:
            raise HTTPException(status_code=404, detail="Measurement session not found")

        tolerances = get_project_tolerances_for_session(conn, session_id)
        cal_res = evaluate_calibration_check(
            CalibrationCheckInput(
                expected_value_m=payload.expected_value_m,
                measured_value_m=payload.measured_value_m,
                reference_type=payload.reference_type,
            ),
            tolerances,
        )
        cal_id = new_id("cal-")
        conn.execute(
            """
            INSERT INTO calibration_records (
                id, session_id, reference_type, expected_value_m, measured_value_m,
                absolute_error_m, relative_error_pct, tolerance_pct, passed, device_model, performed_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                cal_id,
                session_id,
                payload.reference_type,
                cal_res.expected_value_m,
                cal_res.measured_value_m,
                cal_res.absolute_error_m,
                cal_res.relative_error_pct,
                cal_res.tolerance_pct,
                1 if cal_res.passed else 0,
                payload.device_model or sess["device_model"],
                utc_now_iso(),
            ),
        )
        conn.execute(
            "UPDATE measurement_sessions SET calibration_passed = ? WHERE id = ?",
            (1 if cal_res.passed else 0, session_id),
        )
        recalculate_and_persist_session(conn, session_id, bump_version=True)
        bundle = fetch_full_session_bundle(conn, session_id)
    assert bundle is not None
    return {"calibration": cal_res.model_dump(), "bundle": bundle}


@router.post("/{session_id}/approve")
def transition_approval(session_id: str, payload: ApprovalTransitionRequest) -> dict:
    """Enforce four-tier engineering accuracy gating and record immutable approval audit history."""
    with db_connection() as conn:
        sess = conn.execute("SELECT * FROM measurement_sessions WHERE id = ?", (session_id,)).fetchone()
        if not sess:
            raise HTTPException(status_code=404, detail="Measurement session not found")

        prev_status = sess["approval_status"]
        prev_acc = AccuracyClass(sess["accuracy_class"])
        tolerances = get_project_tolerances_for_session(conn, session_id)

        wants_approve = payload.new_status == "APPROVED"
        if wants_approve and payload.actor_role not in ("SENIOR_APPROVER", "COMPANY_ADMIN"):
            raise HTTPException(
                status_code=403,
                detail="Only SENIOR_APPROVER or COMPANY_ADMIN can finalize ENGINEER_APPROVED status.",
            )

        try:
            new_acc = determine_accuracy_class(
                method=MeasurementMethod(sess["primary_method"]),
                calibration_passed=bool(sess["calibration_passed"]),
                tracking_loss_count=int(sess["tracking_loss_count"] or 0),
                drift_warning=bool(sess["drift_warning_flag"]),
                control_point_verified=payload.control_point_verified,
                senior_engineer_approved=wants_approve,
                tolerances=tolerances,
            )
        except ToleranceViolationError as exc:
            raise HTTPException(status_code=422, detail=str(exc)) from exc

        now = utc_now_iso()
        conn.execute(
            """
            UPDATE measurement_sessions
            SET approval_status = ?, accuracy_class = ?, updated_at = ?
            WHERE id = ?
            """,
            (payload.new_status, new_acc.value, now, session_id),
        )
        conn.execute(
            """
            INSERT INTO approval_history (
                id, session_id, actor_name, actor_role, previous_status, new_status,
                previous_accuracy, new_accuracy, comments, created_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                new_id("apr-"),
                session_id,
                payload.actor_name,
                payload.actor_role,
                prev_status,
                payload.new_status,
                prev_acc.value,
                new_acc.value,
                payload.comments,
                now,
            ),
        )
        create_revision_snapshot(
            conn,
            session_id,
            payload.actor_name,
            f"Approval transition: {prev_status} -> {payload.new_status} ({new_acc.value})",
        )
        bundle = fetch_full_session_bundle(conn, session_id)
    assert bundle is not None
    return bundle
