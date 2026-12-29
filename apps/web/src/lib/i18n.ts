import type { Lang } from "./types";

export const DICT = {
  ar: {
    brand: "سومر ميجر",
    brandSub: "نظام المساحة والذرعة الهندسية الذكي",
    hierarchyTitle: "شجرة المشاريع والجلسات",
    newSession: "جلسة قياس جديدة",
    tabStations: "المحطات والمساحة",
    tabPlan: "المخطط الهندسي 2D",
    tabBoq: "جدول الكميات (20 بند)",
    tabQc: "الجودة والاعتماد والتصدير",
    totalLength: "الطول الكلي",
    grossArea: "المساحة الإجمالية",
    exclusions: "الاستقطاعات المعتمدة",
    netArea: "المساحة الصافية للذرعة",
    surface3d: "المساحة السطحية 3D",
    pendingAiAlert: "تنبيه: توجد استقطاعات مقترحة بالذكاء الاصطناعي بانتظار موافقة المهندس ولم تُخصم تلقائياً:",
    addStation: "إضافة محطة",
    addSetback: "إدراج ارتداد مفاجئ",
    saveRecalc: "حفظ وإعادة الحساب الحتمي",
    saving: "جاري الحفظ...",
    stationCol: "المحطة (م)",
    widthCol: "العرض (م)",
    elevCol: "المنسوب (م)",
    slopeCol: "الميل %",
    radiusCol: "نصف القطر (م)",
    reasonCol: "التغير / الملاحظة",
    actionsCol: "إجراء",
    intervalsTitle: "تفاصيل حسابات شبه المنحرف (تباعد متغير — بدون إجبار 5م)",
    exclusionsTitle: "الاستقطاعات والفتحات (منهولات، أحواض أشجار، مداخل)",
    addExclusion: "إضافة استقطاع",
    approveExcl: "اعتماد الخصم",
    revokeExcl: "إلغاء الاعتماد",
    approvedBadge: "معتمد ومخصوم",
    pendingAiBadge: "مقترح AI — بانتظار الاعتماد",
    planEditHint: "يمكنك سحب أي نقطة عرض أزرق داكن للأعلى أو الأسفل لتعديل المخطط قبل الحفظ والتصدير (DXF / SVG).",
    boqAddTitle: "إضافة بند كميات من الكتالوج الهندسي (20 بنداً إنشائياً)",
    boqAddBtn: "حساب وإضافة للذرعة",
    calibrationTitle: "فحص معايرة المسافة المرجعية (QC)",
    calibrationBtn: "تسجيل فحص المعايرة",
    approvalTitle: "اعتماد الجلسة وتصنيف الدقة الهندسية (4 مستويات)",
    exportsTitle: "التقارير والمخططات الهندسية الجاهزة للتصدير",
    accuracyLabels: {
      ESTIMATED: "1. تقديري (غير قابل للذرعة)",
      FIELD_MEASURED: "2. مقاس ميدانياً",
      SURVEY_VERIFIED: "3. مدقق مساحياً",
      ENGINEER_APPROVED: "4. معتمد هندسياً",
    },
  },
  en: {
    brand: "Sumer Measure",
    brandSub: "Intelligent Engineering Survey & Measurement System",
    hierarchyTitle: "Project Hierarchy & Sessions",
    newSession: "New Measurement Session",
    tabStations: "Stations & Sidewalk Area",
    tabPlan: "Editable 2D Plan",
    tabBoq: "Quantity Surveying (20 Modules)",
    tabQc: "QC, Approvals & Exports",
    totalLength: "Total Length",
    grossArea: "Gross Area",
    exclusions: "Approved Exclusions",
    netArea: "Net Billable Area",
    surface3d: "Actual 3D Surface",
    pendingAiAlert: "Review required: AI-suggested exclusions are pending engineer approval and were NOT deducted:",
    addStation: "Add Station",
    addSetback: "Insert Setback Step",
    saveRecalc: "Save & Recalculate",
    saving: "Saving...",
    stationCol: "Station (m)",
    widthCol: "Width (m)",
    elevCol: "Elev (m)",
    slopeCol: "Slope %",
    radiusCol: "Curve R (m)",
    reasonCol: "Boundary Note",
    actionsCol: "Action",
    intervalsTitle: "Trapezoidal Interval Breakdown (Variable Spacing — Never Forced 5 m)",
    exclusionsTitle: "Exclusions & Deductions (Manholes, Tree Pits, Driveways)",
    addExclusion: "Add Exclusion",
    approveExcl: "Approve Deduction",
    revokeExcl: "Revoke",
    approvedBadge: "Approved & Deducted",
    pendingAiBadge: "AI Draft — Pending Review",
    planEditHint: "Drag any dark-blue station width handle vertically on the 2D plan to refine geometry before saving or exporting (DXF / SVG).",
    boqAddTitle: "Add Work Item from 20 Construction Surveying Modules",
    boqAddBtn: "Calculate & Add to BOQ",
    calibrationTitle: "Reference Distance Calibration Check (QC)",
    calibrationBtn: "Record Calibration Check",
    approvalTitle: "Session Approval & 4-Tier Accuracy Classification",
    exportsTitle: "Engineering Reports & CAD Exports",
    accuracyLabels: {
      ESTIMATED: "1. Estimated (Non-Billable)",
      FIELD_MEASURED: "2. Field Measured",
      SURVEY_VERIFIED: "3. Survey Verified",
      ENGINEER_APPROVED: "4. Engineer Approved",
    },
  },
} as const;

export function formatStationLabel(stationM: number): string {
  const km = Math.floor(stationM / 1000);
  const rem = stationM - km * 1000;
  if (Math.abs(rem - Math.round(rem)) < 1e-6) {
    return `${km}+${String(Math.round(rem)).padStart(3, "0")}`;
  }
  return `${km}+${rem.toFixed(2).padStart(6, "0")}`;
}

export function accuracyBadgeColor(cls: string): string {
  switch (cls) {
    case "ENGINEER_APPROVED":
      return "bg-emerald-100 text-emerald-900 border-emerald-400";
    case "SURVEY_VERIFIED":
      return "bg-sky-100 text-sky-900 border-sky-400";
    case "FIELD_MEASURED":
      return "bg-indigo-100 text-indigo-900 border-indigo-300";
    default:
      return "bg-amber-100 text-amber-900 border-amber-400";
  }
}

export function tText(lang: Lang, ar: string, en: string): string {
  return lang === "ar" ? ar : en;
}
