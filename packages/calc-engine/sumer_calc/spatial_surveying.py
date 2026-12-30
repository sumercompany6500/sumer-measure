"""Spatial surface classification, 3D object dimensioning, loop closure, and drift correction.

All calculations are purely deterministic and strictly separate estimated geometry from
verified survey geometry.
"""

from __future__ import annotations

import math
from typing import Literal, Sequence

import numpy as np
from pydantic import BaseModel, ConfigDict, Field

from .exceptions import GeometryValidationError
from .models import GeometryProvenance, Point2D, Point3D

SurfaceType = Literal["FLOOR_HORIZONTAL", "CEILING_HORIZONTAL", "WALL_VERTICAL", "INCLINED_SURFACE"]


class SurfaceClassificationResult(BaseModel):
    model_config = ConfigDict(frozen=True)

    surface_type: SurfaceType
    normal: Point3D
    tilt_from_horizontal_deg: float
    slope_grade_pct: float | None
    planarity_rmse_m: float
    is_reliable_plane: bool


class Object3DDimensionsResult(BaseModel):
    model_config = ConfigDict(frozen=True)

    label: str
    length_m: float
    width_m: float
    height_m: float
    footprint_perimeter_m: float
    base_area_m2: float
    total_surface_area_m2: float
    volume_m3: float
    provenance: GeometryProvenance


class TraverseClosureResult(BaseModel):
    model_config = ConfigDict(frozen=True)

    total_perimeter_m: float
    misclosure_e_m: float
    misclosure_n_m: float
    linear_misclosure_m: float
    relative_precision_ratio: float
    misclosure_pct: float
    within_tolerance: bool
    adjusted_points: list[Point2D]


class DriftCorrectionResult(BaseModel):
    model_config = ConfigDict(frozen=True)

    raw_total_length_m: float
    reference_length_m: float
    drift_error_m: float
    drift_pct: float
    scale_factor: float
    corrected_stations_m: list[float]


def classify_surface_from_normal(
    normal: Point3D,
    *,
    planarity_rmse_m: float = 0.0,
    horizontal_tol_deg: float = 8.0,
    vertical_tol_deg: float = 8.0,
) -> SurfaceClassificationResult:
    """Classify a detected 3D surface from its unit normal vector (Y-up ARCore/WebXR convention)."""
    mag = math.sqrt(normal.x ** 2 + normal.y ** 2 + normal.z ** 2)
    if mag < 1e-9:
        raise GeometryValidationError("Surface normal vector cannot be zero.")
    nx, ny, nz = normal.x / mag, normal.y / mag, normal.z / mag

    # Angle between surface normal and vertical up axis (0, 1, 0) equals tilt from horizontal
    cos_up = max(-1.0, min(1.0, abs(ny)))
    tilt_deg = math.degrees(math.acos(cos_up))

    if tilt_deg <= horizontal_tol_deg:
        s_type: SurfaceType = "FLOOR_HORIZONTAL" if ny >= 0 else "CEILING_HORIZONTAL"
    elif abs(90.0 - tilt_deg) <= vertical_tol_deg:
        s_type = "WALL_VERTICAL"
    else:
        s_type = "INCLINED_SURFACE"

    grade_pct = None if tilt_deg >= 85.0 else round(math.tan(math.radians(tilt_deg)) * 100.0, 2)
    return SurfaceClassificationResult(
        surface_type=s_type,
        normal=Point3D(x=round(nx, 6), y=round(ny, 6), z=round(nz, 6)),
        tilt_from_horizontal_deg=round(tilt_deg, 3),
        slope_grade_pct=grade_pct,
        planarity_rmse_m=round(planarity_rmse_m, 5),
        is_reliable_plane=planarity_rmse_m <= 0.025,
    )


def fit_plane_and_classify_3d(points: Sequence[Point3D]) -> SurfaceClassificationResult:
    """Fit an optimal least-squares 3D plane via SVD to >= 3 measured points and classify its orientation."""
    if len(points) < 3:
        raise GeometryValidationError("Plane fitting requires at least 3 non-collinear 3D points.")

    arr = np.array([[p.x, p.y, p.z] for p in points], dtype=np.float64)
    centroid = arr.mean(axis=0)
    centered = arr - centroid
    _, singular_vals, vt = np.linalg.svd(centered)
    if singular_vals[1] < 1e-6:
        raise GeometryValidationError("Points are collinear; cannot define a unique 3D plane.")

    normal_vec = vt[-1]
    if normal_vec[1] < 0 and abs(normal_vec[1]) > 0.2:
        # Keep upward-facing sign convention for floor/sloped surfaces when ambiguous
        normal_vec = -normal_vec

    distances = np.abs(centered @ normal_vec)
    rmse = float(np.sqrt(np.mean(distances ** 2)))
    return classify_surface_from_normal(
        Point3D(x=float(normal_vec[0]), y=float(normal_vec[1]), z=float(normal_vec[2])),
        planarity_rmse_m=rmse,
    )


def estimate_object_dimensions_3d(
    label: str,
    length_m: float,
    width_m: float,
    height_m: float,
    *,
    provenance: GeometryProvenance = GeometryProvenance.ESTIMATED_GEOMETRY,
) -> Object3DDimensionsResult:
    """Compute exact geometric metrics for a physical rectangular/prismatic construction object (brick, block, box)."""
    if length_m <= 0 or width_m <= 0 or height_m < 0:
        raise GeometryValidationError("Object length and width must be > 0 and height must be >= 0.")
    perim = 2.0 * (length_m + width_m)
    base_area = length_m * width_m
    total_surf = 2.0 * (length_m * width_m + length_m * height_m + width_m * height_m)
    vol = length_m * width_m * height_m

    return Object3DDimensionsResult(
        label=label,
        length_m=round(length_m, 4),
        width_m=round(width_m, 4),
        height_m=round(height_m, 4),
        footprint_perimeter_m=round(perim, 4),
        base_area_m2=round(base_area, 4),
        total_surface_area_m2=round(total_surf, 4),
        volume_m3=round(vol, 5),
        provenance=provenance,
    )


def adjust_traverse_bowditch(
    measured_loop: Sequence[Point2D],
    *,
    max_misclosure_pct: float = 1.0,
) -> TraverseClosureResult:
    """Perform Bowditch (Compass Rule) loop-closure adjustment on a closed walking/survey traverse.

    `measured_loop` starts at P0 and returns to P_end (which should close back onto P0).
    Distributes linear misclosure proportionally to cumulative leg length.
    """
    if len(measured_loop) < 4:
        raise GeometryValidationError("Closed traverse loop adjustment requires at least 4 points (start..closing point).")

    leg_lengths: list[float] = []
    for i in range(len(measured_loop) - 1):
        dx = measured_loop[i + 1].x - measured_loop[i].x
        dy = measured_loop[i + 1].y - measured_loop[i].y
        leg_lengths.append(math.hypot(dx, dy))

    total_perim = sum(leg_lengths)
    if total_perim <= 1e-9:
        raise GeometryValidationError("Traverse perimeter must be > 0.")

    start = measured_loop[0]
    end = measured_loop[-1]
    mis_e = end.x - start.x
    mis_n = end.y - start.y
    linear_mis = math.hypot(mis_e, mis_n)
    mis_pct = (linear_mis / total_perim) * 100.0
    rel_ratio = (total_perim / linear_mis) if linear_mis > 1e-9 else float("inf")

    adjusted: list[Point2D] = [start]
    cum_len = 0.0
    for i in range(1, len(measured_loop)):
        cum_len += leg_lengths[i - 1]
        frac = cum_len / total_perim
        adj_x = measured_loop[i].x - mis_e * frac
        adj_y = measured_loop[i].y - mis_n * frac
        adjusted.append(Point2D(x=round(adj_x, 5), y=round(adj_y, 5)))

    return TraverseClosureResult(
        total_perimeter_m=round(total_perim, 4),
        misclosure_e_m=round(mis_e, 5),
        misclosure_n_m=round(mis_n, 5),
        linear_misclosure_m=round(linear_mis, 5),
        relative_precision_ratio=round(rel_ratio, 1) if math.isfinite(rel_ratio) else 999999.0,
        misclosure_pct=round(mis_pct, 4),
        within_tolerance=mis_pct <= max_misclosure_pct,
        adjusted_points=adjusted,
    )


def correct_linear_chainage_drift(
    raw_stations_m: Sequence[float],
    reference_total_length_m: float,
) -> DriftCorrectionResult:
    """Correct cumulative VIO/odometry linear drift across walking sidewalk stations using a verified reference length."""
    if len(raw_stations_m) < 2:
        raise GeometryValidationError("At least 2 stations are required for linear drift correction.")
    if reference_total_length_m <= 0:
        raise GeometryValidationError("reference_total_length_m must be > 0.")

    start_s = raw_stations_m[0]
    raw_span = raw_stations_m[-1] - start_s
    if raw_span <= 1e-9:
        raise GeometryValidationError("Raw station span must be > 0.")

    scale = reference_total_length_m / raw_span
    drift_err = raw_span - reference_total_length_m
    drift_pct = abs(drift_err) / reference_total_length_m * 100.0
    corrected = [round(start_s + (s - start_s) * scale, 4) for s in raw_stations_m]

    return DriftCorrectionResult(
        raw_total_length_m=round(raw_span, 4),
        reference_length_m=round(reference_total_length_m, 4),
        drift_error_m=round(drift_err, 4),
        drift_pct=round(drift_pct, 4),
        scale_factor=round(scale, 6),
        corrected_stations_m=corrected,
    )
