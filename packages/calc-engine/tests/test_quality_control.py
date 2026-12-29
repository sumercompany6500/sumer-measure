"""Unit tests for device capability detection, calibration, drift guards, and 4-tier accuracy gating."""

import pytest

from sumer_calc import (
    AccuracyClass,
    CalibrationCheckInput,
    DeviceCapabilities,
    GnssFixQuality,
    MeasurementMethod,
    ProjectToleranceConfig,
    ToleranceViolationError,
    TrackingState,
    classify_device_capability_tier,
    detect_ar_drift_risk,
    determine_accuracy_class,
    evaluate_calibration_check,
    evaluate_repeated_measurements,
    validate_tracking_before_capture,
)


def test_device_capability_tiers_honest_classification():
    basic = classify_device_capability_tier(DeviceCapabilities(platform="ANDROID", device_model="Budget Tab"))
    assert basic["tier"] == 0
    assert "AR_LIDAR_MESH" not in basic["supported_modes"]

    ar_raw = classify_device_capability_tier(
        DeviceCapabilities(platform="ANDROID", device_model="Pixel 9", supports_arcore=True, supports_arcore_raw_depth=True)
    )
    assert ar_raw["tier"] == 2
    assert "AR_RAW_DEPTH_SNAP" in ar_raw["supported_modes"]

    pro_ios = classify_device_capability_tier(
        DeviceCapabilities(platform="IOS", device_model="iPhone 16 Pro", supports_arkit=True, supports_lidar=True, supports_roomplan=True)
    )
    assert pro_ios["tier"] == 3
    assert "APPLE_ROOMPLAN_INDOOR" in pro_ios["supported_modes"]

    rtk = classify_device_capability_tier(DeviceCapabilities(platform="ANDROID", has_external_rtk_gnss=True))
    assert rtk["tier"] == 4
    assert rtk["max_automatic_accuracy_class"] == AccuracyClass.SURVEY_VERIFIED.value


def test_calibration_check_pass_and_fail():
    tol = ProjectToleranceConfig(tolerance_linear_pct=1.5)
    ok = evaluate_calibration_check(CalibrationCheckInput(expected_value_m=2.000, measured_value_m=2.020), tol)
    assert ok.passed is True
    assert ok.relative_error_pct == pytest.approx(1.0)

    bad = evaluate_calibration_check(CalibrationCheckInput(expected_value_m=2.000, measured_value_m=2.080), tol)
    assert bad.passed is False
    assert bad.relative_error_pct == pytest.approx(4.0)


def test_repeated_measurements_and_drift_and_tracking():
    rep = evaluate_repeated_measurements([1.80, 1.81, 1.79], ProjectToleranceConfig(tolerance_linear_pct=1.5))
    assert rep["within_tolerance"] is True
    assert rep["recommended_value_m"] == pytest.approx(1.80)

    drift = detect_ar_drift_risk(25.0, MeasurementMethod.ARCORE_VIO)
    assert drift["drift_warning"] is True

    no_drift_laser = detect_ar_drift_risk(90.0, MeasurementMethod.BLUETOOTH_LASER)
    assert no_drift_laser["drift_warning"] is False

    assert validate_tracking_before_capture(TrackingState.TRACKING) is True
    assert validate_tracking_before_capture(TrackingState.LOST) is False
    assert validate_tracking_before_capture(TrackingState.PAUSED) is False


def test_four_tier_accuracy_gating():
    # Uncalibrated AR VIO cannot be promoted to ENGINEER_APPROVED
    assert determine_accuracy_class(method=MeasurementMethod.ARCORE_VIO, calibration_passed=False) == AccuracyClass.ESTIMATED
    with pytest.raises(ToleranceViolationError):
        determine_accuracy_class(
            method=MeasurementMethod.ARCORE_VIO,
            calibration_passed=False,
            senior_engineer_approved=True,
        )

    # RTK FIX with control point verification reaches SURVEY_VERIFIED, and ENGINEER_APPROVED with sign-off
    assert (
        determine_accuracy_class(
            method=MeasurementMethod.GNSS_RTK_FIX,
            calibration_passed=True,
            gnss_fix_quality=GnssFixQuality.RTK_FIX,
            control_point_verified=True,
        )
        == AccuracyClass.SURVEY_VERIFIED
    )
    assert (
        determine_accuracy_class(
            method=MeasurementMethod.GNSS_RTK_FIX,
            calibration_passed=True,
            gnss_fix_quality=GnssFixQuality.RTK_FIX,
            control_point_verified=True,
            senior_engineer_approved=True,
        )
        == AccuracyClass.ENGINEER_APPROVED
    )
    # Tracking loss always downgrades to ESTIMATED
    assert (
        determine_accuracy_class(
            method=MeasurementMethod.ARKIT_LIDAR,
            calibration_passed=True,
            tracking_loss_count=2,
        )
        == AccuracyClass.ESTIMATED
    )
