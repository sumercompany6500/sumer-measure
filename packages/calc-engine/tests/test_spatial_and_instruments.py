"""Unit tests for spatial surface detection, 3D object estimation, loop closure, drift correction, NMEA RTK, and BLE laser parsers."""

import math
import struct
import pytest

from sumer_calc import (
    GnssFixQuality,
    Point2D,
    Point3D,
    SumerCalcError,
    adjust_traverse_bowditch,
    classify_surface_from_normal,
    correct_linear_chainage_drift,
    estimate_object_dimensions_3d,
    fit_plane_and_classify_3d,
    parse_bosch_glm_measurement,
    parse_leica_disto_ble_payload,
    parse_nmea_gga,
    parse_nmea_gst,
)


def _nmea(body: str) -> str:
    cs = 0
    for ch in body:
        cs ^= ord(ch)
    return f"${body}*{cs:02X}"


def test_surface_classification_floor_wall_inclined():
    floor = fit_plane_and_classify_3d([Point3D(x=0, y=0, z=0), Point3D(x=2, y=0.002, z=0), Point3D(x=0, y=0.001, z=2)])
    assert floor.surface_type == "FLOOR_HORIZONTAL"
    assert floor.is_reliable_plane is True

    wall = classify_surface_from_normal(Point3D(x=1.0, y=0.02, z=0.0))
    assert wall.surface_type == "WALL_VERTICAL"

    ramp = classify_surface_from_normal(Point3D(x=0.0, y=math.cos(math.radians(30)), z=math.sin(math.radians(30))))
    assert ramp.surface_type == "INCLINED_SURFACE"
    assert ramp.tilt_from_horizontal_deg == pytest.approx(30.0, abs=0.05)


def test_3d_construction_brick_object_estimation():
    # Standard clay brick: 24cm x 11.5cm x 7.5cm
    brick = estimate_object_dimensions_3d("Clay Brick", 0.24, 0.115, 0.075)
    assert brick.footprint_perimeter_m == pytest.approx(0.71)
    assert brick.base_area_m2 == pytest.approx(0.0276)
    assert brick.volume_m3 == pytest.approx(0.00207)


def test_bowditch_loop_closure_and_linear_drift_correction():
    # 10m x 10m loop closing 0.20m off in X -> perimeter 40.0m -> 0.50% misclosure
    loop = [
        Point2D(x=0.0, y=0.0),
        Point2D(x=10.0, y=0.0),
        Point2D(x=10.0, y=10.0),
        Point2D(x=0.0, y=10.0),
        Point2D(x=0.20, y=0.0),
    ]
    res = adjust_traverse_bowditch(loop, max_misclosure_pct=1.0)
    assert res.within_tolerance is True
    assert res.linear_misclosure_m == pytest.approx(0.20)
    assert res.adjusted_points[-1].x == pytest.approx(0.0, abs=1e-4)
    assert res.adjusted_points[-1].y == pytest.approx(0.0, abs=1e-4)

    # Walked 91.8m raw VIO vs verified 90.0m steel tape/RTK reference
    drift = correct_linear_chainage_drift([0.0, 20.4, 51.0, 91.8], 90.0)
    assert drift.drift_error_m == pytest.approx(1.8)
    assert drift.drift_pct == pytest.approx(2.0)
    assert drift.corrected_stations_m[-1] == pytest.approx(90.0)


def test_nmea_rtk_gga_gst_and_leica_bosch_laser_parsers():
    gga = parse_nmea_gga(_nmea("GNGGA,081520.00,3317.8105,N,04425.2663,E,4,18,0.6,34.250,M,-12.4,M,1.0,0000"))
    assert gga.fix_quality == GnssFixQuality.RTK_FIX
    assert gga.latitude == pytest.approx(33.29684167, abs=1e-5)
    assert gga.longitude == pytest.approx(44.421105, abs=1e-5)
    assert gga.satellites_used == 18

    gst = parse_nmea_gst(_nmea("GNGST,081520.00,0.015,0.012,0.009,45.0,0.011,0.010,0.018"))
    assert gst.horizontal_rms_m == pytest.approx(math.hypot(0.011, 0.010), abs=1e-4)

    with pytest.raises(SumerCalcError):
        parse_nmea_gga("$GNGGA,bad*00")

    # Leica DISTO BLE float32 LE: 5.000m at 30 deg tilt -> horizontal = 4.3301m, vertical = 2.500m
    dist_bytes = struct.pack("<f", 5.0)
    incl_bytes = struct.pack("<f", math.radians(30.0))
    leica = parse_leica_disto_ble_payload(dist_bytes, incl_bytes)
    assert leica.horizontal_distance_m == pytest.approx(4.3301, abs=1e-3)
    assert leica.vertical_delta_m == pytest.approx(2.5, abs=1e-3)

    bosch = parse_bosch_glm_measurement(10.0, 0.0)
    assert bosch.horizontal_distance_m == pytest.approx(10.0)
