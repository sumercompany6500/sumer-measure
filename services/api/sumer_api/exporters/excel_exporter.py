"""Styled Excel (.xlsx) Quantity Sheet Exporter with live formulas & Arabic RTL support."""

from __future__ import annotations

import io
from typing import Any

from openpyxl import Workbook
from openpyxl.styles import Alignment, Border, Font, PatternFill, Side
from openpyxl.utils import get_column_letter


def _style_header_row(ws, row_idx: int, col_count: int) -> None:
    fill = PatternFill(start_color="0F2B46", end_color="0F2B46", fill_type="solid")
    font = Font(name="Calibri", size=11, bold=True, color="FFFFFF")
    thin = Side(border_style="thin", color="CBD5E1")
    border = Border(left=thin, right=thin, top=thin, bottom=thin)
    for col in range(1, col_count + 1):
        cell = ws.cell(row=row_idx, column=col)
        cell.fill = fill
        cell.font = font
        cell.alignment = Alignment(horizontal="center", vertical="center", wrap_text=True)
        cell.border = border
    ws.row_dimensions[row_idx].height = 26


def _autofit(ws) -> None:
    for col_idx, col_cells in enumerate(ws.columns, start=1):
        max_len = 12
        for cell in col_cells:
            val = "" if cell.value is None else str(cell.value)
            if not val.startswith("="):
                max_len = max(max_len, min(42, len(val) + 4))
        ws.column_dimensions[get_column_letter(col_idx)].width = max_len


def generate_excel_report(bundle: dict[str, Any], lang: str = "ar") -> bytes:
    """Generate a multi-sheet professional engineering quantity sheet (.xlsx) with live Excel formulas."""
    wb = Workbook()
    sess = bundle["session"]
    calc = bundle.get("calculation") or {}
    stations = bundle.get("stations") or []
    exclusions = bundle.get("exclusions") or []
    boq = bundle.get("quantity_items") or []
    calibrations = bundle.get("calibrations") or []
    approvals = bundle.get("approvals") or []

    rtl = lang == "ar"
    title_font = Font(name="Calibri", size=14, bold=True, color="0F2B46")
    bold_font = Font(name="Calibri", size=11, bold=True)
    accent_fill = PatternFill(start_color="E2F0FB", end_color="E2F0FB", fill_type="solid")

    # 1. Summary Sheet
    ws_sum = wb.active
    ws_sum.title = "ملخص الذرعة" if rtl else "Summary"
    ws_sum.views.sheetView[0].rightToLeft = rtl

    ws_sum["A1"] = "سومر ميجر — تقرير الذرعة الهندسية / Sumer Measure Engineering Quantity Report"
    ws_sum["A1"].font = title_font
    ws_sum.merge_cells("A1:D1")

    meta_rows = [
        ("الشركة / Company", sess["company_name_ar"], sess["company_name_en"]),
        ("المشروع / Project", f"{sess['project_code']} — {sess['project_name_ar']}", sess["project_name_en"]),
        ("الحي والشارع / Location", f"{sess['district_name_ar']} — {sess['street_name_ar']}", f"{sess['district_name_en']} / {sess['street_name_en']}"),
        ("الجهة / Side", sess["side_label_ar"], sess["side_label_en"]),
        ("رمز الجلسة / Session", sess["session_code"], sess["title_en"]),
        ("المهندس / Engineer", sess["engineer_name"], f"Revision #{sess['revision_number']}"),
        ("طريقة القياس / Method", sess["primary_method"], f"Basis: {sess['calculation_basis']}"),
        ("تصنيف الدقة / Accuracy Class", sess["accuracy_class"], f"Approval: {sess['approval_status']}"),
        ("نظام الإحداثيات / CRS", f"EPSG:{sess['crs_epsg']}", f"Calibration Passed: {'YES' if sess['calibration_passed'] else 'NO'}"),
    ]
    for idx, (k, v1, v2) in enumerate(meta_rows, start=3):
        ws_sum.cell(row=idx, column=1, value=k).font = bold_font
        ws_sum.cell(row=idx, column=2, value=v1)
        ws_sum.cell(row=idx, column=3, value=v2)

    kpi_start = len(meta_rows) + 4
    ws_sum.cell(row=kpi_start, column=1, value="ملخص الكميات / Quantity Summary").font = title_font
    headers = ["البند / Metric", "القيمة / Value", "الوحدة / Unit", "ملاحظات / Notes"]
    for c, h in enumerate(headers, start=1):
        ws_sum.cell(row=kpi_start + 1, column=c, value=h)
    _style_header_row(ws_sum, kpi_start + 1, 4)

    kpi_rows = [
        ("الطول الكلي / Total Horizontal Length", float(sess["total_length_m"]), "m", f"3D Slope: {calc.get('total_slope_length_3d_m', sess['total_length_m'])} m"),
        ("المساحة الإجمالية / Gross Area", float(sess["gross_area_m2"]), "m2", f"Provenance: {calc.get('geometry_provenance', 'FIELD_MEASURED')}"),
        ("الاستقطاعات المعتمدة / Approved Exclusions", float(sess["exclusion_area_m2"]), "m2", f"Pending AI: {calc.get('pending_ai_exclusion_area_m2', 0.0)} m²"),
        ("المساحة الصافية / Net Area", float(sess["net_area_m2"]), "m2", f"Uncertainty: ±{sess.get('estimated_uncertainty_m2') or 0:.3f} m² ({sess.get('uncertainty_pct') or 0:.2f}%)"),
        ("المساحة السطحية 3D / Actual 3D Surface Area", float(calc.get("net_surface_3d_area_m2", sess["net_area_m2"])), "m2", "Includes longitudinal grade & cross-slope"),
    ]
    for offset, (lbl, val, unit, note) in enumerate(kpi_rows, start=2):
        r = kpi_start + offset
        ws_sum.cell(row=r, column=1, value=lbl)
        c_val = ws_sum.cell(row=r, column=2, value=val)
        c_val.number_format = "#,##0.000"
        ws_sum.cell(row=r, column=3, value=unit)
        ws_sum.cell(row=r, column=4, value=note)
        if offset == 5:
            for col in range(1, 5):
                ws_sum.cell(row=r, column=col).fill = accent_fill
                ws_sum.cell(row=r, column=col).font = bold_font
    _autofit(ws_sum)

    # 2. Station Schedule Sheet (with LIVE trapezoidal formulas!)
    ws_st = wb.create_sheet("المحطات والمساحات" if rtl else "Stations & Areas")
    ws_st.views.sheetView[0].rightToLeft = rtl
    st_headers = [
        "#",
        "المقطع / Seg",
        "المحطة (م) / Station (m)",
        "العرض (م) / Width (m)",
        "الطول L (م) / Length L",
        "متوسط العرض / Avg W",
        "المساحة الجزئية (م²) / Partial Area",
        "المساحة التراكمية (م²) / Cumulative",
        "المنسوب (م) / Elev",
        "طريقة القياس / Method",
        "سبب التغير / Notes",
    ]
    for c, h in enumerate(st_headers, start=1):
        ws_st.cell(row=1, column=c, value=h)
    _style_header_row(ws_st, 1, len(st_headers))

    for idx, st in enumerate(stations, start=2):
        ws_st.cell(row=idx, column=1, value=idx - 1)
        ws_st.cell(row=idx, column=2, value=int(st["segment_index"]))
        c_sta = ws_st.cell(row=idx, column=3, value=float(st["station_m"]))
        c_sta.number_format = "0.00"
        c_w = ws_st.cell(row=idx, column=4, value=float(st["width_m"]))
        c_w.number_format = "0.00"
        if idx == 2:
            ws_st.cell(row=idx, column=5, value=0.0)
            ws_st.cell(row=idx, column=6, value=float(st["width_m"]))
            ws_st.cell(row=idx, column=7, value=0.0)
            ws_st.cell(row=idx, column=8, value=0.0)
        else:
            prev_seg = int(stations[idx - 3]["segment_index"])
            curr_seg = int(st["segment_index"])
            if curr_seg == prev_seg:
                ws_st.cell(row=idx, column=5, value=f"=C{idx}-C{idx-1}").number_format = "0.00"
                ws_st.cell(row=idx, column=6, value=f"=(D{idx-1}+D{idx})/2").number_format = "0.000"
                ws_st.cell(row=idx, column=7, value=f"=F{idx}*E{idx}").number_format = "0.000"
            else:
                ws_st.cell(row=idx, column=5, value=0.0)
                ws_st.cell(row=idx, column=6, value=float(st["width_m"]))
                ws_st.cell(row=idx, column=7, value=0.0)
            ws_st.cell(row=idx, column=8, value=f"=H{idx-1}+G{idx}").number_format = "0.000"

        ws_st.cell(row=idx, column=9, value=float(st.get("elevation_m") or 0.0)).number_format = "0.00"
        ws_st.cell(row=idx, column=10, value=st["method"])
        ws_st.cell(row=idx, column=11, value=st.get("notes") or st.get("boundary_change_reason") or "")

    tot_row = len(stations) + 2
    ws_st.cell(row=tot_row, column=1, value="TOTAL / المجموع").font = bold_font
    if len(stations) >= 2:
        ws_st.cell(row=tot_row, column=5, value=f"=SUM(E2:E{tot_row-1})").number_format = "0.00"
        ws_st.cell(row=tot_row, column=7, value=f"=SUM(G2:G{tot_row-1})").number_format = "0.000"
        ws_st.cell(row=tot_row, column=8, value=f"=H{tot_row-1}").number_format = "0.000"
    for c in range(1, len(st_headers) + 1):
        ws_st.cell(row=tot_row, column=c).fill = accent_fill
        ws_st.cell(row=tot_row, column=c).font = bold_font
    _autofit(ws_st)

    # 3. Exclusions Sheet
    ws_ex = wb.create_sheet("الاستقطاعات" if rtl else "Exclusions")
    ws_ex.views.sheetView[0].rightToLeft = rtl
    ex_headers = ["الوصف عربي", "Description (EN)", "الفئة / Category", "الشكل / Shape", "المساحة (م²) / Area", "مقترح AI؟", "معتمد هندسياً؟ / Approved"]
    for c, h in enumerate(ex_headers, start=1):
        ws_ex.cell(row=1, column=c, value=h)
    _style_header_row(ws_ex, 1, len(ex_headers))
    for idx, ex in enumerate(exclusions, start=2):
        ws_ex.cell(row=idx, column=1, value=ex["label_ar"])
        ws_ex.cell(row=idx, column=2, value=ex["label_en"])
        ws_ex.cell(row=idx, column=3, value=ex["category"])
        ws_ex.cell(row=idx, column=4, value=ex["shape_type"])
        ws_ex.cell(row=idx, column=5, value=float(ex["computed_area_m2"])).number_format = "0.000"
        ws_ex.cell(row=idx, column=6, value="YES" if ex["is_ai_suggested"] else "NO")
        ws_ex.cell(row=idx, column=7, value="APPROVED" if ex["engineer_approved"] else "PENDING REVIEW")
    _autofit(ws_ex)

    # 4. BOQ Sheet
    ws_boq = wb.create_sheet("جدول الكميات BOQ" if rtl else "BOQ Schedule")
    ws_boq.views.sheetView[0].rightToLeft = rtl
    boq_headers = [
        "رمز البند / Code",
        "الوصف عربي",
        "Description (EN)",
        "الوحدة / Unit",
        "المعادلة / Formula",
        "الإجمالي / Gross",
        "الاستقطاع / Deduction",
        "الصافي / Net Qty",
        "سعر الوحدة / Rate",
        "الإجمالي المالي / Total",
    ]
    for c, h in enumerate(boq_headers, start=1):
        ws_boq.cell(row=1, column=c, value=h)
    _style_header_row(ws_boq, 1, len(boq_headers))
    for idx, item in enumerate(boq, start=2):
        ws_boq.cell(row=idx, column=1, value=item["work_item_code"])
        ws_boq.cell(row=idx, column=2, value=item["description_ar"])
        ws_boq.cell(row=idx, column=3, value=item["description_en"])
        ws_boq.cell(row=idx, column=4, value=item["unit"])
        ws_boq.cell(row=idx, column=5, value=item["formula_expression"])
        ws_boq.cell(row=idx, column=6, value=float(item["gross_quantity"])).number_format = "#,##0.000"
        ws_boq.cell(row=idx, column=7, value=float(item["deduction_quantity"])).number_format = "#,##0.000"
        ws_boq.cell(row=idx, column=8, value=float(item["net_quantity"])).number_format = "#,##0.000"
        rate = float(item["unit_rate"]) if item.get("unit_rate") is not None else 0.0
        ws_boq.cell(row=idx, column=9, value=rate).number_format = "#,##0.00"
        ws_boq.cell(row=idx, column=10, value=f"=H{idx}*I{idx}").number_format = "#,##0.00"
    _autofit(ws_boq)

    # 5. Audit & Calibration Sheet
    ws_aud = wb.create_sheet("المعايرة والاعتماد" if rtl else "QC & Approvals")
    ws_aud.views.sheetView[0].rightToLeft = rtl
    ws_aud["A1"] = "سجل المعايرة / Calibration Records"
    ws_aud["A1"].font = bold_font
    cal_headers = ["Reference Type", "Expected (m)", "Measured (m)", "Error (m)", "Error (%)", "Tolerance (%)", "Result", "Date"]
    for c, h in enumerate(cal_headers, start=1):
        ws_aud.cell(row=2, column=c, value=h)
    _style_header_row(ws_aud, 2, len(cal_headers))
    for idx, cal in enumerate(calibrations, start=3):
        ws_aud.cell(row=idx, column=1, value=cal["reference_type"])
        ws_aud.cell(row=idx, column=2, value=float(cal["expected_value_m"]))
        ws_aud.cell(row=idx, column=3, value=float(cal["measured_value_m"]))
        ws_aud.cell(row=idx, column=4, value=float(cal["absolute_error_m"]))
        ws_aud.cell(row=idx, column=5, value=float(cal["relative_error_pct"]))
        ws_aud.cell(row=idx, column=6, value=float(cal["tolerance_pct"]))
        ws_aud.cell(row=idx, column=7, value="PASS" if cal["passed"] else "FAIL")
        ws_aud.cell(row=idx, column=8, value=cal["performed_at"])

    ap_start = len(calibrations) + 5
    ws_aud.cell(row=ap_start, column=1, value="سجل الاعتماد / Approval History").font = bold_font
    ap_headers = ["Actor", "Role", "Prev Status", "New Status", "Accuracy Class", "Comments", "Timestamp"]
    for c, h in enumerate(ap_headers, start=1):
        ws_aud.cell(row=ap_start + 1, column=c, value=h)
    _style_header_row(ws_aud, ap_start + 1, len(ap_headers))
    for idx, ap in enumerate(approvals, start=ap_start + 2):
        ws_aud.cell(row=idx, column=1, value=ap["actor_name"])
        ws_aud.cell(row=idx, column=2, value=ap["actor_role"])
        ws_aud.cell(row=idx, column=3, value=ap["previous_status"])
        ws_aud.cell(row=idx, column=4, value=ap["new_status"])
        ws_aud.cell(row=idx, column=5, value=ap["new_accuracy"])
        ws_aud.cell(row=idx, column=6, value=ap.get("comments") or "")
        ws_aud.cell(row=idx, column=7, value=ap["created_at"])
    _autofit(ws_aud)

    buf = io.BytesIO()
    wb.save(buf)
    return buf.getvalue()
