-- ============================================================================
-- Sumer Measure — Production PostgreSQL 16 + PostGIS 3.4 Schema
-- ============================================================================
-- Supports full engineering hierarchy, variable-spacing sidewalk stations,
-- 2D/3D polygons with exclusions, 20 construction BOQ modules, survey control
-- points, device capabilities, calibration logs, approvals, and revisions.
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS postgis;
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- Enumerated engineering types
CREATE TYPE accuracy_class_enum AS ENUM (
    'ESTIMATED',
    'FIELD_MEASURED',
    'SURVEY_VERIFIED',
    'ENGINEER_APPROVED'
);

CREATE TYPE approval_status_enum AS ENUM (
    'DRAFT',
    'SUBMITTED',
    'UNDER_REVIEW',
    'REVISION_REQUESTED',
    'APPROVED',
    'REJECTED'
);

CREATE TYPE measurement_method_enum AS ENUM (
    'MANUAL_TAPE',
    'MANUAL_ENTRY',
    'BLUETOOTH_LASER',
    'ARCORE_VIO',
    'ARCORE_RAW_DEPTH',
    'ARKIT_VIO',
    'ARKIT_LIDAR',
    'APPLE_ROOMPLAN',
    'GNSS_INTERNAL',
    'GNSS_RTK_FIX',
    'GNSS_RTK_FLOAT',
    'TOTAL_STATION_IMPORT',
    'AI_ASSISTED_REVIEWED',
    'PHOTOGRAMMETRY_SFM'
);

CREATE TYPE street_side_enum AS ENUM (
    'RIGHT',
    'LEFT',
    'MEDIAN',
    'FULL_WIDTH',
    'CUSTOM'
);

CREATE TYPE session_type_enum AS ENUM (
    'LINEAR_SIDEWALK',
    'POLYGON_AREA',
    'POINT_TO_POINT',
    'WALL_FACADE',
    'EARTHWORKS_CROSS_SECTION',
    'ROOM_INTERIOR',
    'UTILITY_NETWORK'
);

-- 1. Companies
CREATE TABLE companies (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code            VARCHAR(64) NOT NULL UNIQUE,
    name_ar         VARCHAR(255) NOT NULL,
    name_en         VARCHAR(255) NOT NULL,
    default_lang    VARCHAR(5) NOT NULL DEFAULT 'ar',
    default_crs_epsg INTEGER NOT NULL DEFAULT 32638, -- WGS 84 / UTM zone 38N (Iraq central)
    erp_company_ref VARCHAR(128),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 2. Users (Engineers, Surveyors, QS, Approvers)
CREATE TABLE users (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id      UUID NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
    full_name_ar    VARCHAR(255) NOT NULL,
    full_name_en    VARCHAR(255) NOT NULL,
    email           VARCHAR(255) NOT NULL UNIQUE,
    role            VARCHAR(40) NOT NULL CHECK (
                        role IN ('FIELD_ENGINEER', 'SURVEYOR', 'QUANTITY_SURVEYOR', 'SENIOR_APPROVER', 'COMPANY_ADMIN')
                    ),
    license_number  VARCHAR(100),
    is_active       BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 3. Projects
CREATE TABLE projects (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id              UUID NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
    code                    VARCHAR(64) NOT NULL,
    name_ar                 VARCHAR(255) NOT NULL,
    name_en                 VARCHAR(255) NOT NULL,
    client_name             VARCHAR(255),
    location_text           VARCHAR(255),
    crs_epsg                INTEGER NOT NULL DEFAULT 32638,
    local_origin_easting    DOUBLE PRECISION,
    local_origin_northing   DOUBLE PRECISION,
    local_rotation_deg      DOUBLE PRECISION DEFAULT 0.0,
    -- Project-specific configurable engineering tolerances
    tolerance_linear_pct    DOUBLE PRECISION NOT NULL DEFAULT 1.5,
    tolerance_area_pct      DOUBLE PRECISION NOT NULL DEFAULT 2.0,
    tolerance_max_drift_m   DOUBLE PRECISION NOT NULL DEFAULT 0.15,
    require_control_check   BOOLEAN NOT NULL DEFAULT FALSE,
    status                  VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    erp_project_ref         VARCHAR(128),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (company_id, code)
);

-- 4. Survey Control Points (Benchmarks / Known Reference Coordinates)
CREATE TABLE survey_control_points (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id          UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    point_code          VARCHAR(64) NOT NULL,
    description         TEXT,
    crs_epsg            INTEGER NOT NULL DEFAULT 32638,
    easting_m           DOUBLE PRECISION NOT NULL,
    northing_m          DOUBLE PRECISION NOT NULL,
    elevation_m         DOUBLE PRECISION,
    geom_wgs84          GEOMETRY(POINTZ, 4326),
    horizontal_sigma_m  DOUBLE PRECISION,
    vertical_sigma_m    DOUBLE PRECISION,
    verified_by         UUID REFERENCES users(id),
    verified_at         TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (project_id, point_code)
);
CREATE INDEX idx_control_points_wgs84 ON survey_control_points USING GIST (geom_wgs84);

-- 5. Districts
CREATE TABLE districts (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id      UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    code            VARCHAR(64) NOT NULL,
    name_ar         VARCHAR(255) NOT NULL,
    name_en         VARCHAR(255) NOT NULL,
    boundary_wgs84  GEOMETRY(MULTIPOLYGON, 4326),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (project_id, code)
);
CREATE INDEX idx_districts_boundary ON districts USING GIST (boundary_wgs84);

-- 6. Streets
CREATE TABLE streets (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    district_id         UUID NOT NULL REFERENCES districts(id) ON DELETE CASCADE,
    code                VARCHAR(64) NOT NULL,
    name_ar             VARCHAR(255) NOT NULL,
    name_en             VARCHAR(255) NOT NULL,
    design_length_m     DOUBLE PRECISION,
    centerline_wgs84    GEOMETRY(LINESTRINGZ, 4326),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (district_id, code)
);
CREATE INDEX idx_streets_centerline ON streets USING GIST (centerline_wgs84);

-- 7. Street Sides
CREATE TABLE street_sides (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    street_id       UUID NOT NULL REFERENCES streets(id) ON DELETE CASCADE,
    side_type       street_side_enum NOT NULL,
    label_ar        VARCHAR(128) NOT NULL,
    label_en        VARCHAR(128) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (street_id, side_type, label_en)
);

-- 8. Measurement Sessions
CREATE TABLE measurement_sessions (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    street_side_id          UUID NOT NULL REFERENCES street_sides(id) ON DELETE CASCADE,
    engineer_id             UUID REFERENCES users(id),
    engineer_name           VARCHAR(255) NOT NULL,
    session_code            VARCHAR(64) NOT NULL,
    title_ar                VARCHAR(255) NOT NULL,
    title_en                VARCHAR(255) NOT NULL,
    session_type            session_type_enum NOT NULL DEFAULT 'LINEAR_SIDEWALK',
    primary_method          measurement_method_enum NOT NULL DEFAULT 'MANUAL_TAPE',
    calculation_basis       VARCHAR(32) NOT NULL DEFAULT 'TRAPEZOIDAL' CHECK (
                                calculation_basis IN ('TRAPEZOIDAL', 'POLYGON_2D', 'SURFACE_3D', 'CROSS_SECTION', 'DIRECT')
                            ),
    accuracy_class          accuracy_class_enum NOT NULL DEFAULT 'ESTIMATED',
    approval_status         approval_status_enum NOT NULL DEFAULT 'DRAFT',
    crs_epsg                INTEGER NOT NULL DEFAULT 32638,
    start_point_label       VARCHAR(255),
    start_geom_wgs84        GEOMETRY(POINTZ, 4326),
    boundary_geom_wgs84     GEOMETRY(POLYGONZ, 4326),
    -- Deterministic calculated summaries
    total_length_m          DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    gross_area_m2           DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    exclusion_area_m2       DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    net_area_m2             DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    total_volume_m3         DOUBLE PRECISION DEFAULT 0.0,
    estimated_uncertainty_m2 DOUBLE PRECISION,
    uncertainty_pct         DOUBLE PRECISION,
    -- Device & QC metadata
    device_model            VARCHAR(128),
    device_capability_tier  SMALLINT CHECK (device_capability_tier BETWEEN 0 AND 4),
    device_capabilities_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    calibration_passed      BOOLEAN NOT NULL DEFAULT FALSE,
    tracking_loss_count     INTEGER NOT NULL DEFAULT 0,
    drift_warning_flag      BOOLEAN NOT NULL DEFAULT FALSE,
    notes                   TEXT,
    -- Sync & Revision Control
    revision_number         INTEGER NOT NULL DEFAULT 1,
    server_version          INTEGER NOT NULL DEFAULT 1,
    client_mutation_id      UUID,
    measured_at             TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_sessions_side ON measurement_sessions (street_side_id);
CREATE INDEX idx_sessions_boundary ON measurement_sessions USING GIST (boundary_geom_wgs84);
CREATE UNIQUE INDEX idx_sessions_client_mutation ON measurement_sessions (client_mutation_id) WHERE client_mutation_id IS NOT NULL;

-- 9. Sidewalk Stations (Variable Spacing — NEVER forced 5m intervals)
CREATE TABLE sidewalk_stations (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id              UUID NOT NULL REFERENCES measurement_sessions(id) ON DELETE CASCADE,
    segment_index           INTEGER NOT NULL DEFAULT 1,
    sequence_order          INTEGER NOT NULL,
    station_m               DOUBLE PRECISION NOT NULL CHECK (station_m >= 0.0),
    width_m                 DOUBLE PRECISION NOT NULL CHECK (width_m >= 0.0),
    raw_width_m             DOUBLE PRECISION, -- Immutable original sensor value if manually corrected
    elevation_m             DOUBLE PRECISION DEFAULT 0.0,
    cross_slope_pct         DOUBLE PRECISION DEFAULT 0.0,
    curve_radius_m          DOUBLE PRECISION, -- Optional horizontal curve radius for curved sidewalks
    arc_chord_length_m      DOUBLE PRECISION,
    boundary_change_reason  VARCHAR(128),     -- e.g., 'SETBACK', 'DRIVEWAY', 'BUS_BAY', 'OBSTACLE', 'CURVE_PC', 'CURVE_PT'
    method                  measurement_method_enum NOT NULL DEFAULT 'MANUAL_TAPE',
    is_manual_override      BOOLEAN NOT NULL DEFAULT FALSE,
    -- Optional 3D local or projected edge coordinates (edge_inner = p1, edge_outer = p2)
    p1_x                    DOUBLE PRECISION,
    p1_y                    DOUBLE PRECISION,
    p1_z                    DOUBLE PRECISION,
    p2_x                    DOUBLE PRECISION,
    p2_y                    DOUBLE PRECISION,
    p2_z                    DOUBLE PRECISION,
    latitude                DOUBLE PRECISION,
    longitude               DOUBLE PRECISION,
    gnss_fix_quality        VARCHAR(24),      -- 'FIX', 'FLOAT', 'DGPS', 'SINGLE', 'NONE'
    uncertainty_m           DOUBLE PRECISION,
    tracking_state          VARCHAR(24) DEFAULT 'N/A',
    notes                   TEXT,
    captured_at             TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (session_id, segment_index, sequence_order)
);
CREATE INDEX idx_stations_session ON sidewalk_stations (session_id, segment_index, station_m);

-- 10. General Geometry Points (Polygons, Walls, Heights, Angles, Cross-Sections)
CREATE TABLE geometry_points (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id          UUID NOT NULL REFERENCES measurement_sessions(id) ON DELETE CASCADE,
    ring_index          INTEGER NOT NULL DEFAULT 0, -- 0 = outer boundary, >=1 = hole/exclusion
    point_order         INTEGER NOT NULL,
    label               VARCHAR(64),
    x_m                 DOUBLE PRECISION NOT NULL,
    y_m                 DOUBLE PRECISION NOT NULL,
    z_m                 DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    latitude            DOUBLE PRECISION,
    longitude           DOUBLE PRECISION,
    ellipsoidal_h_m     DOUBLE PRECISION,
    method              measurement_method_enum NOT NULL DEFAULT 'MANUAL_ENTRY',
    confidence          DOUBLE PRECISION CHECK (confidence IS NULL OR (confidence >= 0.0 AND confidence <= 1.0)),
    uncertainty_m       DOUBLE PRECISION,
    tracking_state      VARCHAR(24),
    captured_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_geom_points_session ON geometry_points (session_id, ring_index, point_order);

-- 11. Exclusion Zones (Manholes, Tree Pits, Driveways, Utility Boxes, Unpaved Patches)
CREATE TABLE exclusion_zones (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id          UUID NOT NULL REFERENCES measurement_sessions(id) ON DELETE CASCADE,
    label_ar            VARCHAR(255) NOT NULL,
    label_en            VARCHAR(255) NOT NULL,
    category            VARCHAR(64) NOT NULL, -- 'MANHOLE', 'TREE_PIT', 'DRIVEWAY', 'UTILITY_BOX', 'UNPAVED', 'OTHER'
    shape_type          VARCHAR(24) NOT NULL CHECK (shape_type IN ('RECTANGLE', 'CIRCLE', 'POLYGON', 'DIRECT_AREA')),
    station_from_m      DOUBLE PRECISION,
    station_to_m        DOUBLE PRECISION,
    length_m            DOUBLE PRECISION,
    width_m             DOUBLE PRECISION,
    radius_m            DOUBLE PRECISION,
    polygon_json        JSONB,                -- List of [x, y] vertices for arbitrary polygon exclusion
    computed_area_m2    DOUBLE PRECISION NOT NULL CHECK (computed_area_m2 >= 0.0),
    is_ai_suggested     BOOLEAN NOT NULL DEFAULT FALSE,
    engineer_approved   BOOLEAN NOT NULL DEFAULT TRUE,
    notes               TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 12. Work Item Catalog (20 Construction Quantity Surveying Modules)
CREATE TABLE work_item_catalog (
    code                VARCHAR(64) PRIMARY KEY,
    category            VARCHAR(64) NOT NULL,
    name_ar             VARCHAR(255) NOT NULL,
    name_en             VARCHAR(255) NOT NULL,
    default_unit        VARCHAR(24) NOT NULL, -- 'm2', 'm3', 'm', 'no', 'ton'
    formula_type        VARCHAR(48) NOT NULL, -- 'NET_AREA', 'AREA_X_THICKNESS', 'LINEAR_LENGTH', 'COUNT', 'EXCAVATION_VOL', 'WALL_NET_AREA', etc.
    default_thickness_m DOUBLE PRECISION,
    default_waste_pct   DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    specification_text  TEXT,
    deduction_rules_json JSONB NOT NULL DEFAULT '{}'::jsonb
);

-- 13. Session Quantity Items (BOQ Lines linked to a Measurement Session)
CREATE TABLE quantity_items (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id              UUID NOT NULL REFERENCES measurement_sessions(id) ON DELETE CASCADE,
    work_item_code          VARCHAR(64) NOT NULL REFERENCES work_item_catalog(code),
    description_ar          VARCHAR(255) NOT NULL,
    description_en          VARCHAR(255) NOT NULL,
    unit                    VARCHAR(24) NOT NULL,
    formula_expression      TEXT NOT NULL,
    parameters_json         JSONB NOT NULL DEFAULT '{}'::jsonb,
    gross_quantity          DOUBLE PRECISION NOT NULL,
    deduction_quantity      DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    net_quantity            DOUBLE PRECISION NOT NULL,
    unit_rate               NUMERIC(14, 3),
    total_cost              NUMERIC(16, 3),
    specification_notes     TEXT,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 14. Calibration & Reference Verification Records
CREATE TABLE calibration_records (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id              UUID NOT NULL REFERENCES measurement_sessions(id) ON DELETE CASCADE,
    reference_type          VARCHAR(48) NOT NULL, -- 'KNOWN_DISTANCE', 'CONTROL_POINT_PAIR', 'LASER_CHECK'
    expected_value_m        DOUBLE PRECISION NOT NULL CHECK (expected_value_m > 0),
    measured_value_m        DOUBLE PRECISION NOT NULL CHECK (measured_value_m > 0),
    absolute_error_m        DOUBLE PRECISION NOT NULL,
    relative_error_pct      DOUBLE PRECISION NOT NULL,
    tolerance_pct           DOUBLE PRECISION NOT NULL,
    passed                  BOOLEAN NOT NULL,
    device_model            VARCHAR(128),
    performed_at            TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 15. Media Attachments (Photos, Video References, Drawings)
CREATE TABLE media_attachments (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id      UUID NOT NULL REFERENCES measurement_sessions(id) ON DELETE CASCADE,
    station_id      UUID REFERENCES sidewalk_stations(id) ON DELETE SET NULL,
    media_type      VARCHAR(32) NOT NULL CHECK (media_type IN ('PHOTO', 'VIDEO_REF', 'DRAWING_SVG', 'DRAWING_DXF', 'REPORT_PDF', 'REPORT_XLSX')),
    storage_uri     TEXT NOT NULL,
    sha256_hash     CHAR(64),
    caption_ar      VARCHAR(255),
    caption_en      VARCHAR(255),
    captured_lat    DOUBLE PRECISION,
    captured_lon    DOUBLE PRECISION,
    captured_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 16. Approval History (Immutable Audit Trail)
CREATE TABLE approval_history (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id          UUID NOT NULL REFERENCES measurement_sessions(id) ON DELETE CASCADE,
    actor_id            UUID REFERENCES users(id),
    actor_name          VARCHAR(255) NOT NULL,
    actor_role          VARCHAR(40) NOT NULL,
    previous_status     approval_status_enum NOT NULL,
    new_status          approval_status_enum NOT NULL,
    previous_accuracy   accuracy_class_enum NOT NULL,
    new_accuracy        accuracy_class_enum NOT NULL,
    comments            TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 17. Session Revisions (Full Immutable Snapshots)
CREATE TABLE session_revisions (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id          UUID NOT NULL REFERENCES measurement_sessions(id) ON DELETE CASCADE,
    revision_number     INTEGER NOT NULL,
    author_name         VARCHAR(255) NOT NULL,
    change_summary      TEXT NOT NULL,
    snapshot_json       JSONB NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (session_id, revision_number)
);
