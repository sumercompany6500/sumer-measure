"""Unit & analytical benchmark tests for the Smart Linear Sidewalk Engine."""

import math
import pytest

from sumer_calc import (
    ExclusionZone,
    GeometryProvenance,
    GeometryValidationError,
    GnssFixQuality,
    MeasurementMethod,
    Point2D,
    Point3D,
    SidewalkStation,
    TrackingInvalidError,
    TrackingState,
    calculate_sidewalk,
    format_station,
)


def test_station_formatting():
    assert format_station(0) == "0+000"
    assert format_station(5) == "0+005"
    assert format_station(15.5) == "0+015.50"
    assert format_station(1245.75) == "1+245.75"


def test_prompt_benchmark_irregular_sidewalk_20m_and_90m():
    """Verify exact trapezoidal calculation on the user's specification example + variable spacing to 90 m."""
    # Exact first 20 m from spec:
    # 0+000: 1.00 m -> 0+005: 1.20 m => ((1.00+1.20)/2)*5 = 5.50 m²
    # 0+005: 1.20 m -> 0+010: 2.00 m => ((1.20+2.00)/2)*5 = 8.00 m² (cum: 13.50)
    # 0+010: 2.00 m -> 0+015: 1.50 m => ((2.00+1.50)/2)*5 = 8.75 m² (cum: 22.25)
    # 0+015: 1.50 m -> 0+020: 1.80 m => ((1.50+1.80)/2)*5 = 8.25 m² (cum: 30.50)
    # Variable spacing beyond 20 m (NEVER forced 5 m intervals!):
    # 0+020: 1.80 m -> 0+032.5: 1.80 m => 1.80 * 12.5 = 22.50 m² (cum: 53.00)
    # 0+032.5: 1.80 m -> 0+048: 2.40 m => 2.10 * 15.5 = 32.55 m² (cum: 85.55)
    # 0+048: 2.40 m -> 0+070: 1.60 m => 2.00 * 22.0 = 44.00 m² (cum: 129.55)
    # 0+070: 1.60 m -> 0+090: 1.40 m => 1.50 * 20.0 = 30.00 m² (cum: 159.55)
    stations = [
        SidewalkStation(station_m=0.0, width_m=1.00),
        SidewalkStation(station_m=5.0, width_m=1.20),
        SidewalkStation(station_m=10.0, width_m=2.00),
        SidewalkStation(station_m=15.0, width_m=1.50),
        SidewalkStation(station_m=20.0, width_m=1.80),
        SidewalkStation(station_m=32.5, width_m=1.80),
        SidewalkStation(station_m=48.0, width_m=2.40),
        SidewalkStation(station_m=70.0, width_m=1.60),
        SidewalkStation(station_m=90.0, width_m=1.40),
    ]
    res = calculate_sidewalk(stations)

    assert res.calculation_basis == "TRAPEZOIDAL"
    assert res.geometry_provenance == GeometryProvenance.FIELD_MEASURED_GEOMETRY
    assert res.total_horizontal_length_m == pytest.approx(90.0)
    assert res.intervals[0].horizontal_area_m2 == pytest.approx(5.50)
    assert res.intervals[1].horizontal_area_m2 == pytest.approx(8.00)
    assert res.intervals[2].horizontal_area_m2 == pytest.approx(8.75)
    assert res.intervals[3].horizontal_area_m2 == pytest.approx(8.25)
    assert res.intervals[3].cumulative_horizontal_area_m2 == pytest.approx(30.50)
    assert res.gross_horizontal_area_m2 == pytest.approx(159.55)
    assert res.net_horizontal_area_m2 == pytest.approx(159.55)


def test_sudden_width_step_setback_without_zero_division():
    """Engineers can insert two stations at the exact same chainage for a perpendicular setback."""
    stations = [
        SidewalkStation(station_m=0.0, width_m=1.50),
        SidewalkStation(station_m=10.0, width_m=1.50),
        SidewalkStation(station_m=10.0, width_m=2.50, boundary_change_reason="BUILDING_SETBACK"),
        SidewalkStation(station_m=20.0, width_m=2.50),
    ]
    res = calculate_sidewalk(stations)
    # 10 * 1.5 + 0 + 10 * 2.5 = 40.0 m²
    assert res.gross_horizontal_area_m2 == pytest.approx(40.0)
    assert res.intervals[1].length_m == 0.0
    assert res.intervals[1].horizontal_area_m2 == 0.0


def test_curved_sidewalk_annular_exact_area():
    """Quarter-circle sidewalk with inner radius R=10 m, constant width W=2 m -> pi/4 * (12^2 - 10^2)."""
    r_inner = 10.0
    width = 2.0
    arc_len = (math.pi / 2.0) * r_inner
    expected_area = (math.pi / 4.0) * ((r_inner + width) ** 2 - r_inner ** 2)

    stations = [
        SidewalkStation(station_m=0.0, width_m=width, curve_radius_m=r_inner),
        SidewalkStation(station_m=arc_len, width_m=width),
    ]
    res = calculate_sidewalk(stations)
    assert res.intervals[0].is_curved is True
    assert res.gross_horizontal_area_m2 == pytest.approx(expected_area, rel=1e-4)


def test_exclusions_approved_vs_pending_ai_never_silently_deducted():
    """Unapproved AI-suggested exclusions MUST NOT be deducted silently."""
    stations = [
        SidewalkStation(station_m=0.0, width_m=2.0),
        SidewalkStation(station_m=10.0, width_m=2.0),
    ]
    exclusions = [
        ExclusionZone(
            label="Manhole MH-01",
            category="MANHOLE",
            shape_type="CIRCLE",
            radius_m=0.4,  # pi * 0.16 = 0.502655 m²
            engineer_approved=True,
        ),
        ExclusionZone(
            label="AI Tree Pit Draft",
            category="TREE_PIT",
            shape_type="RECTANGLE",
            length_m=1.2,
            width_m=1.2,  # 1.44 m²
            is_ai_suggested=True,
            engineer_approved=False,
        ),
    ]
    res = calculate_sidewalk(stations, exclusions)
    assert res.gross_horizontal_area_m2 == pytest.approx(20.0)
    assert res.approved_exclusion_area_m2 == pytest.approx(math.pi * 0.16, rel=1e-4)
    assert res.pending_ai_exclusion_area_m2 == pytest.approx(1.44)
    assert res.net_horizontal_area_m2 == pytest.approx(20.0 - math.pi * 0.16, rel=1e-4)
    assert any("pending engineer approval" in w for w in res.warnings)


def test_polygon_mode_when_surveyed_coordinates_exist():
    """When RTK FIX boundary coordinates (p1, p2) exist, engine computes POLYGON_2D and marks SURVEYED_GEOMETRY."""
    stations = [
        SidewalkStation(
            station_m=0.0,
            width_m=2.0,
            method=MeasurementMethod.GNSS_RTK_FIX,
            gnss_fix_quality=GnssFixQuality.RTK_FIX,
            p1=Point3D(x=0.0, y=0.0, z=0.0),
            p2=Point3D(x=0.0, y=2.0, z=0.0),
        ),
        SidewalkStation(
            station_m=10.0,
            width_m=3.0,
            method=MeasurementMethod.GNSS_RTK_FIX,
            gnss_fix_quality=GnssFixQuality.RTK_FIX,
            p1=Point3D(x=10.0, y=0.0, z=0.0),
            p2=Point3D(x=10.0, y=3.0, z=0.0),
        ),
    ]
    res = calculate_sidewalk(stations)
    assert res.calculation_basis == "POLYGON_2D"
    assert res.geometry_provenance == GeometryProvenance.SURVEYED_GEOMETRY
    assert res.polygon_area_m2 == pytest.approx(25.0)
    assert res.polygon_vs_trapezoid_delta_pct == pytest.approx(0.0)


def test_3d_surface_area_exceeds_horizontal_area_on_slope():
    """Sloped sidewalk with longitudinal grade and cross-slope produces actual 3D surface > horizontal projected area."""
    stations = [
        SidewalkStation(station_m=0.0, width_m=2.0, elevation_m=0.0, cross_slope_pct=2.0),
        SidewalkStation(station_m=10.0, width_m=2.0, elevation_m=2.0, cross_slope_pct=2.0),
    ]
    res = calculate_sidewalk(stations)
    assert res.gross_horizontal_area_m2 == pytest.approx(20.0)
    # 3D slope length = sqrt(10^2 + 2^2) = 10.198039; cross slope factor = sqrt(1 + 0.02^2) = 1.0002
    expected_3d = 2.0 * math.hypot(10.0, 2.0) * math.sqrt(1.0 + 0.02 ** 2)
    assert res.gross_surface_3d_area_m2 == pytest.approx(expected_3d, rel=1e-4)
    assert res.gross_surface_3d_area_m2 > res.gross_horizontal_area_m2


def test_tracking_loss_raises_error():
    stations = [
        SidewalkStation(station_m=0.0, width_m=1.5, method=MeasurementMethod.ARCORE_RAW_DEPTH, tracking_state=TrackingState.TRACKING),
        SidewalkStation(station_m=5.0, width_m=1.5, method=MeasurementMethod.ARCORE_RAW_DEPTH, tracking_state=TrackingState.LOST),
    ]
    with pytest.raises(TrackingInvalidError):
        calculate_sidewalk(stations)


def test_multi_segment_sidewalk():
    stations = [
        SidewalkStation(segment_index=1, station_m=0.0, width_m=1.5),
        SidewalkStation(segment_index=1, station_m=10.0, width_m=1.5),
        SidewalkStation(segment_index=2, station_m=15.0, width_m=2.0),
        SidewalkStation(segment_index=2, station_m=25.0, width_m=2.0),
    ]
    res = calculate_sidewalk(stations)
    assert res.segment_count == 2
    assert res.total_horizontal_length_m == pytest.approx(20.0)
    assert res.gross_horizontal_area_m2 == pytest.approx(35.0)
