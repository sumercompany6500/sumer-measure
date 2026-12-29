"""Professional PDF Engineering Measurement Report Generator (Arabic + English via DejaVuSans)."""

from __future__ import annotations

import io
from pathlib import Path
from typing import Any

import arabic_reshaper
from bidi.algorithm import get_display
from reportlab.lib import colors
from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import ParagraphStyle, getSampleStyleSheet
from reportlab.lib.units import mm
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
from reportlab.platypus import Paragraph, SimpleDocTemplate, Spacer, Table, TableStyle

_FONT_REGISTERED = False


def _ensure_arabic_font() -> tuple[str, str]:
    global _FONT_REGISTERED
    reg_path = Path("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf")
    bold_path = Path("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf")
    if reg_path.exists() and not _FONT_REGISTERED:
        pdfmetrics.registerFont(TTFont("SumerSans", str(reg_path)))
        if bold_path.exists():
            pdfmetrics.registerFont(TTFont("SumerSansBold", str(bold_path)))
        _FONT_REGISTERED = True
    if _FONT_REGISTERED:
        return "SumerSans", "SumerSansBold" if bold_path.exists() else "SumerSans"
    return "Helvetica", "Helvetica-Bold"


def _ar(text: str) -> str:
    """Shape Arabic characters and apply BiDi ordering for ReportLab."""
    if not text:
        return ""
    if any("\u0600" <= ch <= "\u06FF" for ch in text):
        return get_display(arabic_reshaper.reshape(text))
    return text


def generate_pdf_report(bundle: dict[str, Any], lang: str = "ar") -> bytes:
    """Generate a formal engineering measurement report PDF with formulas, deductions, and approval block."""
    font_reg, font_bold = _ensure_arabic_font()
    sess = bundle["session"]
    calc = bundle.get("calculation") or {}
    intervals = calc.get("intervals") or []
    exclusions = bundle.get("exclusions") or []
    boq = bundle.get("quantity_items") or []
    calibrations = bundle.get("calibrations") or []

    buf = io.BytesIO()
    doc = SimpleDocTemplate(
        buf,
        pagesize=A4,
        leftMargin=14 * mm,
        rightMargin=14 * mm,
        topMargin=14 * mm,
        bottomMargin=14 * mm,
        title=f"Sumer Measure Report - {sess['session_code']}",
    )

    styles = getSampleStyleSheet()
    title_style = ParagraphStyle(
        "SumerTitle",
        parent=styles["Heading1"],
        fontName=font_bold,
        fontSize=15,
        textColor=colors.HexColor("#0F2B46"),
        spaceAfter=4,
    )
    h2_style = ParagraphStyle(
        "SumerH2",
        parent=styles["Heading2"],
        fontName=font_bold,
        fontSize=11,
        textColor=colors.HexColor("#0F2B46"),
        spaceBefore=10,
        spaceAfter=4,
    )
    body_style = ParagraphStyle(
        "SumerBody",
        parent=styles["Normal"],
        fontName=font_reg,
        fontSize=8.5,
        leading=12,
    )

    story = []
    header_title = (
        f"Sumer Measure | {_ar('تقرير الذرعة والمساحة الهندسية')}"
        if lang == "ar"
        else "Sumer Measure — Engineering Survey & Quantity Report"
    )
    story.append(Paragraph(header_title, title_style))
    story.append(
        Paragraph(
            f"{_ar(sess['company_name_ar'])} — {sess['company_name_en']} | "
            f"Session: <b>{sess['session_code']}</b> | Rev #{sess['revision_number']}",
            body_style,
        )
    )
    story.append(Spacer(1, 5 * mm))

    # Metadata & Classification Summary Table
    meta_data = [
        [
            _ar("المشروع / Project"),
            f"{sess['project_code']} — {_ar(sess['project_name_ar'])}",
            _ar("تصنيف الدقة / Accuracy"),
            sess["accuracy_class"],
        ],
        [
            _ar("الموقع / Location"),
            f"{_ar(sess['district_name_ar'])} — {_ar(sess['street_name_ar'])}",
            _ar("حالة الاعتماد / Approval"),
            sess["approval_status"],
        ],
        [
            _ar("الجهة / Side"),
            f"{_ar(sess['side_label_ar'])} ({sess['side_type']})",
            _ar("طريقة القياس / Method"),
            f"{sess['primary_method']} ({sess['calculation_basis']})",
        ],
        [
            _ar("المهندس / Engineer"),
            _ar(sess["engineer_name"]),
            _ar("الإحداثيات / CRS"),
            f"EPSG:{sess['crs_epsg']} | Cal: {'PASS' if sess['calibration_passed'] else 'UNVERIFIED'}",
        ],
    ]
    meta_tbl = Table(meta_data, colWidths=[34 * mm, 64 * mm, 36 * mm, 48 * mm])
    meta_tbl.setStyle(
        TableStyle(
            [
                ("FONTNAME", (0, 0), (-1, -1), font_reg),
                ("FONTNAME", (0, 0), (0, -1), font_bold),
                ("FONTNAME", (2, 0), (2, -1), font_bold),
                ("FONTSIZE", (0, 0), (-1, -1), 8),
                ("BACKGROUND", (0, 0), (0, -1), colors.HexColor("#F1F5F9")),
                ("BACKGROUND", (2, 0), (2, -1), colors.HexColor("#F1F5F9")),
                ("GRID", (0, 0), (-1, -1), 0.4, colors.HexColor("#CBD5E1")),
                ("VALIGN", (0, 0), (-1, -1), "MIDDLE"),
                ("PADDING", (0, 0), (-1, -1), 4),
            ]
        )
    )
    story.append(meta_tbl)
    story.append(Spacer(1, 4 * mm))

    # KPI Box
    kpi_data = [
        [
            _ar("الطول الكلي / Length"),
            _ar("المساحة الإجمالية / Gross"),
            _ar("الاستقطاعات / Exclusions"),
            _ar("المساحة الصافية / Net Area"),
            _ar("نسبة الارتياب / Uncertainty"),
        ],
        [
            f"{float(sess['total_length_m']):.2f} m",
            f"{float(sess['gross_area_m2']):.3f} m²",
            f"-{float(sess['exclusion_area_m2']):.3f} m²",
            f"{float(sess['net_area_m2']):.3f} m²",
            f"±{float(sess.get('estimated_uncertainty_m2') or 0):.3f} m² ({float(sess.get('uncertainty_pct') or 0):.2f}%)",
        ],
    ]
    kpi_tbl = Table(kpi_data, colWidths=[34 * mm, 36 * mm, 36 * mm, 38 * mm, 38 * mm])
    kpi_tbl.setStyle(
        TableStyle(
            [
                ("FONTNAME", (0, 0), (-1, 0), font_bold),
                ("FONTNAME", (0, 1), (-1, 1), font_bold),
                ("FONTSIZE", (0, 0), (-1, 0), 7.5),
                ("FONTSIZE", (0, 1), (-1, 1), 9.5),
                ("BACKGROUND", (0, 0), (-1, 0), colors.HexColor("#0F2B46")),
                ("TEXTCOLOR", (0, 0), (-1, 0), colors.white),
                ("BACKGROUND", (3, 1), (3, 1), colors.HexColor("#DCFCE7")),
                ("ALIGN", (0, 0), (-1, -1), "CENTER"),
                ("GRID", (0, 0), (-1, -1), 0.5, colors.HexColor("#94A3B8")),
                ("PADDING", (0, 0), (-1, -1), 5),
            ]
        )
    )
    story.append(kpi_tbl)

    # Intervals Table with Formulas
    story.append(Paragraph(f"1. {_ar('جدول المحطات وحسابات شبه المنحرف')} / Sidewalk Station Intervals", h2_style))
    int_rows = [
        [
            "From",
            "To",
            "L (m)",
            "W1 (m)",
            "W2 (m)",
            "Formula",
            "Partial (m²)",
            "Cumul. (m²)",
        ]
    ]
    for iv in intervals:
        int_rows.append(
            [
                iv["start_station_label"],
                iv["end_station_label"],
                f"{iv['length_m']:.2f}",
                f"{iv['width_start_m']:.2f}",
                f"{iv['width_end_m']:.2f}",
                iv["formula_used"],
                f"{iv['horizontal_area_m2']:.3f}",
                f"{iv['cumulative_horizontal_area_m2']:.3f}",
            ]
        )
    int_tbl = Table(int_rows, colWidths=[18 * mm, 18 * mm, 14 * mm, 15 * mm, 15 * mm, 58 * mm, 22 * mm, 22 * mm])
    int_tbl.setStyle(
        TableStyle(
            [
                ("FONTNAME", (0, 0), (-1, 0), font_bold),
                ("FONTNAME", (0, 1), (-1, -1), font_reg),
                ("FONTSIZE", (0, 0), (-1, -1), 7.2),
                ("BACKGROUND", (0, 0), (-1, 0), colors.HexColor("#1E3A5F")),
                ("TEXTCOLOR", (0, 0), (-1, 0), colors.white),
                ("ROWBACKGROUNDS", (0, 1), (-1, -1), [colors.white, colors.HexColor("#F8FAFC")]),
                ("ALIGN", (2, 1), (4, -1), "RIGHT"),
                ("ALIGN", (6, 1), (7, -1), "RIGHT"),
                ("GRID", (0, 0), (-1, -1), 0.35, colors.HexColor("#CBD5E1")),
                ("PADDING", (0, 0), (-1, -1), 3.5),
            ]
        )
    )
    story.append(int_tbl)

    # Exclusions Table
    if exclusions:
        story.append(Paragraph(f"2. {_ar('الاستقطاعات والمناطق المستثناة')} / Exclusions & Deductions", h2_style))
        ex_rows = [["Label", "Category", "Shape", "Area (m²)", "Status"]]
        for ex in exclusions:
            status_txt = "APPROVED (Deducted)" if ex["engineer_approved"] else "PENDING AI REVIEW (Not Deducted)"
            ex_rows.append(
                [
                    f"{_ar(ex['label_ar'])} / {ex['label_en']}",
                    ex["category"],
                    ex["shape_type"],
                    f"{float(ex['computed_area_m2']):.3f}",
                    status_txt,
                ]
            )
        ex_tbl = Table(ex_rows, colWidths=[66 * mm, 24 * mm, 22 * mm, 22 * mm, 48 * mm])
        ex_tbl.setStyle(
            TableStyle(
                [
                    ("FONTNAME", (0, 0), (-1, 0), font_bold),
                    ("FONTNAME", (0, 1), (-1, -1), font_reg),
                    ("FONTSIZE", (0, 0), (-1, -1), 7.5),
                    ("BACKGROUND", (0, 0), (-1, 0), colors.HexColor("#334155")),
                    ("TEXTCOLOR", (0, 0), (-1, 0), colors.white),
                    ("GRID", (0, 0), (-1, -1), 0.35, colors.HexColor("#CBD5E1")),
                    ("PADDING", (0, 0), (-1, -1), 3.5),
                ]
            )
        )
        story.append(ex_tbl)

    # BOQ Table
    if boq:
        story.append(Paragraph(f"3. {_ar('جدول الكميات الهندسية')} / Construction Quantity Schedule (BOQ)", h2_style))
        boq_rows = [["Code", "Work Item", "Unit", "Formula", "Gross", "Deduct", "Net Qty"]]
        for item in boq:
            boq_rows.append(
                [
                    item["work_item_code"],
                    f"{_ar(item['description_ar'])}",
                    item["unit"],
                    item["formula_expression"],
                    f"{float(item['gross_quantity']):.2f}",
                    f"{float(item['deduction_quantity']):.2f}",
                    f"{float(item['net_quantity']):.2f}",
                ]
            )
        boq_tbl = Table(boq_rows, colWidths=[30 * mm, 42 * mm, 12 * mm, 50 * mm, 16 * mm, 16 * mm, 16 * mm])
        boq_tbl.setStyle(
            TableStyle(
                [
                    ("FONTNAME", (0, 0), (-1, 0), font_bold),
                    ("FONTNAME", (0, 1), (-1, -1), font_reg),
                    ("FONTSIZE", (0, 0), (-1, -1), 7.2),
                    ("BACKGROUND", (0, 0), (-1, 0), colors.HexColor("#0F2B46")),
                    ("TEXTCOLOR", (0, 0), (-1, 0), colors.white),
                    ("GRID", (0, 0), (-1, -1), 0.35, colors.HexColor("#CBD5E1")),
                    ("ALIGN", (4, 1), (6, -1), "RIGHT"),
                    ("PADDING", (0, 0), (-1, -1), 3.5),
                ]
            )
        )
        story.append(boq_tbl)

    # Calibration & Engineering Sign-off
    story.append(Spacer(1, 5 * mm))
    cal_summary = (
        f"Latest Calibration: Expected {calibrations[0]['expected_value_m']} m, Measured {calibrations[0]['measured_value_m']} m "
        f"(Error {calibrations[0]['relative_error_pct']}% <= {calibrations[0]['tolerance_pct']}% — {'PASS' if calibrations[0]['passed'] else 'FAIL'})"
        if calibrations
        else "No field calibration record attached (classified strictly according to QC rules)."
    )
    story.append(Paragraph(f"<b>QC Verification:</b> {cal_summary}", body_style))
    story.append(Spacer(1, 4 * mm))

    sign_tbl = Table(
        [
            [_ar("المهندس المساح / Field Engineer"), _ar("مهندس الكميات / Quantity Surveyor"), _ar("المصادقة الهندسية / Senior Approver")],
            [f"{_ar(sess['engineer_name'])}\nSignature: _________________", "Name: _________________\nSignature: _________________", f"Status: {sess['approval_status']}\nSignature: _________________"],
        ],
        colWidths=[60 * mm, 61 * mm, 61 * mm],
    )
    sign_tbl.setStyle(
        TableStyle(
            [
                ("FONTNAME", (0, 0), (-1, 0), font_bold),
                ("FONTNAME", (0, 1), (-1, 1), font_reg),
                ("FONTSIZE", (0, 0), (-1, -1), 8),
                ("BACKGROUND", (0, 0), (-1, 0), colors.HexColor("#F1F5F9")),
                ("GRID", (0, 0), (-1, -1), 0.4, colors.HexColor("#94A3B8")),
                ("PADDING", (0, 0), (-1, -1), 6),
            ]
        )
    )
    story.append(sign_tbl)

    doc.build(story)
    return buf.getvalue()
