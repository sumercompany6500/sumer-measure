"""Real OpenCV 5.x Computer Vision Analysis Router — Edge, Corner & Physical Object Detection.

STRICT ENGINEERING POLICY:
- Uses genuine OpenCV image processing (CLAHE, Canny, Shi-Tomasi corners, contours, minAreaRect).
- NEVER fabricates metric dimensions without an explicit user-supplied calibration scale (pixels_per_meter).
- Every detected object/boundary is returned with `provenance = "ESTIMATED_GEOMETRY"` and
  `engineer_approved = False` so engineers always review, edit, and approve before saving to BOQ.
"""

from __future__ import annotations

import base64
import math
from typing import Any

import cv2
import numpy as np
from fastapi import APIRouter, HTTPException
from pydantic import BaseModel, Field

router = APIRouter(prefix="/api/vision", tags=["computer-vision"])


class VisionAnalyzeRequest(BaseModel):
    image_base64: str = Field(..., description="Base64-encoded PNG/JPEG image (with or without data URI prefix).")
    pixels_per_meter: float | None = Field(
        default=None,
        gt=0.0,
        description="Optional calibrated scale (px/m) from a known reference object or AR depth plane. If omitted, metric dimensions are NOT fabricated.",
    )
    assumed_height_m: float | None = Field(
        default=None,
        ge=0.0,
        description="Optional height/thickness (m) measured via AR/tape to compute 3D volume & total surface area.",
    )
    min_contour_area_px: float = Field(default=600.0, ge=50.0)


def _decode_image(image_b64: str) -> np.ndarray:
    raw = image_b64.split(",", 1)[1] if "," in image_b64 else image_b64
    try:
        data = base64.b64decode(raw)
    except Exception as exc:
        raise HTTPException(status_code=400, detail="Invalid base64 image payload.") from exc
    arr = np.frombuffer(data, dtype=np.uint8)
    img = cv2.imdecode(arr, cv2.IMREAD_COLOR)
    if img is None:
        raise HTTPException(status_code=400, detail="Could not decode PNG/JPEG image bytes.")
    return img


def _classify_shape(vertices: int, aspect_ratio: float, circularity: float) -> tuple[str, str]:
    if circularity >= 0.80:
        return "دائري (منهول / أنبوب)", "Circular Object (Manhole / Pipe)"
    if vertices == 4:
        if 1.7 <= aspect_ratio <= 3.6:
            return "مستطيل إنشائي (طابوقة / قالب رصيف)", "Rectangular Block (Brick / Curbstone)"
        if aspect_ratio < 1.25:
            return "مربع (صندوق / بلاطة / حوض)", "Square Object (Box / Tile / Pit)"
        return "مستطيل (صندوق / لوح / مقطع)", "Rectangular Object (Box / Panel)"
    if vertices == 3:
        return "مثلث", "Triangular Region"
    return "شكل غير منتظم (مضلع)", "Irregular Polygon Boundary"


@router.post("/analyze")
def analyze_construction_image(payload: VisionAnalyzeRequest) -> dict[str, Any]:
    """Run real OpenCV edge, corner, and object boundary detection on a site photo."""
    img = _decode_image(payload.image_base64)
    img_h, img_w = img.shape[:2]

    # 1. Grayscale + CLAHE illumination normalization (handles harsh outdoor sunlight/shadows)
    gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    clahe = cv2.createCLAHE(clipLimit=2.2, tileGridSize=(8, 8))
    norm = clahe.apply(gray)
    blurred = cv2.bilateralFilter(norm, d=7, sigmaColor=50, sigmaSpace=50)

    # 2. Adaptive Otsu-guided Canny edges + morphological closing
    median_val = float(np.median(blurred))
    lower = int(max(15, 0.66 * median_val))
    upper = int(min(255, max(lower + 30, 1.33 * median_val)))
    edges = cv2.Canny(blurred, lower, upper)
    kernel = cv2.getStructuringElement(cv2.MORPH_RECT, (5, 5))
    closed = cv2.morphologyEx(edges, cv2.MORPH_CLOSE, kernel)

    # 3. Shi-Tomasi corner detection for reticle/vertex snapping
    corners_raw = cv2.goodFeaturesToTrack(
        blurred,
        maxCorners=40,
        qualityLevel=0.04,
        minDistance=max(12, min(img_w, img_h) // 25),
    )
    corners: list[dict[str, float]] = []
    if corners_raw is not None:
        for pt in corners_raw.reshape(-1, 2):
            corners.append(
                {
                    "x_px": round(float(pt[0]), 2),
                    "y_px": round(float(pt[1]), 2),
                    "x_norm": round(float(pt[0]) / img_w, 4),
                    "y_norm": round(float(pt[1]) / img_h, 4),
                }
            )

    # 4. External contour extraction + Douglas-Peucker polygon + minAreaRect object sizing
    contours, _ = cv2.findContours(closed, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    max_frame_area = float(img_w * img_h) * 0.92
    detected_objects: list[dict[str, Any]] = []

    ppm = payload.pixels_per_meter

    for idx, cnt in enumerate(sorted(contours, key=cv2.contourArea, reverse=True)[:12]):
        area_px = float(cv2.contourArea(cnt))
        if area_px < payload.min_contour_area_px or area_px > max_frame_area:
            continue

        perim_px = float(cv2.arcLength(cnt, True))
        if perim_px <= 1e-6:
            continue
        circularity = 4.0 * math.pi * area_px / (perim_px * perim_px)

        approx = cv2.approxPolyDP(cnt, 0.025 * perim_px, True)
        poly_pts = [
            {
                "x_px": round(float(p[0][0]), 2),
                "y_px": round(float(p[0][1]), 2),
                "x_norm": round(float(p[0][0]) / img_w, 4),
                "y_norm": round(float(p[0][1]) / img_h, 4),
            }
            for p in approx
        ]

        rect = cv2.minAreaRect(cnt)
        (cx, cy), (rw, rh), angle_deg = rect
        long_px = max(float(rw), float(rh))
        short_px = min(float(rw), float(rh))
        aspect = (long_px / short_px) if short_px > 1e-3 else 1.0
        box_pts_raw = cv2.boxPoints(rect)
        box_norm = [
            {"x_norm": round(float(p[0]) / img_w, 4), "y_norm": round(float(p[1]) / img_h, 4)}
            for p in box_pts_raw
        ]

        label_ar, label_en = _classify_shape(len(poly_pts), aspect, circularity)

        metric_est: dict[str, Any] | None = None
        if ppm is not None:
            length_m = long_px / ppm
            width_m = short_px / ppm
            perim_m = perim_px / ppm
            area_m2 = area_px / (ppm * ppm)
            metric_est = {
                "length_m": round(length_m, 4),
                "width_m": round(width_m, 4),
                "perimeter_m": round(perim_m, 4),
                "surface_area_m2": round(area_m2, 4),
            }
            if payload.assumed_height_m is not None and payload.assumed_height_m > 0:
                h = payload.assumed_height_m
                metric_est["height_m"] = round(h, 4)
                metric_est["estimated_volume_m3"] = round(area_m2 * h, 5)
                metric_est["estimated_total_surface_m2"] = round(2.0 * area_m2 + perim_m * h, 4)

        detected_objects.append(
            {
                "id": f"obj-{idx + 1}",
                "label_ar": label_ar,
                "label_en": label_en,
                "vertices_count": len(poly_pts),
                "aspect_ratio": round(aspect, 3),
                "circularity": round(circularity, 3),
                "angle_deg": round(float(angle_deg), 2),
                "center_norm": {"x": round(float(cx) / img_w, 4), "y": round(float(cy) / img_h, 4)},
                "area_px": round(area_px, 1),
                "perimeter_px": round(perim_px, 1),
                "length_px": round(long_px, 1),
                "width_px": round(short_px, 1),
                "polygon": poly_pts,
                "oriented_bbox": box_norm,
                "metric_estimate": metric_est,
                "provenance": "ESTIMATED_GEOMETRY",
                "engineer_approved": False,
            }
        )

    return {
        "engine": f"OpenCV {cv2.__version__}",
        "image_width_px": img_w,
        "image_height_px": img_h,
        "calibrated_scale_ppm": ppm,
        "calibration_notice": (
            "Metric estimates derived from supplied pixels_per_meter scale; review & verify before billing."
            if ppm is not None
            else "No calibration scale supplied — pixel boundaries returned without fabricated metric dimensions."
        ),
        "corners_detected": len(corners),
        "corners": corners,
        "objects_detected": len(detected_objects),
        "objects": detected_objects,
    }
