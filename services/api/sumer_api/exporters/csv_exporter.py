"""UTF-8 BOM CSV Exporter (full Arabic compatibility with Microsoft Excel)."""

from __future__ import annotations

import csv
import io
from typing import Any


def generate_csv_export(bundle: dict[str, Any]) -> bytes:
    """Export sidewalk station intervals and session summary as UTF-8 BOM CSV."""
    sess = bundle["session"]
    calc = bundle.get("calculation") or {}
    intervals = calc.get("intervals") or []

    buf = io.StringIO()
    writer = csv.writer(buf)
    writer.writerow(["Sumer Measure Engineering Export", sess["session_code"], sess["project_code"], sess["accuracy_class"], sess["approval_status"]])
    writer.writerow(
        [
            "Segment",
            "From Station",
            "To Station",
            "Length_m",
            "Slope_3D_Length_m",
            "Width_Start_m",
            "Width_End_m",
            "Average_Width_m",
            "Formula",
            "Partial_Horizontal_Area_m2",
            "Partial_3D_Surface_Area_m2",
            "Cumulative_Area_m2",
            "Interval_Uncertainty_m2",
        ]
    )
    for iv in intervals:
        writer.writerow(
            [
                iv["segment_index"],
                iv["start_station_label"],
                iv["end_station_label"],
                iv["length_m"],
                iv["slope_length_3d_m"],
                iv["width_start_m"],
                iv["width_end_m"],
                iv["average_width_m"],
                iv["formula_used"],
                iv["horizontal_area_m2"],
                iv["surface_3d_area_m2"],
                iv["cumulative_horizontal_area_m2"],
                iv["interval_uncertainty_m2"],
            ]
        )
    writer.writerow([])
    writer.writerow(["Total Horizontal Length (m)", sess["total_length_m"]])
    writer.writerow(["Gross Area (m2)", sess["gross_area_m2"]])
    writer.writerow(["Approved Exclusions (m2)", sess["exclusion_area_m2"]])
    writer.writerow(["Net Billable Area (m2)", sess["net_area_m2"]])
    writer.writerow(["Uncertainty (m2)", sess.get("estimated_uncertainty_m2")])
    return buf.getvalue().encode("utf-8-sig")
