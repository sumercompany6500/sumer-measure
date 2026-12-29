-- ============================================================================
-- Sumer Measure — Offline SQLite 3 Schema (Mobile Field App & Local Dev)
-- ============================================================================
-- Mirrors the PostgreSQL + PostGIS production hierarchy with WKT/GeoJSON
-- geometry columns and an idempotent offline synchronization outbox.
-- ============================================================================

PRAGMA foreign_keys = ON;
PRAGMA journal_mode = WAL;

CREATE TABLE IF NOT EXISTS companies (
    id                  TEXT PRIMARY KEY,
    code                TEXT NOT NULL UNIQUE,
    name_ar             TEXT NOT NULL,
    name_en             TEXT NOT NULL,
    default_lang        TEXT NOT NULL DEFAULT 'ar',
    default_crs_epsg    INTEGER NOT NULL DEFAULT 32638,
    erp_company_ref     TEXT,
    created_at          TEXT NOT NULL DEFAULT (datetime('now')),
    updated_at          TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE TABLE IF NOT EXISTS projects (
    id                      TEXT PRIMARY KEY,
    company_id              TEXT NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
    code                    TEXT NOT NULL,
    name_ar                 TEXT NOT NULL,
    name_en                 TEXT NOT NULL,
    client_name             TEXT,
    location_text           TEXT,
    crs_epsg                INTEGER NOT NULL DEFAULT 32638,
    local_origin_easting    REAL,
    local_origin_northing   REAL,
    local_rotation_deg      REAL DEFAULT 0.0,
    tolerance_linear_pct    REAL NOT NULL DEFAULT 1.5,
    tolerance_area_pct      REAL NOT NULL DEFAULT 2.0,
    tolerance_max_drift_m   REAL NOT NULL DEFAULT 0.15,
    require_control_check   INTEGER NOT NULL DEFAULT 0,
    status                  TEXT NOT NULL DEFAULT 'ACTIVE',
    erp_project_ref         TEXT,
    created_at              TEXT NOT NULL DEFAULT (datetime('now')),
    updated_at              TEXT NOT NULL DEFAULT (datetime('now')),
    UNIQUE (company_id, code)
);

CREATE TABLE IF NOT EXISTS survey_control_points (
    id                  TEXT PRIMARY KEY,
    project_id          TEXT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    point_code          TEXT NOT NULL,
    description         TEXT,
    crs_epsg            INTEGER NOT NULL DEFAULT 32638,
    easting_m           REAL NOT NULL,
    northing_m          REAL NOT NULL,
    elevation_m         REAL,
    latitude            REAL,
    longitude           REAL,
    horizontal_sigma_m  REAL,
    vertical_sigma_m    REAL,
    verified_by_name    TEXT,
    created_at          TEXT NOT NULL DEFAULT (datetime('now')),
    UNIQUE (project_id, point_code)
);

CREATE TABLE IF NOT EXISTS districts (
    id              TEXT PRIMARY KEY,
    project_id      TEXT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    code            TEXT NOT NULL,
    name_ar         TEXT NOT NULL,
    name_en         TEXT NOT NULL,
    boundary_geojson TEXT,
    created_at      TEXT NOT NULL DEFAULT (datetime('now')),
    UNIQUE (project_id, code)
);

CREATE TABLE IF NOT EXISTS streets (
    id                  TEXT PRIMARY KEY,
    district_id         TEXT NOT NULL REFERENCES districts(id) ON DELETE CASCADE,
    code                TEXT NOT NULL,
    name_ar             TEXT NOT NULL,
    name_en             TEXT NOT NULL,
    design_length_m     REAL,
    centerline_geojson  TEXT,
    created_at          TEXT NOT NULL DEFAULT (datetime('now')),
    UNIQUE (district_id, code)
);

CREATE TABLE IF NOT EXISTS street_sides (
    id              TEXT PRIMARY KEY,
    street_id       TEXT NOT NULL REFERENCES streets(id) ON DELETE CASCADE,
    side_type       TEXT NOT NULL CHECK (side_type IN ('RIGHT', 'LEFT', 'MEDIAN', 'FULL_WIDTH', 'CUSTOM')),
    label_ar        TEXT NOT NULL,
    label_en        TEXT NOT NULL,
    created_at      TEXT NOT NULL DEFAULT (datetime('now')),
    UNIQUE (street_id, side_type, label_en)
);

CREATE TABLE IF NOT EXISTS measurement_sessions (
    id                          TEXT PRIMARY KEY,
    street_side_id              TEXT NOT NULL REFERENCES street_sides(id) ON DELETE CASCADE,
    engineer_name               TEXT NOT NULL,
    session_code                TEXT NOT NULL,
    title_ar                    TEXT NOT NULL,
    title_en                    TEXT NOT NULL,
    session_type                TEXT NOT NULL DEFAULT 'LINEAR_SIDEWALK',
    primary_method              TEXT NOT NULL DEFAULT 'MANUAL_TAPE',
    calculation_basis           TEXT NOT NULL DEFAULT 'TRAPEZOIDAL',
    accuracy_class              TEXT NOT NULL DEFAULT 'ESTIMATED',
    approval_status             TEXT NOT NULL DEFAULT 'DRAFT',
    crs_epsg                    INTEGER NOT NULL DEFAULT 32638,
    start_point_label           TEXT,
    start_lat                   REAL,
    start_lon                   REAL,
    boundary_geojson            TEXT,
    total_length_m              REAL NOT NULL DEFAULT 0.0,
    gross_area_m2               REAL NOT NULL DEFAULT 0.0,
    exclusion_area_m2           REAL NOT NULL DEFAULT 0.0,
    net_area_m2                 REAL NOT NULL DEFAULT 0.0,
    total_volume_m3             REAL DEFAULT 0.0,
    estimated_uncertainty_m2    REAL,
    uncertainty_pct             REAL,
    device_model                TEXT,
    device_capability_tier      INTEGER DEFAULT 0,
    device_capabilities_json    TEXT NOT NULL DEFAULT '{}',
    calibration_passed          INTEGER NOT NULL DEFAULT 0,
    tracking_loss_count         INTEGER NOT NULL DEFAULT 0,
    drift_warning_flag          INTEGER NOT NULL DEFAULT 0,
    notes                       TEXT,
    revision_number             INTEGER NOT NULL DEFAULT 1,
    server_version              INTEGER NOT NULL DEFAULT 1,
    sync_status                 TEXT NOT NULL DEFAULT 'SYNCED',
    client_mutation_id          TEXT,
    measured_at                 TEXT NOT NULL DEFAULT (datetime('now')),
    created_at                  TEXT NOT NULL DEFAULT (datetime('now')),
    updated_at                  TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE TABLE IF NOT EXISTS sidewalk_stations (
    id                      TEXT PRIMARY KEY,
    session_id              TEXT NOT NULL REFERENCES measurement_sessions(id) ON DELETE CASCADE,
    segment_index           INTEGER NOT NULL DEFAULT 1,
    sequence_order          INTEGER NOT NULL,
    station_m               REAL NOT NULL CHECK (station_m >= 0.0),
    width_m                 REAL NOT NULL CHECK (width_m >= 0.0),
    raw_width_m             REAL,
    elevation_m             REAL DEFAULT 0.0,
    cross_slope_pct         REAL DEFAULT 0.0,
    curve_radius_m          REAL,
    arc_chord_length_m      REAL,
    boundary_change_reason  TEXT,
    method                  TEXT NOT NULL DEFAULT 'MANUAL_TAPE',
    is_manual_override      INTEGER NOT NULL DEFAULT 0,
    p1_x                    REAL,
    p1_y                    REAL,
    p1_z                    REAL,
    p2_x                    REAL,
    p2_y                    REAL,
    p2_z                    REAL,
    latitude                REAL,
    longitude               REAL,
    gnss_fix_quality        TEXT,
    uncertainty_m           REAL,
    tracking_state          TEXT DEFAULT 'N/A',
    notes                   TEXT,
    captured_at             TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE TABLE IF NOT EXISTS exclusion_zones (
    id                  TEXT PRIMARY KEY,
    session_id          TEXT NOT NULL REFERENCES measurement_sessions(id) ON DELETE CASCADE,
    label_ar            TEXT NOT NULL,
    label_en            TEXT NOT NULL,
    category            TEXT NOT NULL,
    shape_type          TEXT NOT NULL CHECK (shape_type IN ('RECTANGLE', 'CIRCLE', 'POLYGON', 'DIRECT_AREA')),
    station_from_m      REAL,
    station_to_m        REAL,
    length_m            REAL,
    width_m             REAL,
    radius_m            REAL,
    polygon_json        TEXT,
    computed_area_m2    REAL NOT NULL CHECK (computed_area_m2 >= 0.0),
    is_ai_suggested     INTEGER NOT NULL DEFAULT 0,
    engineer_approved   INTEGER NOT NULL DEFAULT 1,
    notes               TEXT,
    created_at          TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE TABLE IF NOT EXISTS quantity_items (
    id                  TEXT PRIMARY KEY,
    session_id          TEXT NOT NULL REFERENCES measurement_sessions(id) ON DELETE CASCADE,
    work_item_code      TEXT NOT NULL,
    description_ar      TEXT NOT NULL,
    description_en      TEXT NOT NULL,
    unit                TEXT NOT NULL,
    formula_expression  TEXT NOT NULL,
    parameters_json     TEXT NOT NULL DEFAULT '{}',
    gross_quantity      REAL NOT NULL,
    deduction_quantity  REAL NOT NULL DEFAULT 0.0,
    net_quantity        REAL NOT NULL,
    unit_rate           REAL,
    total_cost          REAL,
    specification_notes TEXT,
    created_at          TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE TABLE IF NOT EXISTS calibration_records (
    id                  TEXT PRIMARY KEY,
    session_id          TEXT NOT NULL REFERENCES measurement_sessions(id) ON DELETE CASCADE,
    reference_type      TEXT NOT NULL,
    expected_value_m    REAL NOT NULL,
    measured_value_m    REAL NOT NULL,
    absolute_error_m    REAL NOT NULL,
    relative_error_pct  REAL NOT NULL,
    tolerance_pct       REAL NOT NULL,
    passed              INTEGER NOT NULL,
    device_model        TEXT,
    performed_at        TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE TABLE IF NOT EXISTS approval_history (
    id                  TEXT PRIMARY KEY,
    session_id          TEXT NOT NULL REFERENCES measurement_sessions(id) ON DELETE CASCADE,
    actor_name          TEXT NOT NULL,
    actor_role          TEXT NOT NULL,
    previous_status     TEXT NOT NULL,
    new_status          TEXT NOT NULL,
    previous_accuracy   TEXT NOT NULL,
    new_accuracy        TEXT NOT NULL,
    comments            TEXT,
    created_at          TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE TABLE IF NOT EXISTS session_revisions (
    id                  TEXT PRIMARY KEY,
    session_id          TEXT NOT NULL REFERENCES measurement_sessions(id) ON DELETE CASCADE,
    revision_number     INTEGER NOT NULL,
    author_name         TEXT NOT NULL,
    change_summary      TEXT NOT NULL,
    snapshot_json       TEXT NOT NULL,
    created_at          TEXT NOT NULL DEFAULT (datetime('now')),
    UNIQUE (session_id, revision_number)
);

-- Offline-First Outbox Sync Queue
CREATE TABLE IF NOT EXISTS sync_outbox (
    mutation_id         TEXT PRIMARY KEY,
    entity_type         TEXT NOT NULL,
    entity_id           TEXT NOT NULL,
    operation           TEXT NOT NULL CHECK (operation IN ('CREATE', 'UPDATE', 'DELETE')),
    base_server_version INTEGER NOT NULL DEFAULT 0,
    payload_json        TEXT NOT NULL,
    status              TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'IN_FLIGHT', 'SYNCED', 'CONFLICT', 'FAILED')),
    retry_count         INTEGER NOT NULL DEFAULT 0,
    last_error          TEXT,
    created_at          TEXT NOT NULL DEFAULT (datetime('now')),
    updated_at          TEXT NOT NULL DEFAULT (datetime('now'))
);
