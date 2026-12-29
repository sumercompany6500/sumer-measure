"""RFC 7946 GeoJSON Exporter using proper pyproj UTM <-> WGS84 projection (NEVER naive lat/lon math)."""

from __future__ import annotations

import json
from typing import Any

from sumer_calc import GeoPoint, Point3D, format_station, projected_to_wgs84, wgs84_to_projected


def generate_geojson(bundle: dict[str, Any]) -> bytes:
    """Export sidewalk boundary polygon and measurement stations as RFC 7946 GeoJSON (WGS84)."""
    sess = bundle["session"]
    stations = sorted(
        bundle.get("stations") or [],
        key=lambda s: (int(s["segment_index"]), float(s["station_m"]), int(s["sequence_order"])),
    )
    crs_epsg = int(sess.get("crs_epsg") or 32638)
    start_lat = float(sess.get("start_lat") or 33.296842)
    start_lon = float(sess.get("start_lon") or 44.421105)

    # Project start anchor into metric UTM so local stationing (x=station_m, y=width_m) transforms cleanly to WGS84
    used_epsg, [origin_utm] = wgs84_to_projected([GeoPoint(latitude=start_lat, longitude=start_lon)], target_epsg=crs_epsg)

    features: list[dict[str, Any]] = []
    bottom_utm: list[Point3D] = []
    top_utm: list[Point3D] = []

    for st in stations:
        if st.get("p1_x") is not None and st.get("p1_y") is not None and st.get("p2_x") is not None and st.get("p2_y") is not None:
            p1 = Point3D(x=float(st["p1_x"]), y=float(st["p1_y"]), z=float(st.get("p1_z") or 0.0))
            p2 = Point3D(x=float(st["p2_x"]), y=float(st["p2_y"]), z=float(st.get("p2_z") or 0.0))
        else:
            p1 = Point3D(x=origin_utm.x + float(st["station_m"]), y=origin_utm.y, z=float(st.get("elevation_m") or 0.0))
            p2 = Point3D(
                x=origin_utm.x + float(st["station_m"]),
                y=origin_utm.y + float(st["width_m"]),
                z=float(st.get("elevation_m") or 0.0),
            )
        bottom_utm.append(p1)
        top_utm.append(p2)

    if len(stations) >= 2:
        ring_utm = bottom_utm + list(reversed(top_utm)) + [bottom_utm[0]]
        ring_wgs = projected_to_wgs84(ring_utm, source_epsg=used_epsg)
        coords = [[round(pt.longitude, 7), round(pt.latitude, 7), round(pt.elevation_m, 3)] for pt in ring_wgs]
        features.append(
            {
                "type": "Feature",
                "properties": {
                    "feature_type": "sidewalk_boundary",
                    "session_code": sess["session_code"],
                    "title_ar": sess["title_ar"],
                    "title_en": sess["title_en"],
                    "projected_crs_epsg": used_epsg,
                    "accuracy_class": sess["accuracy_class"],
                    "approval_status": sess["approval_status"],
                    "measurement_method": sess["primary_method"],
                    "total_length_m": float(sess["total_length_m"]),
                    "gross_area_m2": float(sess["gross_area_m2"]),
                    "exclusion_area_m2": float(sess["exclusion_area_m2"]),
                    "net_area_m2": float(sess["net_area_m2"]),
                },
                "geometry": {"type": "Polygon", "coordinates": [coords]},
            }
        )

        # Station marker points along curb edge
        bottom_wgs = projected_to_wgs84(bottom_utm, source_epsg=used_epsg)
        for st, pt in zip(stations, bottom_wgs):
            features.append(
                {
                    "type": "Feature",
                    "properties": {
                        "feature_type": "sidewalk_station",
                        "station_label": format_station(float(st["station_m"])),
                        "station_m": float(st["station_m"]),
                        "width_m": float(st["width_m"]),
                        "elevation_m": float(st.get("elevation_m") or 0.0),
                        "method": st["method"],
                        "reason": st.get("boundary_change_reason"),
                        "notes": st.get("notes"),
                    },
                    "geometry": {
                        "type": "Point",
                        "coordinates": [round(pt.longitude, 7), round(pt.latitude, 7), round(pt.elevation_m, 3)],
                    },
                }
            )

    fc = {
        "type": "FeatureCollection",
        "name": f"sumer_measure_{sess['session_code']}",
        "metadata": {
            "generator": "Sumer Measure Engineering Engine",
            "projected_crs_epsg": used_epsg,
            "accuracy_class": sess["accuracy_class"],
        },
        "features": features,
    }
    return json.dumps(fc, ensure_ascii=False, indent=2).encode("utf-8")
