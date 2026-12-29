# 04. Technology and Dependency Selection — Sumer Measure

Every dependency below was audited for **purpose, compatibility, active maintenance, security posture, and commercial-safe licensing** before adoption.

---

## 1. Core Stack Evaluation & Selection

| Layer | Selected Technology | Alternatives Evaluated | Selection Rationale |
|---|---|---|---|
| **Calculation Engine** | **Python 3.12 (`sumer_calc`) + `pyproj` + `shapely`** | TypeScript (Turf.js), Rust, C++ | Python pairs exact IEEE-754/Decimal engineering math with industry-standard C-backed PROJ (`pyproj`) and GEOS (`shapely`), seamless sharing with CAD (`ezdxf`), Excel (`openpyxl`), and Phase 4–5 OpenCV/ML pipelines. |
| **Backend API** | **Python FastAPI + Pydantic v2 + SQLAlchemy 2** | NestJS (TypeScript), Django, Go | Strict Pydantic schema validation, automatic OpenAPI 3.1 docs, native integration with `sumer_calc` and `ezdxf`/`openpyxl`/`reportlab`, async I/O for sync & exports. |
| **Primary Database** | **PostgreSQL 16 + PostGIS 3.4** | MySQL Spatial, MongoDB, SpatiaLite-only | PostGIS is the civil/GIS gold standard: native 2D/3D geometries (`POLYGON Z`, `LINESTRING Z`), exact `ST_Transform`, `ST_Area(geography)`, spatial GiST indexing, and ACID transactional audit trails. |
| **Offline Local DB** | **SQLite 3 (WAL mode)** | Realm, PouchDB, Hive | Zero-dependency, battle-tested on Android (Room), iOS (GRDB), and desktop/edge; identical relational model to PostgreSQL with WKT/GeoJSON geometry columns. |
| **Web Dashboard** | **Next.js 15 (App Router) + TypeScript 5 + Tailwind CSS** | Vue/Nuxt, Angular, SvelteKit | Preferred stack; mature RTL (`dir="rtl"`) logical CSS support (`ms-*`, `me-*`, `ps-*`, `pe-*`), fast SVG CAD rendering, strong TypeScript contracts. |
| **Android Mobile (Ph. 2)** | **Native Kotlin + Google ARCore SDK + CameraX + Room** | Flutter + AR plugin, React Native | Direct zero-overhead access to ARCore Raw Depth API, `TrackingState`, camera intrinsics, Android BLE GATT, and raw NMEA Bluetooth sockets. |
| **iOS Mobile (Ph. 2)** | **Native Swift + ARKit + RealityKit + RoomPlan + GRDB** | Flutter, Unity AR Foundation | Native access to LiDAR `ARMeshAnchor`, `RoomCaptureSession`, `CoreBluetooth`, and `CoreLocation` without 50+ MB game-engine overhead. |

---

## 2. Verified Dependency Audit Matrix

### Phase 1 Production Dependencies (Backend, Engine & Exporters)

| Package | Purpose | License | Maintenance & Security Status |
|---|---|---|---|
| `fastapi` | REST API framework + OpenAPI | MIT | Active, widely audited |
| `uvicorn[standard]` | ASGI production server | BSD-3-Clause | Active |
| `pydantic` (>=2.7) | Strict runtime schema validation | MIT | Active (Rust core) |
| `sqlalchemy` (>=2.0) | ORM & SQL abstraction (PostgreSQL + SQLite) | MIT | Active, mature |
| `pyproj` (>=3.6) | PROJ coordinate transformations (WGS84 ↔ UTM / Local CRS) & WGS84 Geod | MIT (wraps PROJ MIT) | Official PyProj binding |
| `shapely` (>=2.0) | Validated 2D geometry, polygon with holes, union/difference, validity checks | BSD-3-Clause (wraps GEOS LGPL) | Industry standard GIS geometry |
| `ezdxf` (>=1.3) | AutoCAD DXF R2010–R2018 generation with layers, polylines, dimensions, MTEXT | MIT | Actively maintained, zero AutoCAD license required |
| `openpyxl` (>=3.1) | Styled Excel (`.xlsx`) quantity sheets with live formulas & RTL worksheet support | MIT | Active, widely used |
| `reportlab` (>=4.2) | Deterministic PDF engineering report generation | BSD-3-Clause | Active, mature |
| `arabic-reshaper` & `python-bidi` | Arabic glyph shaping & BiDi ordering for PDF reports | MIT / LGPL-3.0 (dynamic lib) | Standard for ReportLab Arabic PDF rendering |
| `pytest` + `httpx` | Deterministic math, geometry, tolerance, and API integration tests | MIT / BSD-3-Clause | Standard Python test suite |

### Phase 1 Frontend Dependencies (Web Dashboard)

| Package | Purpose | License | Maintenance & Security Status |
|---|---|---|---|
| `next` (15.x) | React framework & routing | MIT | Official Vercel release |
| `react` / `react-dom` (19.x) | UI library | MIT | Official Meta release |
| `typescript` (5.x) | Static type safety | Apache-2.0 | Official Microsoft release |
| `tailwindcss` (3.4/4.x) | Logical RTL/LTR styling | MIT | Active |
| `lucide-react` | Crisp engineering iconography | ISC | Active, tree-shakeable |

### Phase 2–5 Evaluated Dependencies (Pre-Screened Licenses)

| Package / Model | Phase | License | Verdict |
|---|---|---|---|
| `com.google.ar:core` (ARCore SDK) | Phase 2 | Apache-2.0 | **Approved** (Official Google SDK) |
| Apple ARKit / RoomPlan | Phase 2 | Apple SDK License | **Approved** (Official Apple SDK) |
| `opencv-python-headless` / OpenCV Android/iOS | Phase 4 | Apache-2.0 | **Approved** |
| Meta `SAM 2` / `SAM 2.1` | Phase 4 | Apache-2.0 (checkpoints + code) | **Approved** |
| `RT-DETR` / `RF-DETR` (Apache 2.0) | Phase 4 | Apache-2.0 | **Approved** (Commercial-safe alternative to Ultralytics YOLO) |
| `Depth-Anything-V2-Small` ONLY | Phase 4 | Apache-2.0 | **Conditional** (Advisory only; Base/Large/Giant **REJECTED** due to CC-BY-NC-4.0) |
| Ultralytics YOLOv8/v11/v26 | Phase 4 | **AGPL-3.0** | **REJECTED for proprietary core** unless commercial Enterprise license is purchased |
| COLMAP / OpenSfM | Phase 5 | BSD-3 / BSD-2 | **Approved** for backend SfM reconstruction |
| OpenMVS | Phase 5 | **AGPL-3.0** | **REJECTED** unless commercially licensed |

---

## 3. Dependency Hygiene Policy

1. Pin major/minor version ranges in `pyproject.toml` and `package.json`.
2. Zero unverified community forks or wrapper scripts.
3. Run `pip-audit` / `npm audit` in CI before every release.
4. Keep `packages/calc-engine` strictly minimal (`pydantic`, `pyproj`, `shapely`) so it remains auditable by civil engineers and QA.
