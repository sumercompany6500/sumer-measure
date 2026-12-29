# 05. Database Schema Design — Sumer Measure

Sumer Measure uses a dual-schema strategy:
- **Central Production Database:** PostgreSQL 16 + PostGIS 3.4 ([`postgres_postgis_schema.sql`](file:///home/antigravity/sumer-measure/database/postgres_postgis_schema.sql))
- **Mobile / Edge Local Database:** SQLite 3 with WAL mode and offline outbox sync queue ([`sqlite_offline_schema.sql`](file:///home/antigravity/sumer-measure/database/sqlite_offline_schema.sql))

---

## 1. Entity-Relationship Diagram

```mermaid
erDiagram
    COMPANIES ||--o{ PROJECTS : owns
    COMPANIES ||--o{ USERS : employs
    PROJECTS ||--o{ DISTRICTS : contains
    PROJECTS ||--o{ SURVEY_CONTROL_POINTS : references
    DISTRICTS ||--o{ STREETS : contains
    STREETS ||--o{ STREET_SIDES : has
    STREET_SIDES ||--o{ MEASUREMENT_SESSIONS : records
    MEASUREMENT_SESSIONS ||--o{ SIDEWALK_STATIONS : contains
    MEASUREMENT_SESSIONS ||--o{ GEOMETRY_POINTS : captures
    MEASUREMENT_SESSIONS ||--o{ EXCLUSION_ZONES : deducts
    MEASUREMENT_SESSIONS ||--o{ QUANTITY_ITEMS : calculates
    MEASUREMENT_SESSIONS ||--o{ MEDIA_ATTACHMENTS : attaches
    MEASUREMENT_SESSIONS ||--o{ CALIBRATION_RECORDS : verifies
    MEASUREMENT_SESSIONS ||--o{ APPROVAL_HISTORY : audits
    MEASUREMENT_SESSIONS ||--o{ SESSION_REVISIONS : snapshots
    WORK_ITEM_CATALOG ||--o{ QUANTITY_ITEMS : defines
```

---

## 2. Core Hierarchy Mapping

1. **`companies`** — Organization tenant, default language (`ar`/`en`), default CRS/UTM zone, license/ERP identifiers.
2. **`projects`** — Engineering contract code, client, default CRS (`EPSG:32638` for central Iraq UTM 38N, configurable per project), configurable tolerances (`max_linear_error_pct`, `max_area_error_pct`, `min_calibration_ratio`, `require_rtk_for_verified`).
3. **`districts`** — Municipality / sector / neighborhood (e.g., الكرادة / Al-Karrada, المنصور / Al-Mansour).
4. **`streets`** — Road name (Arabic & English), street code, centerline geometry (`LINESTRING Z`), design length.
5. **`street_sides`** — `RIGHT`, `LEFT`, `MEDIAN`, `FULL_WIDTH`, `CUSTOM` side of the street.
6. **`measurement_sessions`** — The core field survey record storing engineer, timestamp, measurement method, calculation mode (`TRAPEZOIDAL`, `POLYGON_2D`, `SURFACE_3D`, `CROSS_SECTION`), accuracy class (`ESTIMATED`, `FIELD_MEASURED`, `SURVEY_VERIFIED`, `ENGINEER_APPROVED`), approval status, device capability snapshot, computed gross/exclusion/net areas, cumulative length, estimated uncertainty, and sync version.
7. **`sidewalk_stations`** — Variable-spacing linear stations (`station_m`, `width_m`, optional `left_offset_m`, `right_offset_m`, `elevation_m`, `segment_id`, `boundary_change_flag`, `measurement_method`, `is_manual_override`, `raw_width_m`, `p1_x/y/z`, `p2_x/y/z`, `lat`, `lon`, `gnss_fix_quality`, `uncertainty_m`, `notes`).
8. **`geometry_points`** — Raw 2D/3D/geospatial vertices for polygon, height, wall, angle, or curve measurements with tracking state and sensor metadata.
9. **`exclusion_zones`** — Polygon holes, manholes, tree pits, utility chambers, driveways, or unpaved areas deducted from gross area (`shape_type`: `RECTANGLE`, `CIRCLE`, `POLYGON`, `DIRECT_AREA`; `area_m2`, `deduct_from_item_codes`).
10. **`work_item_catalog` & `quantity_items`** — All 20 civil/architectural quantity surveying modules (interlocking pavement, sidewalks, curbstones, asphalt, subbase, base course, earthworks, excavation, backfilling, concrete, manholes, sewage/stormwater/water networks, buildings, walls, floors, plastering, painting, tiling) with configurable units, formulas, thicknesses/depths, specs, and deduction rules.
11. **`survey_control_points`** — Benchmarks with verified known E/N/Z and WGS84 coordinates for calibration and drift checking.
12. **`calibration_records`**, **`media_attachments`**, **`approval_history`**, **`session_revisions`** — Complete engineering QA trail.

---

## 3. Spatial Indexing & CRS Rules

- **Raw GNSS Storage:** `GEOGRAPHY(POINTZ, 4326)` or `GEOMETRY(POINTZ, 4326)`.
- **Projected Engineering Geometry:** `GEOMETRY(POLYGONZ, <project_srid>)` / `GEOMETRY(LINESTRINGZ, <project_srid>)` — stored alongside explicit `crs_epsg` integer column so multi-zone national projects (e.g., Iraq spanning UTM 37N `EPSG:32637`, 38N `EPSG:32638`, 39N `EPSG:32639`) never mix projections silently.
- **SQLite Mirror:** Stores WKT + GeoJSON text + `crs_epsg` + explicit `easting_m`, `northing_m`, `elevation_m`, `latitude`, `longitude`, plus `sync_status` (`PENDING`, `SYNCED`, `CONFLICT`) and `client_mutation_id`.
