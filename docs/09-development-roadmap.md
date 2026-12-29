# 09. Development Roadmap — Sumer Measure

Sumer Measure is delivered incrementally across **six gated engineering phases**. Each phase must pass automated math, integration, and field validation tests before advancing.

---

## Phase 1 — Core Engineering Engine, Sidewalk Measurement, Storage & Reports *(Implemented Now)*

- **Deliverables:**
  1. Standalone deterministic calculation engine (`packages/calc-engine`, `sumer_calc`) covering:
     - Smart variable-spacing linear sidewalk measurement (trapezoidal, curved annular, multi-segment, sudden setbacks, polygon mode).
     - General 2D/3D geometry (Shoelace, polygon holes/exclusions, polyline, curved boundary, horizontal projected vs. actual 3D surface area, angles).
     - Earthworks (cross-sections, average-end-area, prismoidal volumes, cut/fill balance).
     - Geospatial engine (`pyproj` WGS84 ↔ Auto-UTM / local engineering CRS, ellipsoidal geodesic area).
     - Construction Quantity Surveying engine (all 20 civil/architectural work-item modules with configurable units, formulas, specs, and deduction rules).
     - Quality control & 4-tier accuracy classification + uncertainty propagation + calibration check + tolerance checks.
  2. Production PostgreSQL + PostGIS DDL & Offline SQLite mirror + outbox sync DDL.
  3. FastAPI Backend Service (`services/api`) with full Company → Project → District → Street → Side → Session → Stations → Exclusions → BOQ → Approvals → Revisions CRUD + offline delta sync endpoint.
  4. Professional Export & Drawing Suite: Excel (`.xlsx`), PDF (`.pdf` with Arabic/English support), AutoCAD DXF (`.dxf`), GeoJSON (`.geojson`), UTF-8 BOM CSV (`.csv`), and editable 2D Engineering Plan SVG.
  5. Next.js + TypeScript Engineering Dashboard (`apps/web`) with **Arabic RTL primary + English LTR switch**, interactive sidewalk station editor, live 2D dimensioned plan editor, BOQ manager, calibration/QC panel, and one-click exports.
  6. Comprehensive automated test suite (`pytest` math, geometry, geodesic, QC, API, and export verification).

---

## Phase 2 — Native Mobile Field Apps (Android Kotlin ARCore & iOS Swift ARKit/LiDAR/RoomPlan)

- **Android (`apps/android`):** Kotlin, Jetpack Compose (Arabic RTL), ARCore SDK + Raw Depth API, `TrackingState` lock, device capability detection, local Room SQLite + background WorkManager delta sync, BLE GATT drivers for Leica DISTO & Bosch GLM laser distance meters.
- **iOS (`apps/ios`):** SwiftUI (Arabic RTL), ARKit + RealityKit + LiDAR scene mesh raycasting, gated Apple RoomPlan indoor scanner, GRDB SQLite offline sync, CoreBluetooth laser meter drivers.
- **Validation Gate:** Tracking-loss lock tests, sensor-failure tests, offline crash-recovery tests, and physical reference distance benchmarks across Tier 0–4 devices.

---

## Phase 3 — Geospatial Mapping, RTK GNSS & Survey Control Points

- Direct Bluetooth SPP/BLE NMEA-0183 (`$GNGGA`, `$GNGST`, `$GNRMC`) rover integration (Emlid Reach, u-blox ZED-F9P, Trimble, Leica) + built-in NTRIP v1/v2 RTCM3 caster client.
- Interactive offline-capable MapLibre GL JS / native vector map layer with WGS84 ↔ UTM ↔ Local Grid transformation and Survey Control Point tie-in workflow.
- Total Station CSV / DXF / LandXML import and coordinate-based polygon sidewalk computation.

---

## Phase 4 — AI-Assisted Boundary Detection (Human-in-the-Loop)

- Commercial-safe Apache 2.0 CV pipeline (`services/cv-worker`): OpenCV edge/curb extraction + RT-DETR / RF-DETR obstacle detection (manholes, trees, utility poles, driveways) + SAM 2 promptable sidewalk boundary segmentation.
- Interactive review/edit UI on mobile and web: every AI boundary or exclusion enters as `is_ai_suggested = true, engineer_approved = false` until explicitly reviewed, edited, and approved.

---

## Phase 5 — Photogrammetry, 3D Reconstruction & Advanced Surveying

- Guided site photo/video capture with overlap telemetry and Ground Control Point (GCP) tagging.
- Asynchronous server-side Structure from Motion (COLMAP / OpenSfM) generating scaled 3D point clouds, orthophotos, and stockpile/excavation mesh volumes.
- 3D WebGL viewer integrated into the Web Dashboard.

---

## Phase 6 — Enterprise Integration (Sumer ERP & Sumer Construction)

- Bidirectional REST/Webhook connectors syncing Company/Project/BOQ catalogs from **Sumer ERP**.
- Automated export of `ENGINEER_APPROVED` quantity certificates into **Sumer Construction** Interim Payment Certificates (IPCs), subcontractor progress billing, and material variance dashboards.
