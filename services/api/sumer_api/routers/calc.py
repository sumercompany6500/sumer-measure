"""Stateless deterministic engineering calculation & BOQ catalog router."""

from __future__ import annotations

from fastapi import APIRouter, HTTPException

from sumer_calc import (
    CrossSectionStation,
    DeviceCapabilities,
    Point2D,
    SumerCalcError,
    calculate_earthworks_corridor,
    calculate_sidewalk,
    classify_device_capability_tier,
    geodesic_polygon_area,
    list_work_item_catalog,
    polygon_area_with_holes,
)

from ..schemas import GeodesicPolygonRequest, SidewalkCalcRequest

router = APIRouter(prefix="/api", tags=["calculations"])


@router.get("/boq/catalog")
def get_boq_catalog() -> dict:
    """Return all 20 configurable construction quantity surveying work-item modules."""
    items = [item.model_dump() for item in list_work_item_catalog()]
    return {"count": len(items), "items": items}


@router.post("/calc/sidewalk")
def calc_sidewalk_endpoint(payload: SidewalkCalcRequest) -> dict:
    try:
        res = calculate_sidewalk(
            payload.stations,
            payload.exclusions,
            prefer_polygon_when_available=payload.prefer_polygon_when_available,
        )
        return res.model_dump()
    except SumerCalcError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc


@router.post("/calc/polygon")
def calc_polygon_endpoint(outer_ring: list[Point2D], holes: list[list[Point2D]] | None = None) -> dict:
    try:
        return polygon_area_with_holes(outer_ring, holes or [])
    except SumerCalcError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc


@router.post("/calc/earthworks")
def calc_earthworks_endpoint(
    sections: list[CrossSectionStation],
    method: str = "AVERAGE_END_AREA",
) -> dict:
    try:
        res = calculate_earthworks_corridor(sections, method=method)  # type: ignore[arg-type]
        return res.model_dump()
    except SumerCalcError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc


@router.post("/calc/geodesic")
def calc_geodesic_endpoint(payload: GeodesicPolygonRequest) -> dict:
    try:
        return geodesic_polygon_area(payload.outer_ring, payload.holes, target_epsg=payload.target_epsg)
    except SumerCalcError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc


@router.post("/calc/device-tier")
def calc_device_tier_endpoint(payload: DeviceCapabilities) -> dict:
    return classify_device_capability_tier(payload)
