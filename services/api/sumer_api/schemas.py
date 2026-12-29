"""Pydantic request and response schemas for Sumer Measure REST API."""

from __future__ import annotations

from typing import Any, Literal

from pydantic import BaseModel, Field

from sumer_calc import (
    AccuracyClass,
    CalibrationCheckInput,
    DeviceCapabilities,
    ExclusionZone,
    GeoPoint,
    GnssFixQuality,
    MeasurementMethod,
    Point2D,
    SidewalkStation,
    TrackingState,
)


class CompanyCreate(BaseModel):
    code: str = Field(..., min_length=2, max_length=64)
    name_ar: str
    name_en: str
    default_lang: Literal["ar", "en"] = "ar"
    default_crs_epsg: int = 32638


class ProjectCreate(BaseModel):
    company_id: str
    code: str
    name_ar: str
    name_en: str
    client_name: str | None = None
    location_text: str | None = None
    crs_epsg: int = 32638
    tolerance_linear_pct: float = Field(default=1.5, gt=0.0, le=20.0)
    tolerance_area_pct: float = Field(default=2.0, gt=0.0, le=25.0)
    tolerance_max_drift_m: float = Field(default=0.15, gt=0.0)


class DistrictCreate(BaseModel):
    project_id: str
    code: str
    name_ar: str
    name_en: str


class StreetCreate(BaseModel):
    district_id: str
    code: str
    name_ar: str
    name_en: str
    design_length_m: float | None = Field(default=None, ge=0.0)


class StreetSideCreate(BaseModel):
    street_id: str
    side_type: Literal["RIGHT", "LEFT", "MEDIAN", "FULL_WIDTH", "CUSTOM"] = "RIGHT"
    label_ar: str
    label_en: str


class SessionCreate(BaseModel):
    street_side_id: str
    engineer_name: str
    session_code: str
    title_ar: str
    title_en: str
    session_type: str = "LINEAR_SIDEWALK"
    primary_method: MeasurementMethod = MeasurementMethod.MANUAL_TAPE
    crs_epsg: int = 32638
    start_point_label: str | None = None
    start_lat: float | None = None
    start_lon: float | None = None
    device_model: str = "Manual Engineering Entry"
    notes: str | None = None
    client_mutation_id: str | None = None


class StationPayload(BaseModel):
    segment_index: int = Field(default=1, ge=1)
    station_m: float = Field(..., ge=0.0)
    width_m: float = Field(..., ge=0.0)
    raw_width_m: float | None = None
    elevation_m: float = 0.0
    cross_slope_pct: float = 0.0
    curve_radius_m: float | None = None
    boundary_change_reason: str | None = None
    method: MeasurementMethod = MeasurementMethod.MANUAL_TAPE
    is_manual_override: bool = False
    p1_x: float | None = None
    p1_y: float | None = None
    p1_z: float | None = None
    p2_x: float | None = None
    p2_y: float | None = None
    p2_z: float | None = None
    latitude: float | None = None
    longitude: float | None = None
    gnss_fix_quality: GnssFixQuality | None = None
    uncertainty_m: float | None = None
    tracking_state: TrackingState = TrackingState.NOT_APPLICABLE
    notes: str | None = None


class StationsBulkUpdate(BaseModel):
    stations: list[StationPayload] = Field(..., min_length=2)
    author_name: str = "Site Engineer"
    change_summary: str = "Updated sidewalk station measurements"
    expected_server_version: int | None = None


class ExclusionCreate(BaseModel):
    label_ar: str
    label_en: str
    category: str = "MANHOLE"
    shape_type: Literal["RECTANGLE", "CIRCLE", "POLYGON", "DIRECT_AREA"]
    station_from_m: float | None = None
    station_to_m: float | None = None
    length_m: float | None = Field(default=None, ge=0.0)
    width_m: float | None = Field(default=None, ge=0.0)
    radius_m: float | None = Field(default=None, ge=0.0)
    polygon: list[Point2D] | None = None
    direct_area_m2: float | None = Field(default=None, ge=0.0)
    is_ai_suggested: bool = False
    engineer_approved: bool = True
    notes: str | None = None


class ExclusionApprovalUpdate(BaseModel):
    engineer_approved: bool
    actor_name: str = "Site Engineer"


class QuantityItemCreate(BaseModel):
    work_item_code: str
    description_ar: str | None = None
    description_en: str | None = None
    use_session_net_area: bool = True
    use_session_length: bool = True
    gross_area_m2: float | None = None
    deduction_area_m2: float | None = None
    length_m: float | None = None
    deduction_length_m: float = 0.0
    height_m: float = 0.0
    thickness_m: float | None = None
    width_m: float = 0.0
    volume_m3: float = 0.0
    displacement_volume_m3: float = 0.0
    count: float = 0.0
    waste_pct: float | None = None
    density_t_per_m3: float | None = None
    unit_override: str | None = None
    unit_rate: float | None = None
    specification_notes: str | None = None


class CalibrationCreate(BaseModel):
    reference_type: str = "KNOWN_DISTANCE"
    expected_value_m: float = Field(..., gt=0.0)
    measured_value_m: float = Field(..., gt=0.0)
    device_model: str | None = None


class ApprovalTransitionRequest(BaseModel):
    actor_name: str
    actor_role: Literal["FIELD_ENGINEER", "SURVEYOR", "QUANTITY_SURVEYOR", "SENIOR_APPROVER", "COMPANY_ADMIN"]
    new_status: Literal["DRAFT", "SUBMITTED", "UNDER_REVIEW", "REVISION_REQUESTED", "APPROVED", "REJECTED"]
    control_point_verified: bool = False
    comments: str | None = None


class SidewalkCalcRequest(BaseModel):
    stations: list[SidewalkStation]
    exclusions: list[ExclusionZone] = Field(default_factory=list)
    prefer_polygon_when_available: bool = True


class GeodesicPolygonRequest(BaseModel):
    outer_ring: list[GeoPoint]
    holes: list[list[GeoPoint]] = Field(default_factory=list)
    target_epsg: int | None = None


class OfflineSyncMutation(BaseModel):
    mutation_id: str
    entity_type: Literal["SESSION_STATIONS", "EXCLUSION", "CALIBRATION"]
    entity_id: str
    base_server_version: int = 0
    payload: dict[str, Any]


class OfflineSyncPushRequest(BaseModel):
    device_id: str
    mutations: list[OfflineSyncMutation]
