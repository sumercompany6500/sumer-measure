"""Quality Control, Device Capability Tiering, Calibration & Accuracy Classification Engine."""

from __future__ import annotations

import math
import statistics
from typing import Sequence

from .exceptions import ToleranceViolationError
from .models import (
    AccuracyClass,
    CalibrationCheckInput,
    CalibrationCheckResult,
    DeviceCapabilities,
    GnssFixQuality,
    MeasurementMethod,
    ProjectToleranceConfig,
    TrackingState,
)


def classify_device_capability_tier(caps: DeviceCapabilities) -> dict[str, object]:
    """Classify a device into Hardware Tier 0..4 and return honest allowed measurement modes.

    Never assumes LiDAR, ToF, or AR depth support on arbitrary smartphones.
    """
    if caps.has_external_rtk_gnss or caps.has_ble_laser:
        tier = 4
        label = "Tier 4 — Hybrid External Instrument (BLE Laser / RTK GNSS)"
        max_auto = AccuracyClass.SURVEY_VERIFIED if caps.has_external_rtk_gnss else AccuracyClass.FIELD_MEASURED
    elif caps.supports_lidar or caps.supports_tof:
        tier = 3
        label = "Tier 3 — Hardware Depth (LiDAR / ToF)"
        max_auto = AccuracyClass.FIELD_MEASURED
    elif caps.supports_arcore_raw_depth or caps.supports_arcore_depth:
        tier = 2
        label = "Tier 2 — AR + Software Depth API"
        max_auto = AccuracyClass.FIELD_MEASURED
    elif caps.supports_arcore or caps.supports_arkit:
        tier = 1
        label = "Tier 1 — Standard AR (VIO Only, No Depth Sensor)"
        max_auto = AccuracyClass.ESTIMATED
    else:
        tier = 0
        label = "Tier 0 — Basic / No AR (Manual, Photo, Map)"
        max_auto = AccuracyClass.ESTIMATED

    supported_modes = ["MANUAL_TAPE", "MANUAL_ENTRY", "MAP_DIGITIZE"]
    if caps.supports_arcore or caps.supports_arkit:
        supported_modes.extend(["AR_PLANE_DISTANCE", "AR_POLYGON_ESTIMATE"])
    if caps.supports_arcore_raw_depth or caps.supports_arcore_depth:
        supported_modes.append("AR_RAW_DEPTH_SNAP")
    if caps.supports_lidar or caps.supports_tof:
        supported_modes.extend(["AR_LIDAR_MESH", "AR_3D_SURFACE"])
    if caps.supports_roomplan and caps.supports_lidar and caps.platform == "IOS":
        supported_modes.append("APPLE_ROOMPLAN_INDOOR")
    if caps.has_ble_laser:
        supported_modes.append("BLUETOOTH_LASER_DISTANCE")
    if caps.has_external_rtk_gnss:
        supported_modes.append("EXTERNAL_RTK_GNSS")

    return {
        "tier": tier,
        "label": label,
        "max_automatic_accuracy_class": max_auto.value,
        "supported_modes": supported_modes,
        "warnings": (
            ["Device lacks hardware depth/LiDAR; AR measurements require known-distance calibration."]
            if tier in (1, 2)
            else []
        ),
    }


def evaluate_calibration_check(
    check: CalibrationCheckInput,
    tolerances: ProjectToleranceConfig = ProjectToleranceConfig(),
) -> CalibrationCheckResult:
    """Validate a measured reference distance against known physical ground truth."""
    abs_err = abs(check.measured_value_m - check.expected_value_m)
    rel_err_pct = (abs_err / check.expected_value_m) * 100.0
    scale_factor = check.expected_value_m / check.measured_value_m
    passed = rel_err_pct <= tolerances.tolerance_linear_pct

    msg = (
        f"Calibration PASSED ({rel_err_pct:.2f}% <= {tolerances.tolerance_linear_pct:.2f}%)."
        if passed
        else f"Calibration FAILED ({rel_err_pct:.2f}% > {tolerances.tolerance_linear_pct:.2f}%). Recalibrate before measuring."
    )

    return CalibrationCheckResult(
        expected_value_m=round(check.expected_value_m, 4),
        measured_value_m=round(check.measured_value_m, 4),
        absolute_error_m=round(abs_err, 5),
        relative_error_pct=round(rel_err_pct, 4),
        tolerance_pct=tolerances.tolerance_linear_pct,
        scale_correction_factor=round(scale_factor, 6),
        passed=passed,
        message=msg,
    )


def evaluate_repeated_measurements(
    readings_m: Sequence[float],
    tolerances: ProjectToleranceConfig = ProjectToleranceConfig(),
) -> dict[str, object]:
    """Evaluate repeatability across multiple readings of the same engineering dimension."""
    if len(readings_m) < 2:
        raise ValueError("Repeated measurement analysis requires at least 2 readings.")
    if any(r <= 0 for r in readings_m):
        raise ValueError("All distance readings must be positive.")

    mean_val = statistics.mean(readings_m)
    stdev_val = statistics.stdev(readings_m)
    spread = max(readings_m) - min(readings_m)
    spread_pct = (spread / mean_val) * 100.0
    within_tol = spread_pct <= tolerances.tolerance_linear_pct

    return {
        "count": len(readings_m),
        "mean_m": round(mean_val, 5),
        "std_dev_m": round(stdev_val, 5),
        "spread_m": round(spread, 5),
        "spread_pct": round(spread_pct, 4),
        "within_tolerance": within_tol,
        "recommended_value_m": round(mean_val, 4),
    }


def detect_ar_drift_risk(
    cumulative_walk_m: float,
    method: MeasurementMethod,
    tolerances: ProjectToleranceConfig = ProjectToleranceConfig(),
    *,
    has_control_tie_in: bool = False,
) -> dict[str, object]:
    """Flag VIO/SLAM drift risk when walking long distances without external reference tie-in."""
    ar_methods = {
        MeasurementMethod.ARCORE_VIO,
        MeasurementMethod.ARCORE_RAW_DEPTH,
        MeasurementMethod.ARKIT_VIO,
        MeasurementMethod.ARKIT_LIDAR,
    }
    if method not in ar_methods or has_control_tie_in:
        return {"drift_warning": False, "reason": None}

    if cumulative_walk_m > tolerances.max_ar_drift_distance_m:
        return {
            "drift_warning": True,
            "reason": (
                f"AR walk distance ({cumulative_walk_m:.1f} m) exceeds drift guard "
                f"({tolerances.max_ar_drift_distance_m:.1f} m) without a known control point, laser check, or RTK tie-in."
            ),
        }
    return {"drift_warning": False, "reason": None}


def validate_tracking_before_capture(tracking_state: TrackingState) -> bool:
    """Block AR point capture when tracking is not active."""
    return tracking_state in (TrackingState.TRACKING, TrackingState.NOT_APPLICABLE)


def determine_accuracy_class(
    *,
    method: MeasurementMethod,
    calibration_passed: bool,
    tracking_loss_count: int = 0,
    drift_warning: bool = False,
    gnss_fix_quality: GnssFixQuality | None = None,
    control_point_verified: bool = False,
    senior_engineer_approved: bool = False,
    tolerances: ProjectToleranceConfig = ProjectToleranceConfig(),
) -> AccuracyClass:
    """Deterministically assign the highest honest AccuracyClass permitted by sensor & QC evidence.

    Never fabricates survey-grade accuracy for unverified or degraded captures.
    """
    if tracking_loss_count > 0 or drift_warning:
        return AccuracyClass.ESTIMATED

    base_class = AccuracyClass.ESTIMATED

    if method == MeasurementMethod.TOTAL_STATION_IMPORT:
        base_class = AccuracyClass.SURVEY_VERIFIED
    elif method == MeasurementMethod.GNSS_RTK_FIX:
        if gnss_fix_quality == GnssFixQuality.RTK_FIX and (
            control_point_verified or not tolerances.require_control_check_for_verified
        ):
            base_class = AccuracyClass.SURVEY_VERIFIED
        elif gnss_fix_quality == GnssFixQuality.RTK_FIX:
            base_class = AccuracyClass.FIELD_MEASURED
        else:
            base_class = AccuracyClass.ESTIMATED
    elif method in (
        MeasurementMethod.BLUETOOTH_LASER,
        MeasurementMethod.MANUAL_TAPE,
        MeasurementMethod.ARKIT_LIDAR,
        MeasurementMethod.ARCORE_RAW_DEPTH,
        MeasurementMethod.PHOTOGRAMMETRY_SFM,
    ):
        if calibration_passed or method in (MeasurementMethod.BLUETOOTH_LASER, MeasurementMethod.MANUAL_TAPE):
            base_class = AccuracyClass.FIELD_MEASURED
            if control_point_verified and method == MeasurementMethod.BLUETOOTH_LASER:
                base_class = AccuracyClass.SURVEY_VERIFIED
    elif method in (MeasurementMethod.ARCORE_VIO, MeasurementMethod.ARKIT_VIO):
        base_class = AccuracyClass.FIELD_MEASURED if calibration_passed else AccuracyClass.ESTIMATED
    else:
        base_class = AccuracyClass.ESTIMATED

    if senior_engineer_approved:
        if base_class in (AccuracyClass.FIELD_MEASURED, AccuracyClass.SURVEY_VERIFIED):
            return AccuracyClass.ENGINEER_APPROVED
        raise ToleranceViolationError(
            "Cannot promote an ESTIMATED session directly to ENGINEER_APPROVED without field verification or calibration."
        )

    return base_class
