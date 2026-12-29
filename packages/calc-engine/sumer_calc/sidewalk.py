"""Smart Linear Sidewalk Measurement Engine.

Supports:
- Variable station spacing (NEVER forces fixed 5 m intervals)
- Sudden width changes / geometric setbacks (duplicate chainage with distinct widths)
- Curved sidewalks (exact annular sector integral with varying width)
- Multi-segment continuous/discontinuous sidewalks
- Horizontal projected area AND actual 3D surface area (grade + cross-slope)
- Automatic polygon-based calculation when reliable boundary coordinates (p1, p2) exist
- Approved vs. pending-AI exclusions & deductions
- Deterministic uncertainty propagation
"""

from __future__ import annotations

import math
from collections import defaultdict
from typing import Sequence

from .exceptions import GeometryValidationError, TrackingInvalidError
from .geometry import compute_exclusion_area, shoelace_area
from .models import (
    ExclusionZone,
    GeometryProvenance,
    GnssFixQuality,
    MeasurementMethod,
    Point2D,
    SidewalkCalculationResult,
    SidewalkIntervalResult,
    SidewalkStation,
    TrackingState,
)

# Typical single-reading standard uncertainty (meters) when caller omits explicit per-station sigma
_DEFAULT_METHOD_UNCERTAINTY_M: dict[MeasurementMethod, float] = {
    MeasurementMethod.TOTAL_STATION_IMPORT: 0.003,
    MeasurementMethod.BLUETOOTH_LASER: 0.002,
    MeasurementMethod.GNSS_RTK_FIX: 0.015,
    MeasurementMethod.MANUAL_TAPE: 0.010,
    MeasurementMethod.ARKIT_LIDAR: 0.025,
    MeasurementMethod.ARCORE_RAW_DEPTH: 0.040,
    MeasurementMethod.ARCORE_VIO: 0.060,
    MeasurementMethod.ARKIT_VIO: 0.050,
    MeasurementMethod.APPLE_ROOMPLAN: 0.030,
    MeasurementMethod.GNSS_RTK_FLOAT: 0.150,
    MeasurementMethod.MANUAL_ENTRY: 0.020,
    MeasurementMethod.AI_ASSISTED_REVIEWED: 0.050,
    MeasurementMethod.PHOTOGRAMMETRY_SFM: 0.025,
    MeasurementMethod.GNSS_INTERNAL: 2.000,
}

_SURVEYED_METHODS = {
    MeasurementMethod.TOTAL_STATION_IMPORT,
    MeasurementMethod.GNSS_RTK_FIX,
}

_ESTIMATED_METHODS = {
    MeasurementMethod.GNSS_INTERNAL,
    MeasurementMethod.GNSS_RTK_FLOAT,
    MeasurementMethod.ARCORE_VIO,
    MeasurementMethod.ARKIT_VIO,
}


def format_station(station_m: float) -> str:
    """Format linear chainage in standard civil engineering notation (e.g., 15.5 -> '0+015.50')."""
    if station_m < 0:
        raise GeometryValidationError("Station value cannot be negative.")
    km = int(station_m // 1000)
    rem = station_m - km * 1000
    if abs(rem - round(rem)) < 1e-6:
        return f"{km}+{int(round(rem)):03d}"
    return f"{km}+{rem:06.2f}"


def _curved_interval_area(w1: float, w2: float, arc_length_m: float, radius_m: float) -> float:
    """Exact annular sector area for a sidewalk of linearly varying width along an arc.

    For inner-edge radius R (positive when width extends outward from curve center, negative when
    width extends inward toward curve center) and arc length L along the reference edge (theta = L / |R|):
        A = theta * (|R| * (w1 + w2)/2 + sign(R) * (w1^2 + w1*w2 + w2^2) / 6)

    As |R| -> infinity with theta*|R| = L, converges exactly to ((w1 + w2) / 2) * L.
    """
    abs_r = abs(radius_m)
    sign = 1.0 if radius_m > 0 else -1.0
    if sign < 0 and max(w1, w2) >= abs_r:
        raise GeometryValidationError(
            f"Concave curve radius ({abs_r:.2f} m) cannot be smaller than or equal to sidewalk width ({max(w1, w2):.2f} m)."
        )
    theta = arc_length_m / abs_r
    area = theta * (abs_r * ((w1 + w2) / 2.0) + sign * (w1 * w1 + w1 * w2 + w2 * w2) / 6.0)
    return max(0.0, area)


def _infer_geometry_provenance(stations: Sequence[SidewalkStation]) -> GeometryProvenance:
    """Clearly distinguish between estimated geometry, field-measured geometry, and surveyed geometry."""
    methods = {s.method for s in stations}
    if methods.issubset(_SURVEYED_METHODS):
        # Verify RTK stations actually had FIX quality if GNSS_RTK_FIX is used
        for s in stations:
            if s.method == MeasurementMethod.GNSS_RTK_FIX and s.gnss_fix_quality not in (
                None,
                GnssFixQuality.RTK_FIX,
            ):
                return GeometryProvenance.ESTIMATED_GEOMETRY
        return GeometryProvenance.SURVEYED_GEOMETRY
    if methods & _ESTIMATED_METHODS:
        return GeometryProvenance.ESTIMATED_GEOMETRY
    return GeometryProvenance.FIELD_MEASURED_GEOMETRY


def calculate_sidewalk(
    stations: Sequence[SidewalkStation],
    exclusions: Sequence[ExclusionZone] = (),
    *,
    prefer_polygon_when_available: bool = True,
    reject_tracking_lost: bool = True,
    length_uncertainty_fraction: float = 0.005,
) -> SidewalkCalculationResult:
    """Calculate partial, cumulative, gross, exclusion, and net sidewalk areas.

    Parameters
    ----------
    stations:
        Sequence of SidewalkStation objects across one or more segments with arbitrary spacing.
    exclusions:
        Optional exclusion zones (manholes, tree pits, driveways, unpaved areas).
        Only `engineer_approved=True` exclusions are deducted from net billable area.
    prefer_polygon_when_available:
        When True and every station in a segment provides reliable (p1, p2) boundary coordinates,
        compute polygon area via Shoelace/GEOS and use POLYGON_2D as calculation_basis.
    reject_tracking_lost:
        When True, rejects any station recorded while AR tracking was PAUSED or LOST.
    length_uncertainty_fraction:
        Fractional standard uncertainty on longitudinal station spacing (default 0.5%).
    """
    if len(stations) < 2:
        raise GeometryValidationError("Sidewalk calculation requires at least 2 stations.")

    warnings: list[str] = []

    if reject_tracking_lost:
        for s in stations:
            if s.tracking_state in (TrackingState.LOST, TrackingState.PAUSED):
                raise TrackingInvalidError(
                    f"Station {format_station(s.station_m)} was captured with invalid tracking state '{s.tracking_state.value}'."
                )

    # Group by segment_index while preserving input order for identical chainages (sudden setbacks)
    grouped: dict[int, list[tuple[int, SidewalkStation]]] = defaultdict(list)
    for orig_idx, st in enumerate(stations):
        grouped[st.segment_index].append((orig_idx, st))

    intervals: list[SidewalkIntervalResult] = []
    total_horiz_length = 0.0
    total_slope_length = 0.0
    cum_horiz_area = 0.0
    cum_surface_3d_area = 0.0
    variance_sum = 0.0

    # Check if every segment has complete (p1, p2) surveyed boundary coordinates
    all_have_boundary_coords = all(s.p1 is not None and s.p2 is not None for s in stations)
    total_polygon_area: float | None = 0.0 if all_have_boundary_coords else None

    for seg_idx in sorted(grouped.keys()):
        seg_pairs = sorted(grouped[seg_idx], key=lambda item: (item[1].station_m, item[0]))
        seg_stations = [item[1] for item in seg_pairs]

        if len(seg_stations) < 2:
            warnings.append(f"Segment {seg_idx} has only 1 station and contributes 0.00 m².")
            continue

        # Compute polygon area for this segment if boundary coordinates exist
        if all_have_boundary_coords and total_polygon_area is not None:
            ring_pts: list[Point2D] = [Point2D(x=s.p1.x, y=s.p1.y) for s in seg_stations if s.p1] + [
                Point2D(x=s.p2.x, y=s.p2.y) for s in reversed(seg_stations) if s.p2
            ]
            seg_poly_area = shoelace_area(ring_pts, validate_simple=True)
            total_polygon_area += seg_poly_area

        for i in range(len(seg_stations) - 1):
            s1 = seg_stations[i]
            s2 = seg_stations[i + 1]

            length_m = s2.station_m - s1.station_m
            if length_m < 0:
                raise GeometryValidationError("Stations must have non-decreasing chainage within a segment.")

            dz = s2.elevation_m - s1.elevation_m
            slope_length_3d = math.hypot(length_m, dz)
            avg_width = 0.5 * (s1.width_m + s2.width_m)

            # Transverse cross-slope stretch factor sqrt(1 + (g/100)^2)
            avg_cross_slope = 0.5 * (s1.cross_slope_pct + s2.cross_slope_pct) / 100.0
            cross_slope_factor = math.sqrt(1.0 + avg_cross_slope * avg_cross_slope)

            if length_m == 0.0:
                # Sudden perpendicular width step (geometry change at identical chainage)
                horiz_area = 0.0
                surf_3d_area = 0.0
                is_curved = False
                formula_str = f"Setback step at {format_station(s1.station_m)}: W {s1.width_m:.2f}m -> {s2.width_m:.2f}m (L = 0)"
                interval_sigma = 0.0
            elif s1.curve_radius_m is not None:
                is_curved = True
                horiz_area = _curved_interval_area(s1.width_m, s2.width_m, length_m, s1.curve_radius_m)
                grade_factor = (slope_length_3d / length_m) if length_m > 0 else 1.0
                surf_3d_area = horiz_area * grade_factor * cross_slope_factor
                formula_str = (
                    f"Curved Annular: R={s1.curve_radius_m:.2f}m, L={length_m:.2f}m, "
                    f"W1={s1.width_m:.2f}m, W2={s2.width_m:.2f}m"
                )
                sig_w1 = s1.uncertainty_m if s1.uncertainty_m is not None else _DEFAULT_METHOD_UNCERTAINTY_M[s1.method]
                sig_w2 = s2.uncertainty_m if s2.uncertainty_m is not None else _DEFAULT_METHOD_UNCERTAINTY_M[s2.method]
                sig_l = length_m * length_uncertainty_fraction
                interval_sigma = math.sqrt(
                    (0.5 * length_m * sig_w1) ** 2
                    + (0.5 * length_m * sig_w2) ** 2
                    + (avg_width * sig_l) ** 2
                )
            else:
                is_curved = False
                # Exact civil engineering trapezoidal formula: A = ((W1 + W2) / 2) * L
                horiz_area = ((s1.width_m + s2.width_m) / 2.0) * length_m
                surf_3d_area = ((s1.width_m + s2.width_m) / 2.0) * cross_slope_factor * slope_length_3d
                formula_str = f"A = (({s1.width_m:.2f} + {s2.width_m:.2f}) / 2) × {length_m:.2f}"
                sig_w1 = s1.uncertainty_m if s1.uncertainty_m is not None else _DEFAULT_METHOD_UNCERTAINTY_M[s1.method]
                sig_w2 = s2.uncertainty_m if s2.uncertainty_m is not None else _DEFAULT_METHOD_UNCERTAINTY_M[s2.method]
                sig_l = length_m * length_uncertainty_fraction
                interval_sigma = math.sqrt(
                    (0.5 * length_m * sig_w1) ** 2
                    + (0.5 * length_m * sig_w2) ** 2
                    + (avg_width * sig_l) ** 2
                )

            total_horiz_length += length_m
            total_slope_length += slope_length_3d
            cum_horiz_area += horiz_area
            cum_surface_3d_area += surf_3d_area
            variance_sum += interval_sigma ** 2

            intervals.append(
                SidewalkIntervalResult(
                    segment_index=seg_idx,
                    start_station_m=round(s1.station_m, 4),
                    end_station_m=round(s2.station_m, 4),
                    start_station_label=format_station(s1.station_m),
                    end_station_label=format_station(s2.station_m),
                    length_m=round(length_m, 4),
                    slope_length_3d_m=round(slope_length_3d, 4),
                    width_start_m=round(s1.width_m, 4),
                    width_end_m=round(s2.width_m, 4),
                    average_width_m=round(avg_width, 4),
                    is_curved=is_curved,
                    curve_radius_m=s1.curve_radius_m,
                    formula_used=formula_str,
                    horizontal_area_m2=round(horiz_area, 6),
                    surface_3d_area_m2=round(surf_3d_area, 6),
                    cumulative_horizontal_area_m2=round(cum_horiz_area, 6),
                    cumulative_surface_3d_area_m2=round(cum_surface_3d_area, 6),
                    interval_uncertainty_m2=round(interval_sigma, 6),
                )
            )

    # Evaluate exclusions (strictly separate approved vs. pending-AI suggestions)
    approved_excl = 0.0
    pending_ai_excl = 0.0
    for ex in exclusions:
        ex_area = compute_exclusion_area(ex)
        if ex.engineer_approved:
            approved_excl += ex_area
        else:
            pending_ai_excl += ex_area
            warnings.append(
                f"Exclusion '{ex.label}' ({ex_area:.2f} m²) is pending engineer approval and was NOT deducted."
            )

    calculation_basis: str = "TRAPEZOIDAL"
    gross_horiz = cum_horiz_area
    gross_3d = cum_surface_3d_area
    poly_delta_pct: float | None = None

    if total_polygon_area is not None:
        if cum_horiz_area > 1e-9:
            poly_delta_pct = abs(total_polygon_area - cum_horiz_area) / cum_horiz_area * 100.0
            if poly_delta_pct > 2.0:
                warnings.append(
                    f"Polygon boundary area ({total_polygon_area:.2f} m²) differs from trapezoidal area "
                    f"({cum_horiz_area:.2f} m²) by {poly_delta_pct:.2f}%. Review boundary alignment."
                )
        if prefer_polygon_when_available:
            calculation_basis = "POLYGON_2D"
            scale = (total_polygon_area / cum_horiz_area) if cum_horiz_area > 1e-9 else 1.0
            gross_horiz = total_polygon_area
            gross_3d = cum_surface_3d_area * scale

    if approved_excl > gross_horiz:
        warnings.append(
            f"Approved exclusions ({approved_excl:.2f} m²) exceed gross area ({gross_horiz:.2f} m²); net area clamped to 0.00 m²."
        )

    net_horiz = max(0.0, gross_horiz - approved_excl)
    net_3d = max(0.0, gross_3d - approved_excl)

    total_uncertainty = math.sqrt(variance_sum)
    uncertainty_pct = (total_uncertainty / gross_horiz * 100.0) if gross_horiz > 1e-9 else 0.0

    provenance = _infer_geometry_provenance(stations)
    if provenance == GeometryProvenance.ESTIMATED_GEOMETRY:
        warnings.append(
            "Session contains estimated geometry (e.g., uncalibrated AR VIO or non-FIX GNSS). Verify before billing."
        )

    return SidewalkCalculationResult(
        calculation_basis=calculation_basis,  # type: ignore[arg-type]
        geometry_provenance=provenance,
        segment_count=len(grouped),
        station_count=len(stations),
        total_horizontal_length_m=round(total_horiz_length, 4),
        total_slope_length_3d_m=round(total_slope_length, 4),
        gross_horizontal_area_m2=round(gross_horiz, 4),
        gross_surface_3d_area_m2=round(gross_3d, 4),
        polygon_area_m2=round(total_polygon_area, 4) if total_polygon_area is not None else None,
        polygon_vs_trapezoid_delta_pct=round(poly_delta_pct, 4) if poly_delta_pct is not None else None,
        approved_exclusion_area_m2=round(approved_excl, 4),
        pending_ai_exclusion_area_m2=round(pending_ai_excl, 4),
        net_horizontal_area_m2=round(net_horiz, 4),
        net_surface_3d_area_m2=round(net_3d, 4),
        estimated_uncertainty_m2=round(total_uncertainty, 4),
        uncertainty_pct=round(uncertainty_pct, 4),
        intervals=intervals,
        warnings=warnings,
    )
