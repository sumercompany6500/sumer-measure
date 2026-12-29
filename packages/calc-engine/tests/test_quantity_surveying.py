"""Unit tests for all 20 Construction Quantity Surveying (BOQ) modules."""

import pytest

from sumer_calc import WORK_ITEM_CATALOG, calculate_work_item_quantity, list_work_item_catalog


def test_all_20_work_item_modules_registered():
    expected_codes = {
        "INTERLOCK_PAVEMENT",
        "SIDEWALKS",
        "CURBSTONES",
        "ASPHALT",
        "ROAD_SUBBASE",
        "BASE_COURSE",
        "EARTHWORKS",
        "EXCAVATION",
        "BACKFILLING",
        "CONCRETE",
        "MANHOLES",
        "SEWAGE_NETWORKS",
        "STORMWATER_NETWORKS",
        "WATER_NETWORKS",
        "BUILDINGS",
        "WALLS",
        "FLOORS",
        "PLASTERING",
        "PAINTING",
        "TILING",
    }
    assert set(WORK_ITEM_CATALOG.keys()) == expected_codes
    assert len(list_work_item_catalog()) == 20


def test_interlock_pavement_with_deduction_and_waste():
    res = calculate_work_item_quantity(
        "INTERLOCK_PAVEMENT",
        gross_area_m2=159.55,
        deduction_area_m2=3.55,
        waste_pct=3.0,
        unit_rate=22.5,
    )
    # Net before waste = 156.0; +3% = 160.68 m²; cost = 160.68 * 22.5 = 3615.30
    assert res.gross_quantity == pytest.approx(159.55)
    assert res.deduction_quantity == pytest.approx(3.55)
    assert res.net_quantity == pytest.approx(160.68)
    assert res.total_cost == pytest.approx(3615.3)


def test_road_subbase_volume_and_asphalt_tonnage():
    sub = calculate_work_item_quantity("ROAD_SUBBASE", gross_area_m2=500.0, thickness_m=0.20, waste_pct=0.0)
    assert sub.unit == "m3"
    assert sub.net_quantity == pytest.approx(100.0)

    asphalt_tons = calculate_work_item_quantity(
        "ASPHALT",
        gross_area_m2=1000.0,
        thickness_m=0.05,
        density_t_per_m3=2.35,
        unit_override="ton",
        waste_pct=0.0,
    )
    assert asphalt_tons.unit == "ton"
    assert asphalt_tons.net_quantity == pytest.approx(117.5)


def test_wall_plastering_openings_deduction_and_backfill_displacement():
    wall = calculate_work_item_quantity("PLASTERING", length_m=12.0, height_m=3.0, deduction_area_m2=4.5, waste_pct=0.0)
    assert wall.net_quantity == pytest.approx(31.5)

    backfill = calculate_work_item_quantity("BACKFILLING", volume_m3=45.0, displacement_volume_m3=6.5, waste_pct=0.0)
    assert backfill.net_quantity == pytest.approx(38.5)
