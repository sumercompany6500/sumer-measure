"""Unit tests for geospatial CRS projections and WGS84 ellipsoidal geodesic area."""

import pytest

from sumer_calc import (
    CoordinateSystemError,
    GeoPoint,
    Point3D,
    geodesic_distance_m,
    geodesic_polygon_area,
    projected_to_local_engineering,
    projected_to_wgs84,
    recommend_utm_epsg,
    validate_projected_crs,
    wgs84_to_projected,
)


def test_iraq_utm_zone_recommendations():
    # Baghdad, Basra, Erbil -> UTM 38N (EPSG:32638); Western Anbar -> UTM 37N (EPSG:32637)
    assert recommend_utm_epsg(33.3152, 44.3661) == 32638
    assert recommend_utm_epsg(30.5085, 47.7804) == 32638
    assert recommend_utm_epsg(36.1911, 44.0092) == 32638
    assert recommend_utm_epsg(33.4000, 40.5000) == 32637


def test_reject_geographic_crs_for_planar_engineering():
    with pytest.raises(CoordinateSystemError):
        validate_projected_crs(4326)


def test_wgs84_utm_roundtrip_and_geodesic_area_baghdad():
    """Create an exact 100m x 50m parcel in UTM 38N (Baghdad), project to WGS84, and verify geodesic area."""
    utm_pts = [
        Point3D(x=441000.0, y=3686000.0, z=34.0),
        Point3D(x=441100.0, y=3686000.0, z=34.0),
        Point3D(x=441100.0, y=3686050.0, z=34.0),
        Point3D(x=441000.0, y=3686050.0, z=34.0),
    ]
    wgs_pts = projected_to_wgs84(utm_pts, source_epsg=32638)
    used_epsg, back_utm = wgs84_to_projected(wgs_pts)
    assert used_epsg == 32638
    for orig, back in zip(utm_pts, back_utm):
        assert back.x == pytest.approx(orig.x, abs=1e-4)
        assert back.y == pytest.approx(orig.y, abs=1e-4)

    stats = geodesic_polygon_area(wgs_pts)
    assert stats["projected_crs_epsg"] == 32638
    assert stats["projected_net_area_m2"] == pytest.approx(5000.0, rel=1e-5)
    # Ellipsoidal area matches projected UTM within <0.1% scale factor
    assert stats["ellipsoidal_net_area_m2"] == pytest.approx(5000.0, rel=1e-3)
    assert stats["projection_scale_distortion_pct"] < 0.1

    dist = geodesic_distance_m(wgs_pts[0], wgs_pts[1])
    assert dist == pytest.approx(100.0, rel=1e-3)


def test_local_engineering_grid_transformation():
    utm = [Point3D(x=441010.0, y=3686000.0, z=34.5)]
    local = projected_to_local_engineering(utm, origin_easting=441000.0, origin_northing=3686000.0, rotation_deg=90.0)
    assert local[0].x == pytest.approx(0.0, abs=1e-6)
    assert local[0].y == pytest.approx(-10.0, abs=1e-6)
    assert local[0].z == pytest.approx(34.5)
