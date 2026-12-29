"""Seed realistic Iraqi civil engineering sample data (Baghdad — Al-Karrada 90m Sidewalk).

Note: All seeded values represent manual steel-tape/laser engineering reference entries
matching the specification benchmark (NEVER simulated AR sensor claims).
"""

from __future__ import annotations

import json
import sqlite3

from sumer_calc import calculate_work_item_quantity

from .service import create_revision_snapshot, recalculate_and_persist_session, utc_now_iso


def seed_demo_data_if_empty(conn: sqlite3.Connection) -> None:
    count = conn.execute("SELECT COUNT(*) FROM companies").fetchone()[0]
    if count > 0:
        return

    now = utc_now_iso()
    company_id = "cmp-sumer-01"
    project_id = "prj-karrada-01"
    district_id = "dst-karrada-east"
    street_id = "str-st62"
    side_right_id = "sid-st62-right"
    side_left_id = "sid-st62-left"
    session_id = "ses-krd-001"

    conn.execute(
        """
        INSERT INTO companies (id, code, name_ar, name_en, default_lang, default_crs_epsg, erp_company_ref, created_at, updated_at)
        VALUES (?, 'SUMER-ENG', 'شركة سومر للمقاولات الهندسية', 'Sumer Engineering Contracting Co.', 'ar', 32638, 'ERP-SUMER-01', ?, ?)
        """,
        (company_id, now, now),
    )
    conn.execute(
        """
        INSERT INTO projects (
            id, company_id, code, name_ar, name_en, client_name, location_text,
            crs_epsg, tolerance_linear_pct, tolerance_area_pct, tolerance_max_drift_m,
            require_control_check, status, erp_project_ref, created_at, updated_at
        )
        VALUES (
            ?, ?, 'PRJ-BGW-2026-01',
            'تأهيل شوارع وأرصفة منطقة الكرادة',
            'Al-Karrada Streets & Sidewalks Rehabilitation',
            'أمانة بغداد — بلدية الكرادة / Baghdad Mayoralty',
            'بغداد - الكرادة الشرقية / Baghdad, Iraq (UTM 38N)',
            32638, 1.5, 2.0, 0.15, 0, 'ACTIVE', 'SUMER-CON-2026-01', ?, ?
        )
        """,
        (project_id, company_id, now, now),
    )
    conn.execute(
        """
        INSERT INTO survey_control_points (
            id, project_id, point_code, description, crs_epsg,
            easting_m, northing_m, elevation_m, latitude, longitude,
            horizontal_sigma_m, vertical_sigma_m, verified_by_name, created_at
        )
        VALUES (
            'gcp-krd-01', ?, 'BM-KRD-62A',
            'نقطة ضبط مساحي معتمدة — تقاطع شارع 62 / Verified Benchmark St. 62 Junction',
            32638, 446120.450, 3684210.820, 34.250, 33.296842, 44.421105, 0.008, 0.012,
            'م. حيدر الموسوي / Eng. Haidar Al-Musawi', ?
        )
        """,
        (project_id, now),
    )
    conn.execute(
        """
        INSERT INTO districts (id, project_id, code, name_ar, name_en, created_at)
        VALUES (?, ?, 'DST-KRD-E', 'حي الكرادة الشرقية', 'Al-Karrada Al-Sharqiya', ?)
        """,
        (district_id, project_id, now),
    )
    conn.execute(
        """
        INSERT INTO streets (id, district_id, code, name_ar, name_en, design_length_m, created_at)
        VALUES (?, ?, 'ST-62', 'شارع 62 التجاري', 'Street 62 Commercial Corridor', 90.0, ?)
        """,
        (street_id, district_id, now),
    )
    conn.execute(
        """
        INSERT INTO street_sides (id, street_id, side_type, label_ar, label_en, created_at)
        VALUES
            (?, ?, 'RIGHT', 'الجهة اليمنى (الرصيف الشرقي)', 'Right Side (East Sidewalk)', ?),
            (?, ?, 'LEFT', 'الجهة اليسرى (الرصيف الغربي)', 'Left Side (West Sidewalk)', ?)
        """,
        (side_right_id, street_id, now, side_left_id, street_id, now),
    )

    conn.execute(
        """
        INSERT INTO measurement_sessions (
            id, street_side_id, engineer_name, session_code, title_ar, title_en,
            session_type, primary_method, calculation_basis, accuracy_class, approval_status,
            crs_epsg, start_point_label, start_lat, start_lon,
            device_model, device_capability_tier, device_capabilities_json,
            calibration_passed, tracking_loss_count, drift_warning_flag, notes,
            revision_number, server_version, sync_status, measured_at, created_at, updated_at
        )
        VALUES (
            ?, ?, 'م. علي مالك / Eng. Ali Malik', 'SES-KRD-001',
            'ذرعة رصيف شارع 62 — المقطع الأول (90 م)',
            'Street 62 Right Sidewalk Survey — Section 1 (90 m)',
            'LINEAR_SIDEWALK', 'MANUAL_TAPE', 'TRAPEZOIDAL', 'FIELD_MEASURED', 'UNDER_REVIEW',
            32638, 'تقاطع شارع 62 الرئيسي (0+000)', 33.296842, 44.421105,
            'Steel Survey Tape + Reference Check (Tier 0/4)', 0,
            '{"platform":"DESKTOP","supports_arcore":false,"supports_lidar":false}',
            1, 0, 0,
            'رصيف غير منتظم متغير العرض مع ارتدادات أبنية ومدخل سيارات ومنهول صرف صحي.',
            1, 1, 'SYNCED', ?, ?, ?
        )
        """,
        (session_id, side_right_id, now, now, now),
    )

    # Exact benchmark stations from specification (0+000..0+020) + variable spacing up to 90 m
    sample_stations = [
        (1, 1, 0.0, 1.00, 34.25, 2.0, None, "START_POINT", "بداية القياس عند التقاطع"),
        (1, 2, 5.0, 1.20, 34.24, 2.0, None, "GRADUAL_WIDENING", "توسع تدريجي للرصيف"),
        (1, 3, 10.0, 2.00, 34.23, 2.0, None, "BUILDING_SETBACK", "ارتداد واجهة بناية تجارية"),
        (1, 4, 15.0, 1.50, 34.22, 2.0, None, "CORRIDOR_NARROWING", "تضيق عند عمود إنارة"),
        (1, 5, 20.0, 1.80, 34.20, 2.0, None, "REGULAR_SECTION", "نهاية المقطع التجريبي الأول"),
        (1, 6, 32.5, 1.80, 34.18, 2.0, None, "DRIVEWAY_EDGE", "بداية مدخل مرآب - تباعد غير ثابت 12.5م"),
        (1, 7, 48.0, 2.40, 34.15, 2.0, None, "PLAZA_EXPANSION", "توسع ساحة محلات - تباعد 15.5م"),
        (1, 8, 70.0, 1.60, 34.10, 2.0, None, "BOUNDARY_SHIFT", "تغير حد الرصيف - تباعد 22.0م"),
        (1, 9, 90.0, 1.40, 34.05, 2.0, None, "END_POINT", "نهاية الشارع عند محطة 0+090"),
    ]
    for seg, seq, st_m, w_m, elev, slope, rad, reason, note in sample_stations:
        conn.execute(
            """
            INSERT INTO sidewalk_stations (
                id, session_id, segment_index, sequence_order, station_m, width_m, raw_width_m,
                elevation_m, cross_slope_pct, curve_radius_m, boundary_change_reason,
                method, is_manual_override, uncertainty_m, tracking_state, notes, captured_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'MANUAL_TAPE', 0, 0.01, 'N/A', ?, ?)
            """,
            (f"stn-krd-{seq:02d}", session_id, seg, seq, st_m, w_m, w_m, elev, slope, rad, reason, note, now),
        )

    # Two engineer-approved exclusions + one pending AI-suggested exclusion (demonstrating human-in-the-loop safety)
    conn.execute(
        """
        INSERT INTO exclusion_zones (
            id, session_id, label_ar, label_en, category, shape_type,
            station_from_m, station_to_m, length_m, width_m, radius_m,
            computed_area_m2, is_ai_suggested, engineer_approved, notes, created_at
        )
        VALUES
            ('exc-krd-01', ?, 'منهول صرف صحي MH-12', 'Sanitary Manhole MH-12', 'MANHOLE', 'CIRCLE',
             11.0, 12.0, NULL, NULL, 0.45, 0.6362, 0, 1, 'غطاء حديد دكتايل قطر 90 سم', ?),
            ('exc-krd-02', ?, 'حوض شجرة #1', 'Tree Pit #1', 'TREE_PIT', 'RECTANGLE',
             38.0, 39.5, 1.50, 1.20, NULL, 1.8000, 0, 1, 'حوض تشجير غير مبلط بالمقرنص', ?),
            ('exc-krd-03', ?, 'منطقة غير مبلطة (مقترح AI بانتظار الاعتماد)', 'Unpaved Patch (AI Draft — Pending Review)', 'UNPAVED', 'RECTANGLE',
             62.0, 64.0, 2.00, 0.80, NULL, 1.6000, 1, 0, 'لا يُستقطع تلقائياً حتى موافقة المهندس', ?)
        """,
        (session_id, now, session_id, now, session_id, now),
    )

    # Passing pre-session calibration record
    conn.execute(
        """
        INSERT INTO calibration_records (
            id, session_id, reference_type, expected_value_m, measured_value_m,
            absolute_error_m, relative_error_pct, tolerance_pct, passed, device_model, performed_at
        )
        VALUES ('cal-krd-01', ?, 'KNOWN_DISTANCE', 2.000, 2.006, 0.006, 0.30, 1.50, 1, 'Steel Survey Tape 30m', ?)
        """,
        (session_id, now),
    )

    calc = recalculate_and_persist_session(conn, session_id, bump_version=False)
    assert calc is not None

    # Populate initial BOQ items linked to the calculated sidewalk quantities
    boq_seeds = [
        ("INTERLOCK_PAVEMENT", {"gross_area_m2": calc.gross_horizontal_area_m2, "deduction_area_m2": calc.approved_exclusion_area_m2, "waste_pct": 3.0, "unit_rate": 24.0}),
        ("CURBSTONES", {"length_m": calc.total_horizontal_length_m, "deduction_length_m": 4.0, "waste_pct": 2.0, "unit_rate": 16.5}),
        ("ROAD_SUBBASE", {"gross_area_m2": calc.gross_horizontal_area_m2, "deduction_area_m2": calc.approved_exclusion_area_m2, "thickness_m": 0.15, "waste_pct": 5.0, "unit_rate": 18.0}),
        ("MANHOLES", {"count": 1.0, "thickness_m": 1.80, "unit_rate": 450.0}),
    ]
    for idx, (code, kwargs) in enumerate(boq_seeds, start=1):
        res = calculate_work_item_quantity(code, **kwargs)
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
                f"boq-krd-{idx:02d}",
                session_id,
                res.work_item_code,
                res.name_ar,
                res.name_en,
                res.unit,
                res.formula_expression,
                json.dumps(res.parameters, ensure_ascii=False),
                res.gross_quantity,
                res.deduction_quantity,
                res.net_quantity,
                res.unit_rate,
                res.total_cost,
                res.notes,
                now,
            ),
        )

    conn.execute(
        """
        INSERT INTO approval_history (
            id, session_id, actor_name, actor_role, previous_status, new_status,
            previous_accuracy, new_accuracy, comments, created_at
        )
        VALUES (
            'apr-krd-01', ?, 'م. علي مالك / Eng. Ali Malik', 'FIELD_ENGINEER',
            'DRAFT', 'UNDER_REVIEW', 'ESTIMATED', 'FIELD_MEASURED',
            'تم إكمال ذرعة 90 متر متغيرة التباعد مع فحص معايرة 2.000 م ناجح (خطأ 0.30%).', ?
        )
        """,
        (session_id, now),
    )

    create_revision_snapshot(conn, session_id, "م. علي مالك / Eng. Ali Malik", "Initial 90m irregular sidewalk baseline survey")
