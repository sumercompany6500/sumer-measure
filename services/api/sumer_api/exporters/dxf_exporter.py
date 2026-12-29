"""AutoCAD DXF 2D Engineering Plan Exporter (ezdxf — MIT licensed).

Generates layered CAD drawings containing:
- SUMER_BOUNDARY: Closed sidewalk boundary polylines per segment
- SUMER_STATIONS: Transverse station width lines and baseline ticks
- SUMER_ANNOTATIONS: Station labels (0+000..), width dimensions, partial areas
- SUMER_EXCLUSIONS: Exclusion zones (manholes, tree pits, etc.)
- SUMER_TITLEBLOCK: Engineering metadata & net area schedule
"""

from __future__ import annotations

import io
from collections import defaultdict
from typing import Any

import ezdxf

from sumer_calc import format_station


def generate_dxf_drawing(bundle: dict[str, Any]) -> bytes:
    """Create an AutoCAD R2010 DXF drawing directly from measured session geometry."""
    doc = ezdxf.new("R2010", setup=True)
    doc.units = ezdxf.units.M
    msp = doc.modelspace()

    # Standard civil engineering CAD layers
    doc.layers.add("SUMER_BOUNDARY", color=5)      # Blue
    doc.layers.add("SUMER_BASELINE", color=8)      # Gray
    doc.layers.add("SUMER_STATIONS", color=3)      # Green
    doc.layers.add("SUMER_DIMENSIONS", color=2)    # Yellow
    doc.layers.add("SUMER_EXCLUSIONS", color=1)    # Red
    doc.layers.add("SUMER_ANNOTATIONS", color=7)   # White/Black

    sess = bundle["session"]
    stations = bundle.get("stations") or []
    exclusions = bundle.get("exclusions") or []
    calc = bundle.get("calculation") or {}

    grouped: dict[int, list[dict[str, Any]]] = defaultdict(list)
    for st in stations:
        grouped[int(st["segment_index"])].append(st)

    max_station = max((float(s["station_m"]) for s in stations), default=10.0)
    max_width = max((float(s["width_m"]) for s in stations), default=2.0)

    for seg_idx, seg_stations in sorted(grouped.items()):
        seg_stations = sorted(seg_stations, key=lambda s: (float(s["station_m"]), int(s["sequence_order"])))
        if len(seg_stations) < 2:
            continue

        # Build closed sidewalk polygon: curb baseline (x, 0) -> outer boundary (x, width)
        has_coords = all(
            s.get("p1_x") is not None and s.get("p1_y") is not None and s.get("p2_x") is not None and s.get("p2_y") is not None
            for s in seg_stations
        )
        if has_coords:
            bottom_edge = [(float(s["p1_x"]), float(s["p1_y"])) for s in seg_stations]
            top_edge = [(float(s["p2_x"]), float(s["p2_y"])) for s in seg_stations]
        else:
            bottom_edge = [(float(s["station_m"]), 0.0) for s in seg_stations]
            top_edge = [(float(s["station_m"]), float(s["width_m"])) for s in seg_stations]

        ring = bottom_edge + list(reversed(top_edge))
        msp.add_lwpolyline(ring, close=True, dxfattribs={"layer": "SUMER_BOUNDARY", "lineweight": 35})
        msp.add_lwpolyline(bottom_edge, dxfattribs={"layer": "SUMER_BASELINE"})

        for st, p1, p2 in zip(seg_stations, bottom_edge, top_edge):
            msp.add_line(p1, p2, dxfattribs={"layer": "SUMER_STATIONS"})
            label = format_station(float(st["station_m"]))
            msp.add_text(
                label,
                dxfattribs={"layer": "SUMER_ANNOTATIONS", "height": 0.35, "insert": (p1[0] - 0.5, p1[1] - 0.8)},
            )
            msp.add_text(
                f"W={float(st['width_m']):.2f}m",
                dxfattribs={"layer": "SUMER_DIMENSIONS", "height": 0.32, "insert": (p2[0] - 0.5, p2[1] + 0.35)},
            )

    # Interval partial area labels
    for iv in calc.get("intervals") or []:
        if iv["length_m"] > 0:
            mid_x = 0.5 * (float(iv["start_station_m"]) + float(iv["end_station_m"]))
            mid_y = 0.5 * float(iv["average_width_m"])
            msp.add_text(
                f"{float(iv['horizontal_area_m2']):.2f} m2",
                dxfattribs={"layer": "SUMER_ANNOTATIONS", "height": 0.30, "insert": (mid_x - 0.8, mid_y)},
            )

    # Exclusion zones
    for ex in exclusions:
        sx = float(ex.get("station_from_m") or 0.0)
        ex_layer = "SUMER_EXCLUSIONS"
        if ex["shape_type"] == "CIRCLE" and ex.get("radius_m"):
            r = float(ex["radius_m"])
            msp.add_circle((sx + r, min(0.8, max_width * 0.5)), radius=r, dxfattribs={"layer": ex_layer})
        elif ex["shape_type"] == "RECTANGLE" and ex.get("length_m") and ex.get("width_m"):
            el, ew = float(ex["length_m"]), float(ex["width_m"])
            rect = [(sx, 0.2), (sx + el, 0.2), (sx + el, 0.2 + ew), (sx, 0.2 + ew)]
            msp.add_lwpolyline(rect, close=True, dxfattribs={"layer": ex_layer})
        msp.add_text(
            f"EXCL: {ex['label_en']} (-{float(ex['computed_area_m2']):.2f}m2)",
            dxfattribs={"layer": ex_layer, "height": 0.25, "insert": (sx, -1.6)},
        )

    # Title & Area Schedule block
    tb_y = max_width + 2.5
    title_lines = [
        f"SUMER MEASURE — {sess['project_code']} | {sess['session_code']} (Rev #{sess['revision_number']})",
        f"Street: {sess['street_name_en']} ({sess['side_label_en']}) | CRS: EPSG:{sess['crs_epsg']}",
        f"Length: {float(sess['total_length_m']):.2f} m | Gross: {float(sess['gross_area_m2']):.3f} m2 | Excl: {float(sess['exclusion_area_m2']):.3f} m2 | NET: {float(sess['net_area_m2']):.3f} m2",
        f"Method: {sess['primary_method']} | Accuracy: {sess['accuracy_class']} | Status: {sess['approval_status']}",
    ]
    for i, line in enumerate(title_lines):
        msp.add_text(
            line,
            dxfattribs={"layer": "SUMER_ANNOTATIONS", "height": 0.42, "insert": (0.0, tb_y + (len(title_lines) - i) * 0.7)},
        )

    # Bounding frame around title block
    frame_w = max(22.0, min(max_station, 55.0))
    msp.add_lwpolyline(
        [(-0.5, tb_y + 0.2), (frame_w, tb_y + 0.2), (frame_w, tb_y + 3.6), (-0.5, tb_y + 3.6)],
        close=True,
        dxfattribs={"layer": "SUMER_BASELINE"},
    )

    stream = io.StringIO()
    doc.write(stream)
    return stream.getvalue().encode("utf-8")
