# 01. Technical Feasibility Study — Sumer Measure

## 1. Executive Summary

**Sumer Measure** is a multidisciplinary field engineering measurement and construction quantity management platform targeting civil contractors, municipal roadworks, site engineers, land surveyors, and quantity surveyors. Unlike consumer "camera ruler" apps, Sumer Measure enforces engineering provenance, deterministic mathematical calculation, geospatial coordinate integrity, device-capability gating, and auditable four-tier accuracy classification.

This study evaluates the technical feasibility, real-world physical limitations, and engineering mitigations across all six target capability domains.

---

## 2. Technology Evaluation & Physical Constraints

### 2.1 Augmented Reality (Google ARCore & Apple ARKit / RoomPlan)

| Technology | Capabilities | Verified Real-World Limits | Engineering Verdict |
|---|---|---|---|
| **Google ARCore (Android)** | 6-DoF VIO/SLAM, Horizontal/Vertical Plane Detection, Depth API & Raw Depth API (>85% active ARCore devices as of Nov 2026), Geospatial API | Monocular VIO suffers **scale drift of 1%–5% over 20–50 m walks** without loop closure or external ground control; fails on low-texture asphalt, wet reflections, direct midday sun glare, or rapid camera motion. Raw Depth provides sparse metric estimates with per-pixel confidence maps up to ~5–8 m. | **Feasible for short spans (0.5 m – 8 m width measurements) and local station offsets** when gated by `TrackingState.TRACKING`, Raw Depth confidence threshold (≥ 0.7), and periodic known-distance / GNSS tie-ins. **Not survey-grade alone for 90 m cumulative chainage without drift correction.** |
| **Apple ARKit + LiDAR Scanner (iOS)** | Hardware dToF LiDAR depth mesh, `ARWorldTrackingConfiguration`, `sceneReconstruction`, `raycast` | Hardware LiDAR is **only present on iPhone Pro models (12 Pro–17 Pro) and iPad Pro (2020+)** — standard iPhones lack LiDAR. Maximum effective LiDAR range is **~5.0 meters**; bright outdoor IR sunlight degrades signal-to-noise ratio at >3.5 m. | **High feasibility for widths (0.5 m–4.5 m), curb heights, and wall faces** on Pro devices; non-LiDAR iPhones must gracefully fall back to ARKit plane/feature-point raycasting with elevated uncertainty bounds. |
| **Apple RoomPlan** | Parametric 3D indoor room reconstruction (walls, doors, windows, openings) | Requires iOS 16+ **and LiDAR Scanner**; strictly designed for **indoor architectural spaces**; unsuitable for outdoor streets/sidewalks. | **Feasible specifically for Phase 2/5 indoor building quantity modules** (walls, plastering, painting, tiling, floor areas). |

### 2.2 External Hardware Sensors (Laser Distance Meters & RTK GNSS)

| Instrument Class | Accuracy (Manufacturer Spec) | Integration Path | Engineering Verdict |
|---|---|---|---|
| **Bluetooth Laser Distance Meters (Leica DISTO X3/X4/X6/D2, Bosch GLM 50-27 CG / 100-25 C)** | ±1.0 mm to ±1.5 mm up to 50–200 m (outdoor pointfinder models required in bright sunlight) | BLE GATT services (Leica DISTO BLE profile, Bosch MT-protocol over BLE/RFCOMM) on native Android (`BluetoothGatt`) and iOS (`CoreBluetooth`). | **Highest ROI field upgrade.** Eliminates AR scale error on sidewalk widths and long linear stations; directly elevates measurements to **Field Measured** or **Survey Verified** when calibrated. |
| **Smartphone Internal GNSS** | 3 m – 10 m horizontal CEP (1–3 m dual-frequency L1+L5 in open sky; worse in urban canyons) | Android `FusedLocationProviderClient` / `GnssMeasurement`; iOS `CLLocationManager`. | **Feasible for street/project geo-tagging, rough chainage ordering, and map context.** **NEVER sufficient alone for sidewalk width or billable polygon area.** |
| **External RTK GNSS Receivers (Emlid Reach RS2+/RS3/RX, Trimble, Leica, u-blox ZED-F9P)** | ±1–2 cm horizontal, ±2–3 cm vertical under **RTK FIX** (`GGA` quality=4) via NTRIP/RTCM3 | Direct Bluetooth SPP/BLE NMEA-0183 (`$GNGGA`, `$GNGST`, `$GNRMC`) stream parsing (avoiding lossy OS Mock Location where GST standard deviation fields are stripped) + built-in NTRIP client. | **Feasible and essential for Survey Verified geospatial sidewalks, road corridors, and earthworks.** Must record fix quality (`FIX`/`FLOAT`/`SINGLE`), HDOP, age of differential, and `GST` sigma values per vertex. |

### 2.3 Computer Vision & AI-Assisted Boundary Detection

| Component | Purpose | Licensing & Deployment Feasibility | Engineering Verdict |
|---|---|---|---|
| **OpenCV 4.x (C++/Python/Android/iOS)** | Camera calibration, lens undistortion, Canny/LSD curb-edge detection, homography, PnP, SfM preprocessing | **Apache 2.0** (permissive commercial use). Lightweight on-device. | **Core dependency** for deterministic CV utilities and edge snapping. |
| **Meta SAM 2 / SAM 2.1 (Hiera-Tiny/Small)** | Promptable segmentation of sidewalks, curbs, manholes, tree pits, driveways | **Apache 2.0** (code + checkpoints). Heavy on mobile (~40M+ params for Tiny); suitable for backend GPU or high-end on-device CoreML/NNAPI async post-capture. | **Feasible for Phase 4 interactive boundary extraction** (tap-to-segment + mandatory engineer review/edit). |
| **RF-DETR / RT-DETR (Apache 2.0) vs. Ultralytics YOLO (AGPL-3.0)** | Real-time detection of manholes, trees, utility poles, curbstones, obstacles | **CRITICAL LICENSE FINDING:** Ultralytics YOLOv5/v8/v11/v26 are **AGPL-3.0** (copyleft requiring open-sourcing SaaS/apps or paying Enterprise license). **RF-DETR / RT-DETR** (Apache 2.0) or **YOLOX** (Apache 2.0) are safe for proprietary commercial products. | **Adopt Apache 2.0 models (RT-DETR / RF-DETR + SAM 2)** exported via ONNX Runtime / LiteRT / CoreML. Never silently accept AI polygons as surveyed geometry. |
| **Depth Anything V2 Small** | Monocular relative depth prior on non-depth devices | **Small checkpoint is Apache 2.0** (Base/Large/Giant are **CC-BY-NC-4.0**, non-commercial — prohibited for commercial SaaS!). Produces **relative (affine-invariant) depth**, NOT absolute metric scale without calibration. | **Strictly advisory/segmentation aid only**; never emit uncalibrated monocular AI depth as metric survey dimensions. |

### 2.4 Photogrammetry & Structure from Motion (Phase 5)

- **OpenSfM (BSD-2)** / **COLMAP (BSD-3)** / **OpenMVS (AGPL — watch license!)** / **Apple Object Capture (PhotogrammetrySession on macOS/iOS)**.
- **Feasibility:** Server-side SfM reconstruction from overlapping site photos with Ground Control Points (GCPs) or known scale bars achieves 1–3 cm accuracy for trenches, stockpiles, and complex junctions. Must run asynchronously on backend GPU workers; never claim real-time on-device survey-grade SfM.

---

## 3. Critical Engineering Risks & Mitigations

| Risk | Severity | Technical Mitigation |
|---|---|---|
| **AR VIO Drift over 90 m Sidewalk** | Critical | Decompose long sidewalks into **width stations** measured locally (<5 m) paired with distance wheel / laser / RTK / calibrated chainage; trigger drift warning when AR trajectory exceeds 15 m without reference tie-in. |
| **Planar Lat/Lon Area Distortion** | Critical | **Hard architectural rule:** All geospatial calculations project WGS84 (`EPSG:4326`) to the local **UTM zone** (e.g., `EPSG:32638` for Baghdad/Iraq) or project-defined local TM/CRS via `pyproj` / PostGIS `ST_Transform`, or use WGS84 ellipsoidal geodesic area (`pyproj.Geod`). |
| **LLM Numerical Hallucination** | Critical | Zero LLM involvement in any numerical calculation. All areas, volumes, deductions, and BOQ totals execute in a pure, deterministic, unit-tested mathematical engine (`sumer_calc`). |
| **False Accuracy Claims** | High | Every measurement stores `measurement_method`, `accuracy_class` (`ESTIMATED`, `FIELD_MEASURED`, `SURVEY_VERIFIED`, `ENGINEER_APPROVED`), `uncertainty_m` / `uncertainty_pct`, and `device_capabilities`. UI and reports visibly badge estimated vs. verified data. |
| **Offline Field Loss of Work** | High | Mobile stores every station, point, photo, and calibration record immediately in local **SQLite** with WAL journaling and an idempotent outbox sync queue (`client_revision`, `server_revision`, deterministic conflict resolution). |
| **Copyleft License Contamination** | High | Enforce automated license allowlist (MIT, Apache-2.0, BSD-2/3, ISC, PostgreSQL). Block AGPL/GPL/CC-BY-NC dependencies from production builds. |

---

## 4. Feasibility Conclusion

Sumer Measure is **fully feasible as a production engineering platform** when built incrementally across 6 phases, starting with a rock-solid deterministic engineering calculation engine, geospatial CRS discipline, multi-method data ingestion (Manual → Laser/AR → RTK GNSS → AI-assisted → Photogrammetry), and strict QC classification.
