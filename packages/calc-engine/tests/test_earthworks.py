"""Unit tests for earthworks cross-sections and cut/fill volume calculations."""

import pytest

from sumer_calc import (
    CrossSectionPoint,
    CrossSectionStation,
    average_end_area_volume,
    calculate_cross_section_cut_fill,
    calculate_earthworks_corridor,
    prismoidal_volume,
)


def test_cross_section_with_cut_fill_zero_crossing():
    """Verify exact linear interpolation where existing ground crosses design elevation."""
    # From offset 0 to 10: delta goes linearly from +2.0 (cut) to -2.0 (fill).
    # Zero crossing is at offset 5.0 -> Cut triangle = 0.5*2*5 = 5 m², Fill triangle = 0.5*2*5 = 5 m²
    sec = CrossSectionStation(
        station_m=0.0,
        points=[
            CrossSectionPoint(offset_m=0.0, existing_elev_m=12.0, design_elev_m=10.0),
            CrossSectionPoint(offset_m=10.0, existing_elev_m=8.0, design_elev_m=10.0),
        ],
    )
    res = calculate_cross_section_cut_fill(sec)
    assert res.cut_area_m2 == pytest.approx(5.0)
    assert res.fill_area_m2 == pytest.approx(5.0)
    assert res.net_area_m2 == pytest.approx(0.0)


def test_average_end_area_vs_prismoidal_corridor():
    # Pure cut trench: 10 m wide, depth 1 m at 0+000 (A=10), 2 m at 0+010 (A=20), 3 m at 0+020 (A=30)
    s0 = CrossSectionStation(
        station_m=0.0,
        points=[
            CrossSectionPoint(offset_m=0.0, existing_elev_m=11.0, design_elev_m=10.0),
            CrossSectionPoint(offset_m=10.0, existing_elev_m=11.0, design_elev_m=10.0),
        ],
    )
    s1 = CrossSectionStation(
        station_m=10.0,
        points=[
            CrossSectionPoint(offset_m=0.0, existing_elev_m=12.0, design_elev_m=10.0),
            CrossSectionPoint(offset_m=10.0, existing_elev_m=12.0, design_elev_m=10.0),
        ],
    )
    s2 = CrossSectionStation(
        station_m=20.0,
        points=[
            CrossSectionPoint(offset_m=0.0, existing_elev_m=13.0, design_elev_m=10.0),
            CrossSectionPoint(offset_m=10.0, existing_elev_m=13.0, design_elev_m=10.0),
        ],
    )
    aea = calculate_earthworks_corridor([s0, s1, s2], method="AVERAGE_END_AREA")
    prism = calculate_earthworks_corridor([s0, s1, s2], method="PRISMOIDAL")

    assert aea.total_cut_volume_m3 == pytest.approx(400.0)
    assert prism.total_cut_volume_m3 == pytest.approx(400.0)
    assert average_end_area_volume(10.0, 20.0, 10.0) == pytest.approx(150.0)
    # Frustum check: A1=0, Am=25, A2=100, L=10 -> Prismoidal exact = (10/6)*(0+100+100) = 333.3333
    assert prismoidal_volume(0.0, 25.0, 100.0, 10.0) == pytest.approx(333.333333, rel=1e-5)
