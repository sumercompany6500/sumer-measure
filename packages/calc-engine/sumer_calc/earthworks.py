"""Earthworks, cross-sectional areas, and cut/fill volume calculations."""

from __future__ import annotations

from typing import Literal, Sequence

from pydantic import BaseModel, ConfigDict, Field

from .exceptions import GeometryValidationError
from .sidewalk import format_station


class CrossSectionPoint(BaseModel):
    """Single offset-elevation sample along a transverse road/trench cross-section."""

    model_config = ConfigDict(frozen=True)

    offset_m: float = Field(..., description="Transverse offset from centerline in meters (negative=left, positive=right).")
    existing_elev_m: float = Field(..., description="Existing ground elevation (m).")
    design_elev_m: float = Field(..., description="Proposed design elevation (m).")


class CrossSectionStation(BaseModel):
    """Cross-section defined at a specific linear chainage."""

    model_config = ConfigDict(frozen=True)

    station_m: float = Field(..., ge=0.0)
    points: list[CrossSectionPoint] = Field(..., min_length=2)


class CrossSectionAreaResult(BaseModel):
    model_config = ConfigDict(frozen=True)

    station_m: float
    station_label: str
    cut_area_m2: float
    fill_area_m2: float
    net_area_m2: float


class EarthworksIntervalVolume(BaseModel):
    model_config = ConfigDict(frozen=True)

    start_station_m: float
    end_station_m: float
    start_label: str
    end_label: str
    length_m: float
    method: Literal["AVERAGE_END_AREA", "PRISMOIDAL"]
    cut_volume_m3: float
    fill_volume_m3: float
    net_volume_m3: float


class EarthworksResult(BaseModel):
    model_config = ConfigDict(frozen=True)

    sections: list[CrossSectionAreaResult]
    intervals: list[EarthworksIntervalVolume]
    total_length_m: float
    total_cut_volume_m3: float
    total_fill_volume_m3: float
    net_earthworks_m3: float


def calculate_cross_section_cut_fill(section: CrossSectionStation) -> CrossSectionAreaResult:
    """Compute exact cut and fill cross-sectional areas between existing and design profiles.

    Handles zero-crossing transitions (where cut changes to fill between adjacent offsets)
    via exact linear interpolation of the grade point.
    """
    pts = sorted(section.points, key=lambda p: p.offset_m)
    if len(pts) < 2:
        raise GeometryValidationError("Cross-section requires at least 2 offset points.")

    cut_area = 0.0
    fill_area = 0.0

    for i in range(len(pts) - 1):
        p1, p2 = pts[i], pts[i + 1]
        dx = p2.offset_m - p1.offset_m
        if dx < 0:
            raise GeometryValidationError("Cross-section offsets must be non-decreasing.")
        if dx == 0:
            continue

        # Positive delta => existing ground is higher than design => CUT
        # Negative delta => existing ground is lower than design => FILL
        d1 = p1.existing_elev_m - p1.design_elev_m
        d2 = p2.existing_elev_m - p2.design_elev_m

        if d1 >= 0 and d2 >= 0:
            cut_area += 0.5 * (d1 + d2) * dx
        elif d1 <= 0 and d2 <= 0:
            fill_area += 0.5 * (abs(d1) + abs(d2)) * dx
        else:
            # Linear zero-crossing at fraction t = |d1| / (|d1| + |d2|)
            t = abs(d1) / (abs(d1) + abs(d2))
            dx1 = dx * t
            dx2 = dx * (1.0 - t)
            if d1 > 0:
                cut_area += 0.5 * d1 * dx1
                fill_area += 0.5 * abs(d2) * dx2
            else:
                fill_area += 0.5 * abs(d1) * dx1
                cut_area += 0.5 * d2 * dx2

    return CrossSectionAreaResult(
        station_m=round(section.station_m, 4),
        station_label=format_station(section.station_m),
        cut_area_m2=round(cut_area, 6),
        fill_area_m2=round(fill_area, 6),
        net_area_m2=round(cut_area - fill_area, 6),
    )


def average_end_area_volume(area1_m2: float, area2_m2: float, length_m: float) -> float:
    """Average-End-Area earthworks volume formula: V = ((A1 + A2) / 2) * L."""
    if area1_m2 < 0 or area2_m2 < 0 or length_m < 0:
        raise GeometryValidationError("Areas and length must be non-negative.")
    return 0.5 * (area1_m2 + area2_m2) * length_m


def prismoidal_volume(area1_m2: float, area_mid_m2: float, area2_m2: float, length_m: float) -> float:
    """Prismoidal earthworks volume formula: V = (L / 6) * (A1 + 4*Am + A2)."""
    if area1_m2 < 0 or area_mid_m2 < 0 or area2_m2 < 0 or length_m < 0:
        raise GeometryValidationError("Areas and length must be non-negative.")
    return (length_m / 6.0) * (area1_m2 + 4.0 * area_mid_m2 + area2_m2)


def calculate_earthworks_corridor(
    sections: Sequence[CrossSectionStation],
    *,
    method: Literal["AVERAGE_END_AREA", "PRISMOIDAL"] = "AVERAGE_END_AREA",
) -> EarthworksResult:
    """Compute cumulative cut and fill volumes across a sequence of cross-section stations."""
    if len(sections) < 2:
        raise GeometryValidationError("Earthworks calculation requires at least 2 cross-section stations.")

    ordered = sorted(sections, key=lambda s: s.station_m)
    sec_results = [calculate_cross_section_cut_fill(s) for s in ordered]

    intervals: list[EarthworksIntervalVolume] = []
    total_cut = 0.0
    total_fill = 0.0
    total_len = 0.0

    if method == "PRISMOIDAL" and len(sec_results) >= 3 and len(sec_results) % 2 == 1:
        # Pairwise Simpson/Prismoidal over triplets (i, i+1, i+2) when odd count >= 3
        for i in range(0, len(sec_results) - 2, 2):
            s1, sm, s2 = sec_results[i], sec_results[i + 1], sec_results[i + 2]
            length = s2.station_m - s1.station_m
            if length <= 0:
                raise GeometryValidationError("Cross-section stations must strictly increase.")
            v_cut = prismoidal_volume(s1.cut_area_m2, sm.cut_area_m2, s2.cut_area_m2, length)
            v_fill = prismoidal_volume(s1.fill_area_m2, sm.fill_area_m2, s2.fill_area_m2, length)
            total_cut += v_cut
            total_fill += v_fill
            total_len += length
            intervals.append(
                EarthworksIntervalVolume(
                    start_station_m=s1.station_m,
                    end_station_m=s2.station_m,
                    start_label=s1.station_label,
                    end_label=s2.station_label,
                    length_m=round(length, 4),
                    method="PRISMOIDAL",
                    cut_volume_m3=round(v_cut, 4),
                    fill_volume_m3=round(v_fill, 4),
                    net_volume_m3=round(v_cut - v_fill, 4),
                )
            )
    else:
        for i in range(len(sec_results) - 1):
            s1, s2 = sec_results[i], sec_results[i + 1]
            length = s2.station_m - s1.station_m
            if length < 0:
                raise GeometryValidationError("Cross-section stations must be non-decreasing.")
            v_cut = average_end_area_volume(s1.cut_area_m2, s2.cut_area_m2, length)
            v_fill = average_end_area_volume(s1.fill_area_m2, s2.fill_area_m2, length)
            total_cut += v_cut
            total_fill += v_fill
            total_len += length
            intervals.append(
                EarthworksIntervalVolume(
                    start_station_m=s1.station_m,
                    end_station_m=s2.station_m,
                    start_label=s1.station_label,
                    end_label=s2.station_label,
                    length_m=round(length, 4),
                    method="AVERAGE_END_AREA",
                    cut_volume_m3=round(v_cut, 4),
                    fill_volume_m3=round(v_fill, 4),
                    net_volume_m3=round(v_cut - v_fill, 4),
                )
            )

    return EarthworksResult(
        sections=sec_results,
        intervals=intervals,
        total_length_m=round(total_len, 4),
        total_cut_volume_m3=round(total_cut, 4),
        total_fill_volume_m3=round(total_fill, 4),
        net_earthworks_m3=round(total_cut - total_fill, 4),
    )
