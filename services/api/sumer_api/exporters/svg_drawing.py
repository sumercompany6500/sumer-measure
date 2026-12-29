"""Parametric 2D Dimensioned Engineering Plan & Cross-Section SVG Drawing Generator."""

from __future__ import annotations

from html import escape
from typing import Any

from sumer_calc import format_station


def generate_svg_drawing(bundle: dict[str, Any], lang: str = "ar") -> str:
    """Render a crisp, publication-grade 2D dimensioned sidewalk plan + typical cross-section SVG."""
    sess = bundle["session"]
    stations = sorted(
        bundle.get("stations") or [],
        key=lambda s: (int(s["segment_index"]), float(s["station_m"]), int(s["sequence_order"])),
    )
    exclusions = bundle.get("exclusions") or []
    calc = bundle.get("calculation") or {}
    intervals = calc.get("intervals") or []

    svg_w, svg_h = 1120, 520
    pad_x = 64
    plan_top = 86
    plan_h = 210
    plan_w = svg_w - 2 * pad_x

    max_sta = max((float(s["station_m"]) for s in stations), default=10.0)
    min_sta = min((float(s["station_m"]) for s in stations), default=0.0)
    span_x = max(1.0, max_sta - min_sta)
    max_w = max((float(s["width_m"]) for s in stations), default=2.0)
    scale_y = min(68.0, (plan_h - 45) / max(0.5, max_w))
    baseline_y = plan_top + plan_h - 24

    def sx(sta_m: float) -> float:
        return pad_x + ((sta_m - min_sta) / span_x) * plan_w

    def sy(width_m: float) -> float:
        return baseline_y - width_m * scale_y

    parts: list[str] = [
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {svg_w} {svg_h}" width="{svg_w}" height="{svg_h}" role="img" aria-label="Sumer Measure 2D Engineering Plan">',
        "<defs>",
        '  <pattern id="grid" width="20" height="20" patternUnits="userSpaceOnUse"><path d="M 20 0 L 0 0 0 20" fill="none" stroke="#e2e8f0" stroke-width="0.7"/></pattern>',
        '  <pattern id="exclHatch" width="8" height="8" patternUnits="userSpaceOnUse" patternTransform="rotate(45)"><line x1="0" y1="0" x2="0" y2="8" stroke="#dc2626" stroke-width="1.6"/></pattern>',
        '  <pattern id="aiHatch" width="8" height="8" patternUnits="userSpaceOnUse" patternTransform="rotate(-45)"><line x1="0" y1="0" x2="0" y2="8" stroke="#d97706" stroke-width="1.6"/></pattern>',
        "</defs>",
        f'<rect width="{svg_w}" height="{svg_h}" fill="#ffffff"/>',
        f'<rect x="16" y="16" width="{svg_w - 32}" height="{svg_h - 32}" fill="url(#grid)" stroke="#0f2b46" stroke-width="2" rx="6"/>',
        # Header Bar
        f'<rect x="16" y="16" width="{svg_w - 32}" height="46" fill="#0f2b46" rx="5"/>',
        f'<text x="34" y="45" fill="#ffffff" font-family="DejaVu Sans, sans-serif" font-size="15" font-weight="bold">SUMER MEASURE — 2D ENGINEERING PLAN | {escape(sess["session_code"])}</text>',
        f'<text x="{svg_w - 34}" y="45" text-anchor="end" fill="#cbd5e1" font-family="DejaVu Sans, sans-serif" font-size="12">CRS: EPSG:{sess["crs_epsg"]} | {escape(sess["accuracy_class"])} | {escape(sess["approval_status"])}</text>',
    ]

    if len(stations) >= 2:
        bottom_pts = [(sx(float(s["station_m"])), baseline_y) for s in stations]
        top_pts = [(sx(float(s["station_m"])), sy(float(s["width_m"]))) for s in stations]
        poly_str = " ".join(f"{x:.1f},{y:.1f}" for x, y in (bottom_pts + list(reversed(top_pts))))
        parts.append(f'<polygon points="{poly_str}" fill="#0ea5e9" fill-opacity="0.16" stroke="#0369a1" stroke-width="2.5"/>')

        # Curbstone baseline
        parts.append(
            f'<line x1="{bottom_pts[0][0]:.1f}" y1="{baseline_y:.1f}" x2="{bottom_pts[-1][0]:.1f}" y2="{baseline_y:.1f}" stroke="#0f172a" stroke-width="3.5"/>'
        )

        # Station verticals, labels, and width annotations
        for st in stations:
            x = sx(float(st["station_m"]))
            y = sy(float(st["width_m"]))
            lbl = format_station(float(st["station_m"]))
            parts.append(f'<line x1="{x:.1f}" y1="{baseline_y:.1f}" x2="{x:.1f}" y2="{y:.1f}" stroke="#0284c7" stroke-width="1.4" stroke-dasharray="4,3"/>')
            parts.append(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="4.2" fill="#0f2b46" stroke="#ffffff" stroke-width="1.5"/>')
            parts.append(f'<circle cx="{x:.1f}" cy="{baseline_y:.1f}" r="3.2" fill="#334155"/>')
            parts.append(
                f'<text x="{x:.1f}" y="{y - 10:.1f}" text-anchor="middle" fill="#0f2b46" font-family="DejaVu Sans, sans-serif" font-size="11" font-weight="bold">{float(st["width_m"]):.2f}m</text>'
            )
            parts.append(
                f'<text x="{x:.1f}" y="{baseline_y + 18:.1f}" text-anchor="middle" fill="#334155" font-family="DejaVu Sans, sans-serif" font-size="10">{lbl}</text>'
            )

        # Partial area labels centered in each interval
        for iv in intervals:
            if iv["length_m"] > 0:
                mx = sx(0.5 * (float(iv["start_station_m"]) + float(iv["end_station_m"])))
                my = sy(0.48 * float(iv["average_width_m"]))
                if (sx(float(iv["end_station_m"])) - sx(float(iv["start_station_m"]))) > 44:
                    parts.append(
                        f'<text x="{mx:.1f}" y="{my:.1f}" text-anchor="middle" fill="#0369a1" font-family="DejaVu Sans, sans-serif" font-size="10" font-weight="bold">{float(iv["horizontal_area_m2"]):.2f} m²</text>'
                    )

        # Exclusions overlay
        for ex in exclusions:
            ex_sta = float(ex.get("station_from_m") or (min_sta + span_x * 0.2))
            cx = sx(ex_sta)
            approved = bool(ex["engineer_approved"])
            fill_pat = "url(#exclHatch)" if approved else "url(#aiHatch)"
            stroke_c = "#dc2626" if approved else "#d97706"
            dash = "" if approved else ' stroke-dasharray="4,2"'
            if ex["shape_type"] == "CIRCLE" and ex.get("radius_m"):
                r_px = max(8.0, min(18.0, float(ex["radius_m"]) * 20.0))
                parts.append(f'<circle cx="{cx:.1f}" cy="{baseline_y - r_px - 8:.1f}" r="{r_px:.1f}" fill="{fill_pat}" stroke="{stroke_c}" stroke-width="1.8"{dash}/>')
            else:
                rw = max(18.0, min(40.0, float(ex.get("length_m") or 1.5) * 14.0))
                rh = max(14.0, min(32.0, float(ex.get("width_m") or 1.0) * 18.0))
                parts.append(f'<rect x="{cx:.1f}" y="{baseline_y - rh - 8:.1f}" width="{rw:.1f}" height="{rh:.1f}" fill="{fill_pat}" stroke="{stroke_c}" stroke-width="1.8"{dash}/>')

    # Bottom Engineering Schedule + Typical Cross-Section Box
    box_y = 338
    parts.extend(
        [
            # Left box: Typical Sidewalk Cross-Section
            f'<rect x="34" y="{box_y}" width="360" height="148" fill="#f8fafc" stroke="#94a3b8" stroke-width="1.2" rx="4"/>',
            f'<text x="48" y="{box_y + 22}" fill="#0f2b46" font-family="DejaVu Sans, sans-serif" font-size="12" font-weight="bold">TYPICAL CROSS-SECTION (2% Cross-Slope)</text>',
            f'<polygon points="75,{box_y + 82} 290,{box_y + 92} 290,{box_y + 114} 75,{box_y + 114}" fill="#cbd5e1" stroke="#334155" stroke-width="1.5"/>',
            f'<rect x="290" y="{box_y + 72}" width="22" height="48" fill="#64748b" stroke="#0f172a" stroke-width="1.5"/>',
            f'<text x="180" y="{box_y + 72}" text-anchor="middle" fill="#0369a1" font-family="DejaVu Sans, sans-serif" font-size="11">Variable Width W (1.00m – {max_w:.2f}m)</text>',
            f'<text x="180" y="{box_y + 106}" text-anchor="middle" fill="#1e293b" font-family="DejaVu Sans, sans-serif" font-size="10">Interlock 60mm + Sand 50mm + Subbase 150mm</text>',
            f'<text x="330" y="{box_y + 98}" fill="#0f172a" font-family="DejaVu Sans, sans-serif" font-size="10">Curbstone</text>',
            # Right box: Area Schedule & Title Block
            f'<rect x="412" y="{box_y}" width="674" height="148" fill="#f8fafc" stroke="#0f2b46" stroke-width="1.4" rx="4"/>',
            f'<text x="428" y="{box_y + 24}" fill="#0f2b46" font-family="DejaVu Sans, sans-serif" font-size="12" font-weight="bold">ENGINEERING AREA SCHEDULE &amp; PROVENANCE</text>',
            f'<text x="428" y="{box_y + 48}" fill="#334155" font-family="DejaVu Sans, sans-serif" font-size="11">Project: {escape(sess["project_code"])} — {escape(sess["project_name_en"])}</text>',
            f'<text x="428" y="{box_y + 68}" fill="#334155" font-family="DejaVu Sans, sans-serif" font-size="11">Street / Side: {escape(sess["street_name_en"])} — {escape(sess["side_label_en"])}</text>',
            f'<text x="428" y="{box_y + 92}" fill="#0f2b46" font-family="DejaVu Sans, sans-serif" font-size="12" font-weight="bold">Total Length: {float(sess["total_length_m"]):.2f} m   |   Gross Area: {float(sess["gross_area_m2"]):.3f} m²   |   Exclusions: -{float(sess["exclusion_area_m2"]):.3f} m²</text>',
            f'<text x="428" y="{box_y + 116}" fill="#15803d" font-family="DejaVu Sans, sans-serif" font-size="14" font-weight="bold">NET BILLABLE AREA: {float(sess["net_area_m2"]):.3f} m²  (±{float(sess.get("uncertainty_pct") or 0):.2f}%)</text>',
            f'<text x="428" y="{box_y + 136}" fill="#475569" font-family="DejaVu Sans, sans-serif" font-size="10">Engineer: {escape(sess["engineer_name"])} | Method: {escape(sess["primary_method"])} | Red Hatch = Approved Exclusion | Amber = Pending AI Review</text>',
        ]
    )

    parts.append("</svg>")
    return "\n".join(parts)
