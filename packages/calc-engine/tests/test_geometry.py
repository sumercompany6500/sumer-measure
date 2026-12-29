"""Unit tests for 2D/3D geometry calculations."""

import math
import pytest

from sumer_calc import (
    GeometryValidationError,
    Point2D,
    Point3D,
    angle_between_points_3d,
    approximate_circular_arc,
    polygon_area_with_holes,
    polyline_length_2d,
    polyline_length_3d,
    shoelace_area,
    surface_vs_projected_area_3d,
)


def test_shoelace_rectangle_and_orientation_invariance():
    ccw = [Point2D(x=0, y=0), Point2D(x=10, y=0), Point2D(x=10, y=4), Point2D(x=0, y=4)]
    cw = list(reversed(ccw))
    assert shoelace_area(ccw) == pytest.approx(40.0)
    assert shoelace_area(cw) == pytest.approx(40.0)


def test_self_intersecting_bowtie_rejected():
    bowtie = [Point2D(x=0, y=0), Point2D(x=10, y=10), Point2D(x=10, y=0), Point2D(x=0, y=10)]
    with pytest.raises(GeometryValidationError):
        shoelace_area(bowtie, validate_simple=True)


def test_polygon_with_overlapping_holes_not_double_deducted():
    outer = [Point2D(x=0, y=0), Point2D(x=10, y=0), Point2D(x=10, y=10), Point2D(x=0, y=10)]
    # Two 2x2 holes overlapping by 1x2 -> union area is 4 + 4 - 2 = 6 m²
    hole1 = [Point2D(x=2, y=2), Point2D(x=4, y=2), Point2D(x=4, y=4), Point2D(x=2, y=4)]
    hole2 = [Point2D(x=3, y=2), Point2D(x=5, y=2), Point2D(x=5, y=4), Point2D(x=3, y=4)]
    res = polygon_area_with_holes(outer, [hole1, hole2])
    assert res["gross_area_m2"] == pytest.approx(100.0)
    assert res["holes_area_m2"] == pytest.approx(6.0)
    assert res["net_area_m2"] == pytest.approx(94.0)


def test_3d_inclined_plane_45_degrees():
    """10 m x 10 m horizontal projection sloped at 45 deg has actual 3D area = 100 * sqrt(2)."""
    verts = [
        Point3D(x=0, y=0, z=0),
        Point3D(x=10, y=0, z=10),
        Point3D(x=10, y=10, z=10),
        Point3D(x=0, y=10, z=0),
    ]
    res = surface_vs_projected_area_3d(verts)
    assert res["horizontal_projected_area_m2"] == pytest.approx(100.0)
    assert res["actual_3d_surface_area_m2"] == pytest.approx(100.0 * math.sqrt(2.0), rel=1e-5)
    assert res["equivalent_slope_deg"] == pytest.approx(45.0, abs=1e-3)


def test_angle_and_polylines():
    assert angle_between_points_3d(Point3D(x=1, y=0, z=0), Point3D(x=0, y=0, z=0), Point3D(x=0, y=1, z=0)) == pytest.approx(90.0)
    assert polyline_length_2d([Point2D(x=0, y=0), Point2D(x=3, y=4)]) == pytest.approx(5.0)
    assert polyline_length_3d([Point3D(x=0, y=0, z=0), Point3D(x=2, y=3, z=6)]) == pytest.approx(7.0)


def test_circular_arc_approximation_semicircle():
    # Semicircle of radius 5 centered at (0, 0) passing through (5,0), (0,5), (-5,0)
    arc = approximate_circular_arc(Point2D(x=5, y=0), Point2D(x=0, y=5), Point2D(x=-5, y=0), max_sagitta_m=0.005)
    assert arc["is_collinear"] is False
    assert arc["radius_m"] == pytest.approx(5.0, rel=1e-4)
    assert arc["arc_length_m"] == pytest.approx(5.0 * math.pi, rel=1e-4)
    assert arc["central_angle_deg"] == pytest.approx(180.0, abs=1e-3)
