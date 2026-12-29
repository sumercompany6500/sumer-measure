# Sumer Measure — Intelligent Engineering Survey & Measurement System

**سومر ميجر — نظام المساحة والذرعة الهندسية الذكي**

Sumer Measure is a production-oriented engineering measurement and construction quantity management platform built for civil contractors, site engineers, land surveyors, and quantity surveyors.

---

## Initial Engineering Deliverables (1–9)

1. [01. Technical Feasibility Study](docs/01-technical-feasibility-study.md)
2. [02. Hardware Compatibility Matrix](docs/02-hardware-compatibility-matrix.md)
3. [03. Recommended System Architecture](docs/03-system-architecture.md)
4. [04. Technology & Dependency Selection (License-Audited)](docs/04-technology-and-dependency-selection.md)
5. [05. Database Schema Design](docs/05-database-schema.md) — [PostgreSQL+PostGIS DDL](database/postgres_postgis_schema.sql) | [Offline SQLite DDL](database/sqlite_offline_schema.sql)
6. [06. Measurement & Calculation Engine Design](docs/06-measurement-engine-design.md)
7. [07. User Interface Wireframes (Arabic RTL / English LTR)](docs/07-ui-wireframes.md)
8. [08. Accuracy Validation Strategy](docs/08-accuracy-validation-strategy.md)
9. [09. Six-Phase Development Roadmap](docs/09-development-roadmap.md)

---

## Deliverable 10 — Working Phase 1 Implementation

### Modules Included
- **`packages/calc-engine` (`sumer_calc`)**: Standalone deterministic engineering calculation engine (zero UI, zero DB, zero AI/LLM math) — smart variable-spacing linear sidewalk area, curved annular intervals, 2D/3D geometry, Shoelace + holes, earthworks cut/fill, `pyproj` WGS84↔UTM geodesic projections, all 20 construction quantity surveying modules, and 4-tier QC accuracy gating.
- **`services/api` (`sumer_api`)**: FastAPI REST service, SQLite offline mirror (PostgreSQL+PostGIS ready), full project hierarchy (`Company → Project → District → Street → Side → Session → Stations → Exclusions → BOQ → Approvals → Revisions`), idempotent offline sync push/conflict detection, and 6 engineering exporters (`XLSX` with live formulas, Arabic/English `PDF`, layered AutoCAD `DXF`, RFC 7946 `GeoJSON`, UTF-8 BOM `CSV`, and 2D dimensioned `SVG`).
- **`apps/web`**: Next.js 15 + TypeScript Engineering Dashboard with **Arabic RTL primary + English LTR toggle**, editable 2D plan canvas, BOQ calculator, calibration/QC panel, and one-click CAD/report downloads.

---

## Quick Start & Verification

### 1. Run All Deterministic Engine & API/Export Tests
```bash
.venv/bin/pytest -v packages/calc-engine/tests services/api/tests
```

### 2. Start Backend API (port 8000)
```bash
.venv/bin/uvicorn sumer_api.main:app --host 127.0.0.1 --port 8000
```

### 3. Start Web Engineering Dashboard (port 3000)
```bash
cd apps/web && npm run dev
```
