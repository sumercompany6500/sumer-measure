"""Immutable domain models and engineering enumerations for Sumer Measure."""

from __future__ import annotations

from enum import Enum
from typing import Any, Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator


class AccuracyClass(str, Enum):
    """Four-tier engineering measurement classification."""

    ESTIMATED = "ESTIMATED"
    FIELD_MEASURED = "FIELD_MEASURED"
    SURVEY_VERIFIED = "SURVEY_VERIFIED"
    ENGINEER_APPROVED = "ENGINEER_APPROVED"


class MeasurementMethod(str, Enum):
    MANUAL_TAPE = "MANUAL_TAPE"
    MANUAL_ENTRY = "MANUAL_ENTRY"
    BLUETOOTH_LASER = "BLUETOOTH_LASER"
    ARCORE_VIO = "ARCORE_VIO"
    ARCORE_RAW_DEPTH = "ARCORE_RAW_DEPTH"
    ARKIT_VIO = "ARKIT_VIO"
    ARKIT_LIDAR = "ARKIT_LIDAR"
    APPLE_ROOMPLAN = "APPLE_ROOMPLAN"
    GNSS_INTERNAL = "GNSS_INTERNAL"
    GNSS_RTK_FIX = "GNSS_RTK_FIX"
    GNSS_RTK_FLOAT = "GNSS_RTK_FLOAT"
    TOTAL_STATION_IMPORT = "TOTAL_STATION_IMPORT"
    AI_ASSISTED_REVIEWED = "AI_ASSISTED_REVIEWED"
    PHOTOGRAMMETRY_SFM = "PHOTOGRAMMETRY_SFM"


class TrackingState(str, Enum):
    NOT_APPLICABLE = "N/A"
    TRACKING = "TRACKING"
    LIMITED = "LIMITED"
    PAUSED = "PAUSED"
    LOST = "LOST"


class GnssFixQuality(str, Enum):
    NONE = "NONE"
    SINGLE = "SINGLE"
    DGPS = "DGPS"
    RTK_FLOAT = "FLOAT"
    RTK_FIX = "FIX"


class GeometryProvenance(str, Enum):
    """Explicit distinction between estimated geometry and surveyed geometry."""

    ESTIMATED_GEOMETRY = "ESTIMATED_GEOMETRY"
    FIELD_MEASURED_GEOMETRY = "FIELD_MEASURED_GEOMETRY"
    SURVEYED_GEOMETRY = "SURVEYED_GEOMETRY"


class Point2D(BaseModel):
    model_config = ConfigDict(frozen=True)

    x: float
    y: float


class Point3D(BaseModel):
    model_config = ConfigDict(frozen=True)

    x: float
    y: float
    z: float = 0.0


class GeoPoint(BaseModel):
    """WGS84 geographic point (latitude/longitude in decimal degrees, ellipsoidal height in meters)."""

    model_config = ConfigDict(frozen=True)

    latitude: float = Field(..., ge=-90.0, le=90.0)
    longitude: float = Field(..., ge=-180.0, le=180.0)
    elevation_m: float = 0.0


class SidewalkStation(BaseModel):
    """A single variable-spacing linear sidewalk measurement station."""

    model_config = ConfigDict(frozen=True)

    station_m: float = Field(..., ge=0.0, description="Cumulative linear chainage in meters (e.g., 15.0 for 0+015).")
    width_m: float = Field(..., ge=0.0, description="Measured sidewalk width at this station in meters.")
    segment_index: int = Field(default=1, ge=1, description="Logical continuous sidewalk segment index.")
    elevation_m: float = Field(default=0.0, description="Elevation in meters for 3D slope surface calculation.")
    cross_slope_pct: float = Field(default=0.0, ge=-50.0, le=50.0, description="Transverse cross slope in percent.")
    curve_radius_m: float | None = Field(
        default=None,
        description="Optional horizontal curve inner-edge radius (m) from this station to the next. Positive=convex/outward, negative=concave.",
    )
    boundary_change_reason: str | None = None
    method: MeasurementMethod = MeasurementMethod.MANUAL_TAPE
    is_manual_override: bool = False
    raw_width_m: float | None = None
    # Optional surveyed/local 2D/3D edge pair (p1 = inner/curb edge, p2 = outer/wall edge)
    p1: Point3D | None = None
    p2: Point3D | None = None
    uncertainty_m: float | None = Field(default=None, ge=0.0)
    tracking_state: TrackingState = TrackingState.NOT_APPLICABLE
    gnss_fix_quality: GnssFixQuality | None = None
    notes: str | None = None

    @field_validator("curve_radius_m")
    @classmethod
    def validate_radius(cls, v: float | None) -> float | None:
        if v is not None and abs(v) < 0.5:
            raise ValueError("curve_radius_m magnitude must be >= 0.5 m when specified.")
        return v


class ExclusionZone(BaseModel):
    """Exclusion / deduction zone within a measured surface (manhole, tree pit, driveway, unpaved patch)."""

    model_config = ConfigDict(frozen=True)

    label: str
    category: str = "OTHER"
    shape_type: Literal["RECTANGLE", "CIRCLE", "POLYGON", "DIRECT_AREA"]
    length_m: float | None = Field(default=None, ge=0.0)
    width_m: float | None = Field(default=None, ge=0.0)
    radius_m: float | None = Field(default=None, ge=0.0)
    polygon: list[Point2D] | None = None
    direct_area_m2: float | None = Field(default=None, ge=0.0)
    is_ai_suggested: bool = False
    engineer_approved: bool = True


class SidewalkIntervalResult(BaseModel):
    model_config = ConfigDict(frozen=True)

    segment_index: int
    start_station_m: float
    end_station_m: float
    start_station_label: str
    end_station_label: str
    length_m: float
    slope_length_3d_m: float
    width_start_m: float
    width_end_m: float
    average_width_m: float
    is_curved: bool
    curve_radius_m: float | None
    formula_used: str
    horizontal_area_m2: float
    surface_3d_area_m2: float
    cumulative_horizontal_area_m2: float
    cumulative_surface_3d_area_m2: float
    interval_uncertainty_m2: float


class SidewalkCalculationResult(BaseModel):
    model_config = ConfigDict(frozen=True)

    calculation_basis: Literal["TRAPEZOIDAL", "POLYGON_2D"]
    geometry_provenance: GeometryProvenance
    segment_count: int
    station_count: int
    total_horizontal_length_m: float
    total_slope_length_3d_m: float
    gross_horizontal_area_m2: float
    gross_surface_3d_area_m2: float
    polygon_area_m2: float | None = None
    polygon_vs_trapezoid_delta_pct: float | None = None
    approved_exclusion_area_m2: float
    pending_ai_exclusion_area_m2: float
    net_horizontal_area_m2: float
    net_surface_3d_area_m2: float
    estimated_uncertainty_m2: float
    uncertainty_pct: float
    intervals: list[SidewalkIntervalResult]
    warnings: list[str] = Field(default_factory=list)


class ProjectToleranceConfig(BaseModel):
    model_config = ConfigDict(frozen=True)

    tolerance_linear_pct: float = Field(default=1.5, gt=0.0, le=20.0)
    tolerance_area_pct: float = Field(default=2.0, gt=0.0, le=25.0)
    max_ar_drift_distance_m: float = Field(default=15.0, gt=0.0)
    max_rtk_horizontal_sigma_m: float = Field(default=0.03, gt=0.0)
    require_control_check_for_verified: bool = True


class DeviceCapabilities(BaseModel):
    model_config = ConfigDict(frozen=True)

    platform: Literal["ANDROID", "IOS", "WEB", "DESKTOP"] = "DESKTOP"
    device_model: str = "Unknown"
    supports_arcore: bool = False
    supports_arcore_depth: bool = False
    supports_arcore_raw_depth: bool = False
    supports_arkit: bool = False
    supports_lidar: bool = False
    supports_roomplan: bool = False
    supports_tof: bool = False
    has_ble_laser: bool = False
    has_external_rtk_gnss: bool = False


class CalibrationCheckInput(BaseModel):
    model_config = ConfigDict(frozen=True)

    expected_value_m: float = Field(..., gt=0.0)
    measured_value_m: float = Field(..., gt=0.0)
    reference_type: str = "KNOWN_DISTANCE"


class CalibrationCheckResult(BaseModel):
    model_config = ConfigDict(frozen=True)

    expected_value_m: float
    measured_value_m: float
    absolute_error_m: float
    relative_error_pct: float
    tolerance_pct: float
    scale_correction_factor: float
    passed: bool
    message: str


class WorkItemCalculationResult(BaseModel):
    model_config = ConfigDict(frozen=True)

    work_item_code: str
    name_ar: str
    name_en: str
    category: str
    unit: str
    formula_expression: str
    gross_quantity: float
    deduction_quantity: float
    waste_quantity: float
    net_quantity: float
    unit_rate: float | None = None
    total_cost: float | None = None
    parameters: dict[str, Any] = Field(default_factory=dict)
    notes: str | None = None
