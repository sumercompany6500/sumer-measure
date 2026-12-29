"""Deterministic 2D/3D engineering geometry calculations.

All functions are pure, deterministic, and independent of UI or AI components.
"""

from __future__ import annotations

import math
from typing import Sequence

from shapely.geometry import Polygon as ShapelyPolygon

from .exceptions import GeometryValidationError
from .models import ExclusionZone, Point2D, Point3D


def distance_2d(p1: Point2D, p2: Point2D) -> float:
    """Euclidean distance between two 2D points in meters."""
    return math.hypot(p2.x - p1.x, p2.y - p1.y)


def distance_3d(p1: Point3D, p2: Point3D) -> float:
    """Euclidean distance between two 3D points in meters."""
    return math.sqrt((p2.x - p1.x) ** 2 + (p2.y - p1.y) ** 2 + (p2.z - p1.z) ** 2)


def polyline_length_2d(points: Sequence[Point2D]) -> float:
    """Compute horizontal 2D length of a polyline."""
    if len(points) < 2:
        raise GeometryValidationError("Polyline requires at least 2 points.")
    return sum(distance_2d(points[i], points[i + 1]) for i in range(len(points) - 1))


def polyline_length_3d(points: Sequence[Point3D]) -> float:
    """Compute actual 3D slope length of a 3D polyline."""
    if len(points) < 2:
        raise GeometryValidationError("3D polyline requires at least 2 points.")
    return sum(distance_3d(points[i], points[i + 1]) for i in range(len(points) - 1))


def shoelace_signed_area(points: Sequence[Point2D]) -> float:
    """Signed area of a simple 2D polygon using the Shoelace (Gauss) formula.

    Positive for counter-clockwise (CCW) orientation, negative for clockwise (CW).
    """
    if len(points) < 3:
        raise GeometryValidationError("Polygon requires at least 3 vertices.")
    n = len(points)
    accum = 0.0
    for i in range(n):
        p1 = points[i]
        p2 = points[(i + 1) % n]
        accum += p1.x * p2.y - p2.x * p1.y
    return 0.5 * accum


def shoelace_area(points: Sequence[Point2D], *, validate_simple: bool = True) -> float:
    """Unsigned area of a simple 2D polygon using the Shoelace formula.

    Raises GeometryValidationError if the polygon is self-intersecting when validate_simple=True.
    """
    if len(points) < 3:
        raise GeometryValidationError("Polygon requires at least 3 vertices.")
    if validate_simple:
        poly = ShapelyPolygon([(p.x, p.y) for p in points])
        if not poly.is_valid:
            raise GeometryValidationError("Polygon boundary is invalid or self-intersecting (e.g., bow-tie).")
    return abs(shoelace_signed_area(points))


def polygon_perimeter_2d(points: Sequence[Point2D]) -> float:
    """Closed perimeter of a 2D polygon."""
    if len(points) < 3:
        raise GeometryValidationError("Polygon perimeter requires at least 3 vertices.")
    n = len(points)
    return sum(distance_2d(points[i], points[(i + 1) % n]) for i in range(n))


def polygon_area_with_holes(
    outer_ring: Sequence[Point2D],
    holes: Sequence[Sequence[Point2D]] = (),
) -> dict[str, float]:
    """Compute gross, hole/exclusion, and net area of a 2D polygon with interior holes.

    Uses Shapely GEOS validation to detect self-intersections and overlapping holes accurately.
    """
    if len(outer_ring) < 3:
        raise GeometryValidationError("Outer polygon ring requires at least 3 vertices.")

    outer_poly = ShapelyPolygon([(p.x, p.y) for p in outer_ring])
    if not outer_poly.is_valid or outer_poly.area <= 0.0:
        raise GeometryValidationError("Outer polygon is invalid, self-intersecting, or degenerate.")

    gross_area = shoelace_area(outer_ring, validate_simple=False)
    if not holes:
        return {
            "gross_area_m2": round(gross_area, 6),
            "holes_area_m2": 0.0,
            "net_area_m2": round(gross_area, 6),
            "perimeter_m": round(polygon_perimeter_2d(outer_ring), 6),
        }

    hole_polys = []
    for idx, hole in enumerate(holes):
        if len(hole) < 3:
            raise GeometryValidationError(f"Hole #{idx + 1} requires at least 3 vertices.")
        hp = ShapelyPolygon([(p.x, p.y) for p in hole])
        if not hp.is_valid:
            raise GeometryValidationError(f"Hole #{idx + 1} is invalid or self-intersecting.")
        hole_polys.append(hp)

    # Subtract union of holes from outer polygon so overlapping holes are never double-deducted
    net_geom = outer_poly
    for hp in hole_polys:
        net_geom = net_geom.difference(hp)

    net_area = float(net_geom.area)
    effective_holes_area = max(0.0, gross_area - net_area)

    return {
        "gross_area_m2": round(gross_area, 6),
        "holes_area_m2": round(effective_holes_area, 6),
        "net_area_m2": round(net_area, 6),
        "perimeter_m": round(polygon_perimeter_2d(outer_ring), 6),
    }


def triangle_area_3d(a: Point3D, b: Point3D, c: Point3D) -> float:
    """Actual 3D surface area of triangle ABC using half the cross-product magnitude."""
    abx, aby, abz = b.x - a.x, b.y - a.y, b.z - a.z
    acx, acy, acz = c.x - a.x, c.y - a.y, c.z - a.z
    cx = aby * acz - abz * acy
    cy = abz * acx - abx * acz
    cz = abx * acy - aby * acx
    return 0.5 * math.sqrt(cx * cx + cy * cy + cz * cz)


def surface_vs_projected_area_3d(vertices: Sequence[Point3D]) -> dict[str, float]:
    """Compute horizontal projected 2D area and actual 3D surface area for a convex/star-shaped 3D polygon.

    Triangulates from vertex 0 (exact for planar sloped surfaces such as roofs, ramps, and walls
    projected onto XY). Also returns mean slope angle in degrees.
    """
    if len(vertices) < 3:
        raise GeometryValidationError("3D surface calculation requires at least 3 vertices.")

    pts_2d = [Point2D(x=p.x, y=p.y) for p in vertices]
    projected_area = shoelace_area(pts_2d, validate_simple=True)

    surface_area = 0.0
    anchor = vertices[0]
    for i in range(1, len(vertices) - 1):
        surface_area += triangle_area_3d(anchor, vertices[i], vertices[i + 1])

    if surface_area < projected_area:
        surface_area = projected_area

    cos_theta = min(1.0, projected_area / surface_area) if surface_area > 1e-12 else 1.0
    slope_deg = math.degrees(math.acos(cos_theta))

    return {
        "horizontal_projected_area_m2": round(projected_area, 6),
        "actual_3d_surface_area_m2": round(surface_area, 6),
        "equivalent_slope_deg": round(slope_deg, 4),
    }


def angle_between_points_3d(a: Point3D, vertex: Point3D, b: Point3D) -> float:
    """Return interior angle A-Vertex-B in degrees (0..180)."""
    v1 = (a.x - vertex.x, a.y - vertex.y, a.z - vertex.z)
    v2 = (b.x - vertex.x, b.y - vertex.y, b.z - vertex.z)
    n1 = math.sqrt(v1[0] ** 2 + v1[1] ** 2 + v1[2] ** 2)
    n2 = math.sqrt(v2[0] ** 2 + v2[1] ** 2 + v2[2] ** 2)
    if n1 < 1e-12 or n2 < 1e-12:
        raise GeometryValidationError("Cannot compute angle with coincident points.")
    cos_val = (v1[0] * v2[0] + v1[1] * v2[1] + v1[2] * v2[2]) / (n1 * n2)
    cos_val = max(-1.0, min(1.0, cos_val))
    return math.degrees(math.acos(cos_val))


def approximate_circular_arc(
    p1: Point2D,
    p2: Point2D,
    p3: Point2D,
    *,
    max_sagitta_m: float = 0.005,
) -> dict[str, object]:
    """Fit a circular arc through three 2D points (start, mid, end) and discretize within sagitta tolerance.

    Returns arc radius, exact arc length, central angle (deg), center, and discretized polyline points.
    Falls back to a straight line if points are collinear.
    """
    if max_sagitta_m <= 0.0:
        raise GeometryValidationError("max_sagitta_m must be > 0.")

    ax, ay = p1.x, p1.y
    bx, by = p2.x, p2.y
    cx, cy = p3.x, p3.y

    d = 2.0 * (ax * (by - cy) + bx * (cy - ay) + cx * (ay - by))
    if abs(d) < 1e-9:
        straight_len = distance_2d(p1, p2) + distance_2d(p2, p3)
        return {
            "is_collinear": True,
            "radius_m": None,
            "arc_length_m": round(straight_len, 6),
            "central_angle_deg": 0.0,
            "points": [p1, p2, p3],
        }

    a2 = ax * ax + ay * ay
    b2 = bx * bx + by * by
    c2 = cx * cx + cy * cy

    ux = (a2 * (by - cy) + b2 * (cy - ay) + c2 * (ay - by)) / d
    uy = (a2 * (cx - bx) + b2 * (ax - cx) + c2 * (bx - ax)) / d
    radius = math.hypot(ax - ux, ay - uy)

    ang1 = math.atan2(ay - uy, ax - ux)
    ang2 = math.atan2(by - uy, bx - ux)
    ang3 = math.atan2(cy - uy, cx - ux)

    # Normalize angular sweep from ang1 through ang2 to ang3
    def norm_ccw(start: float, end: float) -> float:
        delta = (end - start) % (2.0 * math.pi)
        return delta

    ccw_12 = norm_ccw(ang1, ang2)
    ccw_13 = norm_ccw(ang1, ang3)
    if ccw_12 < ccw_13:
        sweep = ccw_13  # CCW
    else:
        sweep = -(2.0 * math.pi - ccw_13)  # CW

    abs_sweep = abs(sweep)
    arc_length = radius * abs_sweep

    # Determine number of chord segments so sagitta s = R * (1 - cos(dtheta / 2)) <= max_sagitta_m
    if max_sagitta_m >= radius:
        steps = 4
    else:
        max_step_angle = 2.0 * math.acos(max(-1.0, min(1.0, 1.0 - max_sagitta_m / radius)))
        steps = max(4, math.ceil(abs_sweep / max(max_step_angle, 1e-6)))

    pts = [
        Point2D(
            x=ux + radius * math.cos(ang1 + sweep * (k / steps)),
            y=uy + radius * math.sin(ang1 + sweep * (k / steps)),
        )
        for k in range(steps + 1)
    ]

    return {
        "is_collinear": False,
        "center": Point2D(x=round(ux, 6), y=round(uy, 6)),
        "radius_m": round(radius, 6),
        "arc_length_m": round(arc_length, 6),
        "central_angle_deg": round(math.degrees(abs_sweep), 4),
        "segments_count": steps,
        "points": pts,
    }


def compute_exclusion_area(exclusion: ExclusionZone) -> float:
    """Deterministically evaluate the area (m²) of an exclusion zone."""
    if exclusion.shape_type == "RECTANGLE":
        if exclusion.length_m is None or exclusion.width_m is None:
            raise GeometryValidationError(
                f"Exclusion '{exclusion.label}' (RECTANGLE) requires length_m and width_m."
            )
        return exclusion.length_m * exclusion.width_m

    if exclusion.shape_type == "CIRCLE":
        if exclusion.radius_m is None:
            raise GeometryValidationError(
                f"Exclusion '{exclusion.label}' (CIRCLE) requires radius_m."
            )
        return math.pi * (exclusion.radius_m ** 2)

    if exclusion.shape_type == "POLYGON":
        if not exclusion.polygon or len(exclusion.polygon) < 3:
            raise GeometryValidationError(
                f"Exclusion '{exclusion.label}' (POLYGON) requires at least 3 vertices."
            )
        return shoelace_area(exclusion.polygon, validate_simple=True)

    if exclusion.shape_type == "DIRECT_AREA":
        if exclusion.direct_area_m2 is None:
            raise GeometryValidationError(
                f"Exclusion '{exclusion.label}' (DIRECT_AREA) requires direct_area_m2."
            )
        return exclusion.direct_area_m2

    raise GeometryValidationError(f"Unsupported exclusion shape_type: {exclusion.shape_type}")
