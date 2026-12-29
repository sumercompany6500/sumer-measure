# 03. Recommended System Architecture — Sumer Measure

## 1. Architectural Principles

1. **Strict Separation of Concerns:** The deterministic **Engineering Calculation Engine** (`packages/calc-engine`) has zero dependency on UI frameworks, mobile OS APIs, databases, or LLMs. It can be imported directly by backend services, CLI validation scripts, or compiled/mirrored for offline mobile verification.
2. **Offline-First Field Resilience:** Mobile clients (Android Kotlin & iOS Swift) write every measurement event to a local **SQLite** database immediately and replicate to the central **PostgreSQL + PostGIS** server via an idempotent delta-sync protocol with conflict detection.
3. **Provenance & Auditability:** Raw sensor observations (AR points, laser readings, RTK NMEA records, manual entries) are stored **immutably** alongside derived calculated quantities, revision history, and approval signatures.
4. **Geospatial Integrity:** All coordinates store their explicit SRID/CRS (`EPSG:4326` for raw WGS84 GNSS, projected UTM e.g. `EPSG:32638` or local engineering CRS for metric engineering geometry).
5. **Human-in-the-Loop AI:** Computer vision models (Phase 4) output **Draft Boundary Suggestions** with confidence masks. No AI output enters BOQ quantities until explicitly reviewed, edited, and approved by an engineer.

---

## 2. High-Level System Architecture

```mermaid
flowchart TB
    subgraph Field["Field Clients (Offline-First)"]
        AND["Android App\nKotlin + ARCore + BLE + NMEA\nLocal SQLite + Sync Queue"]
        IOS["iOS App\nSwift + ARKit/LiDAR/RoomPlan\nLocal SQLite + Sync Queue"]
        EXT["External Hardware\nBLE Laser (DISTO/GLM)\nRTK GNSS Rover (NMEA/NTRIP)"]
        EXT --> AND
        EXT --> IOS
    end

    subgraph Web["Engineering Office Dashboard"]
        NEXT["Next.js + TypeScript\nArabic RTL / English LTR\n2D Plan Editor • BOQ • QC • Exports"]
    end

    subgraph Backend["Sumer Measure Backend Services"]
        API["FastAPI REST + OpenAPI Gateway\nAuth/RBAC • Hierarchy • Sessions • Sync • Approval"]
        CALC["Deterministic Engineering Calculation Engine\n(sumer_calc — Zero UI, Zero AI)\nSidewalk • Polygons • Earthworks • Geodesy • BOQ • QC"]
        EXP["Document & CAD Export Engine\nExcel (openpyxl) • PDF (ReportLab)\nDXF (ezdxf) • GeoJSON • CSV • SVG"]
        CV["CV / AI Worker Service (Phase 4-5)\nOpenCV • SAM 2 • RT-DETR • SfM\nAsync GPU Queue (Advisory Only)"]
    end

    subgraph Storage["Data & Object Storage"]
        PG[("PostgreSQL 16 + PostGIS 3.4\nHierarchy • Geometry • Audit • Revisions")]
        OBJ[("Object Storage (S3/MinIO)\nSite Photos • Videos • Point Clouds • Exports")]
    end

    subgraph ERP["Enterprise Integration (Phase 6)"]
        SUMER["Sumer ERP & Sumer Construction\nBOQ Sync • IPC / Progress Billing • Cost Control"]
    end

    AND <-->|"HTTPS Delta Sync\n(Idempotent Outbox)"| API
    IOS <-->|"HTTPS Delta Sync\n(Idempotent Outbox)"| API
    NEXT <-->|"REST / JSON"| API
    API --> CALC
    API --> EXP
    API --> PG
    API --> OBJ
    API -.->|"Async Draft Jobs"| CV
    CV -.->|"Unverified Suggestions"| API
    API -.->|"Webhooks / REST"| SUMER
```

---

## 3. Modular Monorepo Layout

```text
sumer-measure/
├── docs/                           # Architecture, feasibility, hardware, wireframes, QC strategy
├── database/
│   ├── postgres_postgis_schema.sql # Production PostGIS DDL
│   └── sqlite_offline_schema.sql   # Mobile/Edge offline SQLite DDL
├── packages/
│   └── calc-engine/                # Standalone Python package `sumer_calc` (zero UI/DB/AI deps)
├── services/
│   ├── api/                        # FastAPI service + exporters (XLSX, PDF, DXF, GeoJSON, CSV, SVG)
│   └── cv-worker/                  # Phase 4-5 OpenCV / SAM 2 / RT-DETR / SfM worker (planned)
├── apps/
│   ├── web/                        # Next.js + TypeScript Arabic RTL/English LTR Dashboard
│   ├── android/                    # Phase 2 Native Kotlin + ARCore + BLE/NMEA app (planned)
│   └── ios/                        # Phase 2 Native Swift + ARKit/LiDAR/RoomPlan app (planned)
└── validation/                     # Reference benchmarks & field accuracy validation harness
```

---

## 4. Offline Synchronization & Conflict Handling

- **Local Persistence:** Every field mutation appends to `sync_outbox` with a UUIDv7 `client_mutation_id`, entity type, base `server_version`, and JSON payload.
- **Idempotency:** Backend deduplicates by `client_mutation_id`; retrying over flaky 3G/4G never duplicates stations or sessions.
- **Conflict Resolution Policy:**
  - *Append-only records* (photos, calibration checks, revision snapshots): automatic merge.
  - *Station edits on the same session by two engineers*: server detects `client_base_version < current_server_version`, stores incoming payload as a **Pending Conflict Revision** (never silently overwriting field data!), and flags the session for senior engineer merge in the Web Dashboard.
- **Approved Session Immutability:** Once a session reaches `ENGINEER_APPROVED`, direct edits are rejected (`409 Conflict`). Any post-approval change must create a new numbered **Revision** (`revision_number + 1`) preserving the signed snapshot.

---

## 5. Security, Auditability & Multi-Tenancy

- Hierarchical tenant isolation at the `company_id` boundary across all queries and exports.
- Role-Based Access Control (RBAC): `FIELD_ENGINEER`, `SURVEYOR`, `QUANTITY_SURVEYOR`, `SENIOR_APPROVER`, `COMPANY_ADMIN`.
- Every approval transition writes an immutable record in `approval_history` capturing `actor_id`, `previous_status`, `new_status`, `accuracy_class`, `tolerance_check_passed`, `notes`, and UTC timestamp.
