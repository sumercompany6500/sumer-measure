"""Geospatial coordinate transformation & ellipsoidal area engine.

CRITICAL ENGINEERING INVARIANT:
NEVER calculate engineering lengths or areas directly using latitude and longitude as Cartesian coordinates.
All WGS84 geographic coordinates are projected to an appropriate metric UTM / local engineering CRS
via PROJ (pyproj) and/or evaluated on the WGS84 reference ellipsoid via pyproj.Geod.
"""

from __future__ import annotations

import math
from typing import Sequence

from pyproj import CRS, Geod, Transformer

from .exceptions import CoordinateSystemError, GeometryValidationError
from .geometry import polygon_area_with_holes, polygon_perimeter_2d
from .models import GeoPoint, Point2D, Point3D

_WGS84_GEOD = Geod(ellps="WGS84")


def recommend_utm_epsg(latitude: float, longitude: float) -> int:
    """Return the exact WGS84 UTM EPSG code for a given (lat, lon).

    Examples:
    - Baghdad, Iraq (33.3152 N, 44.3661 E) -> EPSG:32638 (UTM Zone 38N)
    - Basra, Iraq (30.5085 N, 47.7804 E) -> EPSG:32638 (UTM Zone 38N)
    - Erbil, Iraq (36.1911 N, 44.0092 E) -> EPSG:32638 (UTM Zone 38N)
    - Anbar West, Iraq (33.4 N, 40.5 E) -> EPSG:32637 (UTM Zone 37N)
    """
    if not (-80.0 <= latitude <= 84.0):
        raise CoordinateSystemError(
            f"Latitude {latitude} is outside standard UTM bounds (-80..84). Use UPS polar projection."
        )
    if not (-180.0 <= longitude <= 180.0):
        raise CoordinateSystemError(f"Longitude {longitude} is out of valid range (-180..180).")
    zone = int(math.floor((longitude + 180.0) / 6.0)) % 60 + 1
    return (32600 + zone) if latitude >= 0 else (32700 + zone)


def validate_projected_crs(epsg_code: int) -> CRS:
    """Verify that an EPSG code corresponds to a projected metric coordinate system (not geographic degrees)."""
    try:
        crs = CRS.from_epsg(epsg_code)
    except Exception as exc:
        raise CoordinateSystemError(f"Invalid EPSG code: {epsg_code}") from exc

    if crs.is_geographic:
        raise CoordinateSystemError(
            f"EPSG:{epsg_code} ({crs.name}) is a geographic degree CRS. "
            "Do NOT compute engineering areas in lat/lon; project to a metric UTM or local CRS."
        )
    return crs


def wgs84_to_projected(points: Sequence[GeoPoint], target_epsg: int | None = None) -> tuple[int, list[Point3D]]:
    """Transform WGS84 GeoPoints to metric projected (Easting, Northing, Elevation) coordinates."""
    if not points:
        raise GeometryValidationError("At least 1 geographic point is required for transformation.")

    if target_epsg is None:
        avg_lat = sum(p.latitude for p in points) / len(points)
        avg_lon = sum(p.longitude for p in points) / len(points)
        target_epsg = recommend_utm_epsg(avg_lat, avg_lon)

    target_crs = validate_projected_crs(target_epsg)
    transformer = Transformer.from_crs(CRS.from_epsg(4326), target_crs, always_xy=True)

    projected: list[Point3D] = []
    for p in points:
        easting, northing = transformer.transform(p.longitude, p.latitude)
        projected.append(Point3D(x=easting, y=northing, z=p.elevation_m))
    return target_epsg, projected


def projected_to_wgs84(points: Sequence[Point3D], source_epsg: int) -> list[GeoPoint]:
    """Transform projected metric (Easting, Northing, Elevation) coordinates back to WGS84."""
    source_crs = validate_projected_crs(source_epsg)
    transformer = Transformer.from_crs(source_crs, CRS.from_epsg(4326), always_xy=True)
    result: list[GeoPoint] = []
    for p in points:
        lon, lat = transformer.transform(p.x, p.y)
        result.append(GeoPoint(latitude=lat, longitude=lon, elevation_m=p.z))
    return result


def projected_to_local_engineering(
    points: Sequence[Point3D],
    origin_easting: float,
    origin_northing: float,
    rotation_deg: float = 0.0,
) -> list[Point3D]:
    """Convert projected UTM coordinates to a local site engineering coordinate system (shift + rotation)."""
    rad = math.radians(rotation_deg)
    cos_r = math.cos(rad)
    sin_r = math.sin(rad)
    local_pts: list[Point3D] = []
    for p in points:
        dx = p.x - origin_easting
        dy = p.y - origin_northing
        lx = dx * cos_r + dy * sin_r
        ly = -dx * sin_r + dy * cos_r
        local_pts.append(Point3D(x=round(lx, 6), y=round(ly, 6), z=p.z))
    return local_pts


def geodesic_distance_m(p1: GeoPoint, p2: GeoPoint) -> float:
    """Exact WGS84 ellipsoidal geodesic distance between two geographic points in meters."""
    _, _, dist = _WGS84_GEOD.inv(p1.longitude, p1.latitude, p2.longitude, p2.latitude)
    return float(dist)


def geodesic_polygon_area(
    outer_ring: Sequence[GeoPoint],
    holes: Sequence[Sequence[GeoPoint]] = (),
    *,
    target_epsg: int | None = None,
) -> dict[str, object]:
    """Compute both WGS84 ellipsoidal geodesic area and projected UTM planar area.

    Never treats latitude/longitude as planar Cartesian coordinates.
    """
    if len(outer_ring) < 3:
        raise GeometryValidationError("Geospatial polygon requires at least 3 WGS84 vertices.")

    # 1. Exact WGS84 ellipsoidal area
    lons = [p.longitude for p in outer_ring]
    lats = [p.latitude for p in outer_ring]
    outer_geod_area_signed, outer_geod_perim = _WGS84_GEOD.polygon_area_perimeter(lons, lats)
    geod_gross = abs(float(outer_geod_area_signed))

    geod_holes = 0.0
    for h in holes:
        if len(h) < 3:
            raise GeometryValidationError("Geospatial hole requires at least 3 WGS84 vertices.")
        hlons = [p.longitude for p in h]
        hlats = [p.latitude for p in h]
        h_area_signed, _ = _WGS84_GEOD.polygon_area_perimeter(hlons, hlats)
        geod_holes += abs(float(h_area_signed))

    geod_net = max(0.0, geod_gross - geod_holes)

    # 2. Projected UTM planar verification
    used_epsg, proj_outer_3d = wgs84_to_projected(outer_ring, target_epsg=target_epsg)
    proj_outer_2d = [Point2D(x=p.x, y=p.y) for p in proj_outer_3d]
    proj_holes_2d: list[list[Point2D]] = []
    for h in holes:
        _, ph_3d = wgs84_to_projected(h, target_epsg=used_epsg)
        proj_holes_2d.append([Point2D(x=p.x, y=p.y) for p in ph_3d])

    proj_stats = polygon_area_with_holes(proj_outer_2d, proj_holes_2d)

    distortion_pct = (
        abs(proj_stats["net_area_m2"] - geod_net) / geod_net * 100.0 if geod_net > 1e-9 else 0.0
    )

    return {
        "projected_crs_epsg": used_epsg,
        "ellipsoidal_gross_area_m2": round(geod_gross, 4),
        "ellipsoidal_holes_area_m2": round(geod_holes, 4),
        "ellipsoidal_net_area_m2": round(geod_net, 4),
        "ellipsoidal_perimeter_m": round(abs(float(outer_geod_perim)), 4),
        "projected_net_area_m2": round(proj_stats["net_area_m2"], 4),
        "projected_perimeter_m": round(polygon_perimeter_2d(proj_outer_2d), 4),
        "projection_scale_distortion_pct": round(distortion_pct, 5),
    }
