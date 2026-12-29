export type Lang = "ar" | "en";

export interface HierarchySessionItem {
  id: string;
  street_side_id: string;
  session_code: string;
  title_ar: string;
  title_en: string;
  engineer_name: string;
  primary_method: string;
  calculation_basis: string;
  accuracy_class: "ESTIMATED" | "FIELD_MEASURED" | "SURVEY_VERIFIED" | "ENGINEER_APPROVED";
  approval_status: string;
  total_length_m: number;
  gross_area_m2: number;
  exclusion_area_m2: number;
  net_area_m2: number;
  revision_number: number;
  server_version: number;
  measured_at: string;
}

export interface HierarchySide {
  id: string;
  street_id: string;
  side_type: string;
  label_ar: string;
  label_en: string;
  sessions: HierarchySessionItem[];
}

export interface HierarchyStreet {
  id: string;
  district_id: string;
  code: string;
  name_ar: string;
  name_en: string;
  design_length_m: number | null;
  sides: HierarchySide[];
}

export interface HierarchyDistrict {
  id: string;
  project_id: string;
  code: string;
  name_ar: string;
  name_en: string;
  streets: HierarchyStreet[];
}

export interface HierarchyProject {
  id: string;
  company_id: string;
  code: string;
  name_ar: string;
  name_en: string;
  client_name: string | null;
  location_text: string | null;
  crs_epsg: number;
  tolerance_linear_pct: number;
  tolerance_area_pct: number;
  districts: HierarchyDistrict[];
}

export interface HierarchyCompany {
  id: string;
  code: string;
  name_ar: string;
  name_en: string;
  default_lang: string;
  default_crs_epsg: number;
  projects: HierarchyProject[];
}

export interface StationRow {
  id?: string;
  segment_index: number;
  sequence_order?: number;
  station_m: number;
  width_m: number;
  raw_width_m?: number | null;
  elevation_m: number;
  cross_slope_pct: number;
  curve_radius_m: number | null;
  boundary_change_reason: string | null;
  method: string;
  is_manual_override: boolean | number;
  uncertainty_m?: number | null;
  tracking_state?: string;
  notes: string | null;
}

export interface ExclusionRow {
  id: string;
  session_id: string;
  label_ar: string;
  label_en: string;
  category: string;
  shape_type: "RECTANGLE" | "CIRCLE" | "POLYGON" | "DIRECT_AREA";
  station_from_m: number | null;
  station_to_m: number | null;
  length_m: number | null;
  width_m: number | null;
  radius_m: number | null;
  computed_area_m2: number;
  is_ai_suggested: number;
  engineer_approved: number;
  notes: string | null;
}

export interface QuantityItemRow {
  id: string;
  session_id: string;
  work_item_code: string;
  description_ar: string;
  description_en: string;
  unit: string;
  formula_expression: string;
  gross_quantity: number;
  deduction_quantity: number;
  net_quantity: number;
  unit_rate: number | null;
  total_cost: number | null;
  specification_notes: string | null;
}

export interface CatalogWorkItem {
  code: string;
  category: string;
  name_ar: string;
  name_en: string;
  default_unit: string;
  formula_type: string;
  default_thickness_m: number | null;
  default_waste_pct: number;
  specification_ar: string;
  specification_en: string;
  deduction_rule_ar: string;
  deduction_rule_en: string;
}

export interface SidewalkInterval {
  segment_index: number;
  start_station_m: number;
  end_station_m: number;
  start_station_label: string;
  end_station_label: string;
  length_m: number;
  slope_length_3d_m: number;
  width_start_m: number;
  width_end_m: number;
  average_width_m: number;
  is_curved: boolean;
  curve_radius_m: number | null;
  formula_used: string;
  horizontal_area_m2: number;
  surface_3d_area_m2: number;
  cumulative_horizontal_area_m2: number;
  cumulative_surface_3d_area_m2: number;
  interval_uncertainty_m2: number;
}

export interface SidewalkCalculation {
  calculation_basis: string;
  geometry_provenance: string;
  segment_count: number;
  station_count: number;
  total_horizontal_length_m: number;
  total_slope_length_3d_m: number;
  gross_horizontal_area_m2: number;
  gross_surface_3d_area_m2: number;
  approved_exclusion_area_m2: number;
  pending_ai_exclusion_area_m2: number;
  net_horizontal_area_m2: number;
  net_surface_3d_area_m2: number;
  estimated_uncertainty_m2: number;
  uncertainty_pct: number;
  intervals: SidewalkInterval[];
  warnings: string[];
}

export interface SessionBundle {
  session: Record<string, any>;
  stations: StationRow[];
  exclusions: ExclusionRow[];
  quantity_items: QuantityItemRow[];
  calibrations: Record<string, any>[];
  approvals: Record<string, any>[];
  revisions: Record<string, any>[];
  calculation: SidewalkCalculation | null;
}
