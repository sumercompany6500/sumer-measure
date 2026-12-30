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


from pydantic import BaseModel
from sumer_calc import (
    Point3D,
    adjust_traverse_bowditch,
    correct_linear_chainage_drift,
    estimate_object_dimensions_3d,
    fit_plane_and_classify_3d,
    parse_bosch_glm_measurement,
    parse_nmea_gga,
    parse_nmea_gst,
)


class LoopClosureRequest(BaseModel):
    points: list[Point2D]
    max_misclosure_pct: float = 1.0


class DriftCorrectionRequest(BaseModel):
    raw_stations_m: list[float]
    reference_total_length_m: float


class NmeaParseRequest(BaseModel):
    gga_sentence: str
    gst_sentence: str | None = None


class LaserParseRequest(BaseModel):
    slope_distance_m: float
    inclination_deg: float = 0.0


class Object3DRequest(BaseModel):
    label: str
    length_m: float
    width_m: float
    height_m: float


@router.post("/calc/surface-classify")
def calc_surface_classify_endpoint(points: list[Point3D]) -> dict:
    try:
        return fit_plane_and_classify_3d(points).model_dump()
    except SumerCalcError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc


@router.post("/calc/object-3d")
def calc_object_3d_endpoint(payload: Object3DRequest) -> dict:
    try:
        return estimate_object_dimensions_3d(
            payload.label, payload.length_m, payload.width_m, payload.height_m
        ).model_dump()
    except SumerCalcError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc


@router.post("/calc/loop-closure")
def calc_loop_closure_endpoint(payload: LoopClosureRequest) -> dict:
    try:
        return adjust_traverse_bowditch(payload.points, max_misclosure_pct=payload.max_misclosure_pct).model_dump()
    except SumerCalcError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc


@router.post("/calc/drift-correction")
def calc_drift_correction_endpoint(payload: DriftCorrectionRequest) -> dict:
    try:
        return correct_linear_chainage_drift(payload.raw_stations_m, payload.reference_total_length_m).model_dump()
    except SumerCalcError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc


@router.post("/calc/nmea-parse")
def calc_nmea_parse_endpoint(payload: NmeaParseRequest) -> dict:
    try:
        gga = parse_nmea_gga(payload.gga_sentence).model_dump()
        gst = parse_nmea_gst(payload.gst_sentence).model_dump() if payload.gst_sentence else None
        return {"gga": gga, "gst": gst}
    except SumerCalcError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc


@router.post("/calc/laser-project")
def calc_laser_project_endpoint(payload: LaserParseRequest) -> dict:
    try:
        return parse_bosch_glm_measurement(payload.slope_distance_m, payload.inclination_deg).model_dump()
    except SumerCalcError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc

