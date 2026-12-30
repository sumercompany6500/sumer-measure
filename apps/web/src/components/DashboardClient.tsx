"use client";

import React, { useCallback, useEffect, useRef, useState } from "react";
import {
  AlertCircle,
  Check,
  CheckCircle2,
  Download,
  FileSpreadsheet,
  FileText,
  Globe,
  Monitor,
  Plus,
  Save,
  ShieldCheck,
  Smartphone,
  Trash2,
  X,
} from "lucide-react";
import type {
  CatalogWorkItem,
  HierarchyCompany,
  Lang,
  SessionBundle,
  StationRow,
} from "@/lib/types";
import { formatStationLabel, tText } from "@/lib/i18n";
import { SmartBlueprintCanvas } from "@/components/SmartBlueprintCanvas";
import { WebXrArMeasure } from "@/components/WebXrArMeasure";
import {
  IconArTransit,
  IconBoqQuantities,
  IconCadBlueprint,
  IconDaylightSun,
  IconNightOled,
  IconSidewalkSurvey,
  IconSurveyHub,
} from "@/components/EngineeringIcons";

type NavTab = "stations" | "plan" | "ar" | "boq" | "projects";
type ThemeMode = "light" | "dark";

export function DashboardClient() {
  const [lang, setLang] = useState<Lang>("ar");
  // Swiss Industrial Daylight Mode default + 1-tap true OLED Dark toggle
  const [theme, setTheme] = useState<ThemeMode>("light");
  const [activeTab, setActiveTab] = useState<NavTab>("ar");
  const [s24PreviewFrame, setS24PreviewFrame] = useState<boolean>(false);
  const [companies, setCompanies] = useState<HierarchyCompany[]>([]);
  const [selectedSessionId, setSelectedSessionId] = useState<string>("ses-krd-001");
  const [bundle, setBundle] = useState<SessionBundle | null>(null);
  const [draftStations, setDraftStations] = useState<StationRow[]>([]);
  const [catalog, setCatalog] = useState<CatalogWorkItem[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [saving, setSaving] = useState<boolean>(false);
  const [toast, setToast] = useState<{ kind: "ok" | "err"; text: string } | null>(null);

  // Exclusion form
  const [exLabelAr, setExLabelAr] = useState("");
  const [exLabelEn, setExLabelEn] = useState("");
  const [exShape, setExShape] = useState<"RECTANGLE" | "CIRCLE" | "DIRECT_AREA">("RECTANGLE");
  const [exStation, setExStation] = useState("25.0");
  const [exLen, setExLen] = useState("1.20");
  const [exWid, setExWid] = useState("1.00");
  const [exRad, setExRad] = useState("0.45");
  const [exDirect, setExDirect] = useState("1.50");

  // BOQ form
  const [boqCode, setBoqCode] = useState("INTERLOCK_PAVEMENT");
  const [boqThickness, setBoqThickness] = useState("0.06");
  const [boqWaste, setBoqWaste] = useState("3.0");
  const [boqRate, setBoqRate] = useState("24.0");
  const [boqCount, setBoqCount] = useState("1");

  // QC / Approval
  const [calExpected, setCalExpected] = useState("2.000");
  const [calMeasured, setCalMeasured] = useState("2.006");
  const [approverName, setApproverName] = useState("د. كريم العزاوي");
  const [approvalNote, setApprovalNote] = useState("");

  // New session native <dialog>
  const newSessionDialogRef = useRef<HTMLDialogElement | null>(null);
  const [newSideId, setNewSideId] = useState("sid-st62-left");
  const [newSessCode, setNewSessCode] = useState("SES-KRD-002");
  const [newTitleAr, setNewTitleAr] = useState("ذرعة الرصيف الغربي — شارع 62");
  const [newTitleEn, setNewTitleEn] = useState("West Sidewalk Survey — Street 62");
  const [newEngineer, setNewEngineer] = useState("م. علي مالك");
  const [newMethod, setNewMethod] = useState("ARCORE_RAW_DEPTH");

  useEffect(() => {
    document.documentElement.lang = lang;
    document.documentElement.dir = lang === "ar" ? "rtl" : "ltr";
  }, [lang]);

  useEffect(() => {
    document.documentElement.setAttribute("data-theme", theme);
  }, [theme]);

  const loadHierarchyAndCatalog = useCallback(async () => {
    const [hRes, cRes] = await Promise.all([fetch("/api/hierarchy"), fetch("/api/boq/catalog")]);
    if (hRes.ok) {
      const hJson = await hRes.json();
      setCompanies(hJson.companies || []);
    }
    if (cRes.ok) {
      const cJson = await cRes.json();
      setCatalog(cJson.items || []);
    }
  }, []);

  const loadSession = useCallback(async (sessionId: string) => {
    setLoading(true);
    try {
      const res = await fetch(`/api/sessions/${sessionId}`);
      if (!res.ok) throw new Error(await res.text());
      const data: SessionBundle = await res.json();
      setBundle(data);
      setDraftStations(
        data.stations.map((s) => ({ ...s, is_manual_override: Boolean(s.is_manual_override) }))
      );
    } catch (err) {
      setToast({ kind: "err", text: String(err) });
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadHierarchyAndCatalog();
  }, [loadHierarchyAndCatalog]);

  useEffect(() => {
    if (selectedSessionId) loadSession(selectedSessionId);
  }, [selectedSessionId, loadSession]);

  const isApprovedLocked = bundle?.session?.approval_status === "APPROVED";

  const persistStationsList = async (nextStations: StationRow[], summaryMsg: string) => {
    if (!bundle) return;
    setSaving(true);
    setToast(null);
    try {
      const res = await fetch(`/api/sessions/${bundle.session.id}/stations`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          stations: nextStations.map((s) => ({
            segment_index: Number(s.segment_index) || 1,
            station_m: Number(s.station_m),
            width_m: Number(s.width_m),
            elevation_m: Number(s.elevation_m) || 34.0,
            cross_slope_pct: Number(s.cross_slope_pct) || 2.0,
            curve_radius_m: s.curve_radius_m ? Number(s.curve_radius_m) : null,
            boundary_change_reason: s.boundary_change_reason || null,
            method: s.method || "MANUAL_TAPE",
            is_manual_override: Boolean(s.is_manual_override),
            notes: s.notes || null,
          })),
          author_name: bundle.session.engineer_name,
          change_summary: summaryMsg,
        }),
      });
      const json = await res.json();
      if (!res.ok) throw new Error(json.detail || "Save failed");
      setBundle(json);
      setDraftStations(json.stations);
      await loadHierarchyAndCatalog();
      setToast({
        kind: "ok",
        text: tText(
          lang,
          `تم الحفظ وإعادة الحساب — المساحة الصافية: ${Number(json.session.net_area_m2).toFixed(2)} م²`,
          `Saved & recalculated — Net Area: ${Number(json.session.net_area_m2).toFixed(2)} m²`
        ),
      });
    } catch (err) {
      setToast({ kind: "err", text: String(err) });
    } finally {
      setSaving(false);
    }
  };

  const handleArStationCaptured = async (stationM: number, widthM: number, method: string, note: string) => {
    const appended: StationRow[] = [
      ...draftStations,
      {
        segment_index: 1,
        station_m: stationM,
        width_m: widthM,
        elevation_m: draftStations[draftStations.length - 1]?.elevation_m ?? 34.0,
        cross_slope_pct: 2.0,
        curve_radius_m: null,
        boundary_change_reason: "SENSOR_CAPTURE",
        method,
        is_manual_override: false,
        notes: note,
      },
    ];
    await persistStationsList(appended, `Captured ${widthM.toFixed(2)}m at station ${stationM.toFixed(2)}m (${method})`);
    setActiveTab("stations");
  };

  const handleApplyDriftCorrection = async (correctedStationsM: number[]) => {
    if (correctedStationsM.length !== draftStations.length) return;
    const adjusted = draftStations.map((st, idx) => ({
      ...st,
      station_m: correctedStationsM[idx],
      is_manual_override: true,
    }));
    await persistStationsList(adjusted, "Applied linear corridor drift correction");
    setActiveTab("stations");
  };

  const handleStationField = (idx: number, field: keyof StationRow, value: string | number | null) => {
    setDraftStations((prev) =>
      prev.map((row, i) => (i === idx ? { ...row, [field]: value, is_manual_override: true } : row))
    );
  };

  const handleAddStation = (asSetback: boolean) => {
    setDraftStations((prev) => {
      const last = prev[prev.length - 1];
      const nextSta = last ? (asSetback ? last.station_m : Number((last.station_m + 5.0).toFixed(2))) : 0;
      const nextW = last ? (asSetback ? Number((last.width_m + 0.4).toFixed(2)) : last.width_m) : 1.5;
      return [
        ...prev,
        {
          segment_index: last ? last.segment_index : 1,
          station_m: nextSta,
          width_m: nextW,
          elevation_m: last ? last.elevation_m : 34.0,
          cross_slope_pct: 2.0,
          curve_radius_m: null,
          boundary_change_reason: asSetback ? "BUILDING_SETBACK" : "FIELD_STATION",
          method: bundle?.session?.primary_method || "MANUAL_TAPE",
          is_manual_override: true,
          notes: asSetback ? tText(lang, "ارتداد مفاجئ", "Sudden setback") : "",
        },
      ];
    });
  };

  const handleAddExclusion = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!bundle) return;
    const res = await fetch(`/api/sessions/${bundle.session.id}/exclusions`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        label_ar: exLabelAr || "استقطاع موقعي",
        label_en: exLabelEn || "Site Exclusion",
        category: "MANHOLE",
        shape_type: exShape,
        station_from_m: Number(exStation) || 0,
        length_m: exShape === "RECTANGLE" ? Number(exLen) : null,
        width_m: exShape === "RECTANGLE" ? Number(exWid) : null,
        radius_m: exShape === "CIRCLE" ? Number(exRad) : null,
        direct_area_m2: exShape === "DIRECT_AREA" ? Number(exDirect) : null,
        is_ai_suggested: false,
        engineer_approved: true,
      }),
    });
    const json = await res.json();
    if (!res.ok) {
      setToast({ kind: "err", text: json.detail || "Failed" });
      return;
    }
    setBundle(json.bundle);
    setExLabelAr("");
    setExLabelEn("");
    setToast({ kind: "ok", text: tText(lang, "تمت إضافة الاستقطاع وتحديث المساحة الصافية.", "Exclusion added.") });
  };

  const handleToggleExclusion = async (exId: string, approve: boolean) => {
    if (!bundle) return;
    const res = await fetch(`/api/sessions/${bundle.session.id}/exclusions/${exId}/approve`, {
      method: "PATCH",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ engineer_approved: approve, actor_name: bundle.session.engineer_name }),
    });
    if (res.ok) setBundle(await res.json());
  };

  const handleDeleteExclusion = async (exId: string) => {
    if (!bundle) return;
    const res = await fetch(`/api/sessions/${bundle.session.id}/exclusions/${exId}`, { method: "DELETE" });
    if (res.ok) setBundle(await res.json());
  };

  const handleAddBoqItem = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!bundle) return;
    const res = await fetch(`/api/sessions/${bundle.session.id}/boq`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        work_item_code: boqCode,
        use_session_net_area: true,
        use_session_length: true,
        thickness_m: Number(boqThickness) || null,
        waste_pct: Number(boqWaste) || 0,
        unit_rate: Number(boqRate) || null,
        count: Number(boqCount) || 1,
      }),
    });
    const json = await res.json();
    if (!res.ok) {
      setToast({ kind: "err", text: json.detail || "BOQ error" });
      return;
    }
    setBundle(json.bundle);
    setToast({ kind: "ok", text: tText(lang, "تم حساب البند وإضافته إلى جدول الكميات.", "Added to BOQ.") });
  };

  const handleDeleteBoqItem = async (itemId: string) => {
    if (!bundle) return;
    const res = await fetch(`/api/sessions/${bundle.session.id}/boq/${itemId}`, { method: "DELETE" });
    if (res.ok) setBundle(await res.json());
  };

  const handleCalibration = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!bundle) return;
    const res = await fetch(`/api/sessions/${bundle.session.id}/calibrations`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        reference_type: "KNOWN_DISTANCE",
        expected_value_m: Number(calExpected),
        measured_value_m: Number(calMeasured),
      }),
    });
    const json = await res.json();
    if (res.ok) {
      setBundle(json.bundle);
      setToast({ kind: json.calibration.passed ? "ok" : "err", text: json.calibration.message });
    }
  };

  const handleApproval = async (newStatus: string) => {
    if (!bundle) return;
    const res = await fetch(`/api/sessions/${bundle.session.id}/approve`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        actor_name: approverName,
        actor_role: newStatus === "APPROVED" ? "SENIOR_APPROVER" : "FIELD_ENGINEER",
        new_status: newStatus,
        comments: approvalNote || "Verified via Sumer Measure",
      }),
    });
    const json = await res.json();
    if (!res.ok) {
      setToast({ kind: "err", text: json.detail || "Approval blocked" });
      return;
    }
    setBundle(json);
    await loadHierarchyAndCatalog();
    setToast({ kind: "ok", text: tText(lang, `تم تحديث الاعتماد: ${json.session.accuracy_class}`, `Updated: ${json.session.accuracy_class}`) });
  };

  const handleCreateSession = async (e: React.FormEvent) => {
    e.preventDefault();
    const res = await fetch("/api/sessions", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        street_side_id: newSideId,
        engineer_name: newEngineer,
        session_code: newSessCode,
        title_ar: newTitleAr,
        title_en: newTitleEn,
        primary_method: newMethod,
        crs_epsg: 32638,
      }),
    });
    const json = await res.json();
    if (!res.ok) {
      setToast({ kind: "err", text: json.detail || "Failed" });
      return;
    }
    await fetch(`/api/sessions/${json.id}/stations`, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        stations: [
          { segment_index: 1, station_m: 0.0, width_m: 1.5, elevation_m: 34.0, cross_slope_pct: 2.0, method: newMethod },
          { segment_index: 1, station_m: 10.0, width_m: 1.5, elevation_m: 34.0, cross_slope_pct: 2.0, method: newMethod },
        ],
        author_name: newEngineer,
        change_summary: "Initial baseline",
      }),
    });
    newSessionDialogRef.current?.close();
    await loadHierarchyAndCatalog();
    setSelectedSessionId(json.id);
    setActiveTab("ar");
  };

  const sess = bundle?.session;
  const calc = bundle?.calculation;
  const selectedCatalogItem = catalog.find((c) => c.code === boqCode);
  const nextSuggestedStation = draftStations.length
    ? Number((Math.max(...draftStations.map((s) => s.station_m)) + 5.0).toFixed(2))
    : 0;

  const accuracyLabel = (cls: string) => {
    const map: Record<string, [string, string]> = {
      ESTIMATED: ["تقديري", "Estimated"],
      FIELD_MEASURED: ["مقاس ميدانياً", "Field Measured"],
      SURVEY_VERIFIED: ["مدقق مساحياً", "Survey Verified"],
      ENGINEER_APPROVED: ["معتمد هندسياً", "Engineer Approved"],
    };
    const pair = map[cls] || [cls, cls];
    return tText(lang, pair[0], pair[1]);
  };

  const allSides: { id: string; label: string }[] = [];
  for (const c of companies) {
    for (const p of c.projects) {
      for (const d of p.districts) {
        for (const st of d.streets) {
          for (const sd of st.sides) {
            allSides.push({
              id: sd.id,
              label: `${tText(lang, st.name_ar, st.name_en)} — ${tText(lang, sd.label_ar, sd.label_en)}`,
            });
          }
        }
      }
    }
  }

  return (
    <div className="flex min-h-dvh flex-col items-center bg-[var(--bg-canvas)] text-[var(--ink-primary)]">
      {/* Swiss Industrial Precision Shell */}
      <div
        className={`@container relative flex min-h-dvh w-full flex-col bg-[var(--bg-shell)] transition-all ${
          s24PreviewFrame
            ? "my-3 max-w-[430px] overflow-hidden rounded-[2.25rem] border border-[var(--border-main)] shadow-2xl"
            : "max-w-[1060px] border-x border-[var(--border-soft)]"
        }`}
      >
        {/* TOP APP BAR — Razor-Clean Leica Style */}
        <header className="sticky top-0 z-30 border-b border-[var(--border-main)] bg-[var(--bg-header)] px-3.5 py-2.5 backdrop-blur-md">
          <div className="flex items-center justify-between gap-2">
            <div className="flex min-w-0 items-center gap-2.5">
              <div className="size-8 shrink-0 overflow-hidden rounded-lg border border-[var(--border-main)]">
                <img src="/sumer-logo.jpg" alt="Sumer Measure" className="size-full object-cover" />
              </div>
              <div className="min-w-0">
                <h1 className="truncate text-sm font-bold tracking-tight text-[var(--ink-primary)]">
                  {tText(lang, "سومر ميجر", "Sumer Measure")}
                </h1>
                <p className="truncate text-[11px] text-[var(--ink-secondary)]">
                  {sess
                    ? `${sess.session_code} · ${tText(lang, sess.street_name_ar, sess.street_name_en)}`
                    : tText(lang, "الذرعة الهندسية بالواقع المعزز", "AR Engineering Survey")}
                </p>
              </div>
            </div>

            <div className="flex shrink-0 items-center gap-1.5">
              {sess && (
                <span className="hidden items-center gap-1 whitespace-nowrap rounded-full border border-[var(--accent-emerald)]/30 bg-[var(--accent-emerald-bg)] px-2.5 py-1 text-[10px] font-bold text-[var(--accent-emerald)] @[620px]:inline-flex">
                  <ShieldCheck className="size-3.5" />
                  {accuracyLabel(sess.accuracy_class)}
                </span>
              )}

              {/* Daylight / OLED Dark Mode Switch */}
              <button
                type="button"
                onClick={() => setTheme((prev) => (prev === "light" ? "dark" : "light"))}
                title={theme === "light" ? tText(lang, "الوضع الليلي OLED", "OLED Dark Mode") : tText(lang, "الوضع النهاري", "Daylight Mode")}
                className="inline-flex h-8 items-center gap-1.5 whitespace-nowrap rounded-lg border border-[var(--border-main)] bg-[var(--bg-surface)] px-2.5 text-[11px] font-semibold text-[var(--ink-primary)] transition hover:border-[var(--ink-primary)]"
              >
                {theme === "light" ? (
                  <>
                    <IconNightOled className="size-3.5 text-[var(--ink-secondary)]" />
                    <span className="hidden @[380px]:inline">{tText(lang, "ليلي", "Dark")}</span>
                  </>
                ) : (
                  <>
                    <IconDaylightSun className="size-3.5 text-[var(--accent-amber)]" />
                    <span className="hidden @[380px]:inline">{tText(lang, "نهاري", "Day")}</span>
                  </>
                )}
              </button>

              <button
                type="button"
                onClick={() => setS24PreviewFrame((v) => !v)}
                title={tText(lang, "معاينة أبعاد Galaxy S24 Ultra", "Toggle Galaxy S24 Ultra Frame")}
                className="hidden h-8 items-center gap-1.5 whitespace-nowrap rounded-lg border border-[var(--border-main)] bg-[var(--bg-surface)] px-2.5 text-[11px] font-semibold text-[var(--ink-secondary)] transition hover:border-[var(--ink-primary)] hover:text-[var(--ink-primary)] md:inline-flex"
              >
                {s24PreviewFrame ? <Monitor className="size-3.5 text-[var(--accent-laser)]" /> : <Smartphone className="size-3.5 text-[var(--accent-laser)]" />}
                <span>{s24PreviewFrame ? tText(lang, "مكتب", "Wide") : "S24 Ultra"}</span>
              </button>

              <button
                type="button"
                onClick={() => setLang((p) => (p === "ar" ? "en" : "ar"))}
                aria-label="Toggle language"
                className="inline-flex h-8 items-center gap-1 whitespace-nowrap rounded-lg border border-[var(--border-main)] bg-[var(--bg-surface)] px-2.5 text-[11px] font-semibold text-[var(--ink-primary)] transition hover:border-[var(--ink-primary)]"
              >
                <Globe className="size-3.5 text-[var(--ink-secondary)]" />
                <span>{lang === "ar" ? "EN" : "عربي"}</span>
              </button>
            </div>
          </div>
        </header>

        {/* MAIN WORKSPACE */}
        <main className="flex-1 space-y-3 px-3.5 pb-28 pt-3">
          {toast && (
            <div
              role="alert"
              className={`flex items-center justify-between gap-2 rounded-xl border px-3.5 py-2.5 text-xs font-semibold ${
                toast.kind === "ok"
                  ? "border-[var(--accent-emerald)]/35 bg-[var(--accent-emerald-bg)] text-[var(--accent-emerald)]"
                  : "border-[var(--accent-crimson)]/35 bg-[var(--accent-crimson-bg)] text-[var(--accent-crimson)]"
              }`}
            >
              <span className="flex items-center gap-2">
                {toast.kind === "ok" ? <CheckCircle2 className="size-4 shrink-0" /> : <AlertCircle className="size-4 shrink-0" />}
                {toast.text}
              </span>
              <button type="button" onClick={() => setToast(null)} aria-label="Dismiss" className="p-1 opacity-70 hover:opacity-100">
                <X className="size-3.5" />
              </button>
            </div>
          )}

          {/* SIMPLIFIED 2-CARD HERO METRIC STRIP (LESS CLUTTER, HIGH LEGIBILITY) */}
          {sess && (
            <section className="grid grid-cols-2 gap-2.5">
              <div className="sm-card flex flex-col justify-between px-4 py-3">
                <div className="flex items-center justify-between gap-1.5">
                  <span className="truncate text-[11px] font-semibold text-[var(--ink-secondary)]">
                    {tText(lang, "الطول الكلي", "Total Length")}
                  </span>
                  <span className="font-metric shrink-0 whitespace-nowrap rounded-md bg-[var(--bg-subtle)] px-1.5 py-0.5 text-[10px] font-semibold text-[var(--ink-muted)]">
                    {draftStations.length} {tText(lang, "محطة", "STA")}
                  </span>
                </div>
                <div className="font-metric mt-1 flex items-baseline gap-1 text-2xl font-bold tracking-tight text-[var(--ink-primary)]" dir="ltr">
                  <span>{Number(sess.total_length_m).toFixed(2)}</span>
                  <span className="text-xs font-semibold text-[var(--ink-muted)]">m</span>
                </div>
              </div>

              <div className="sm-card flex flex-col justify-between px-4 py-3">
                <div className="flex items-center justify-between gap-1">
                  <span className="text-[11px] font-semibold text-[var(--ink-secondary)]">
                    {tText(lang, "المساحة الصافية", "Net Area")}
                  </span>
                  <span className="size-2 rounded-full bg-[var(--accent-laser)]" />
                </div>
                <div className="font-metric mt-1 flex items-baseline gap-1 text-2xl font-bold tracking-tight text-[var(--ink-primary)]" dir="ltr">
                  <span>{Number(sess.net_area_m2).toFixed(2)}</span>
                  <span className="text-xs font-semibold text-[var(--accent-laser)]">m²</span>
                </div>
                <div className="font-metric mt-0.5 truncate text-[10px] text-[var(--ink-muted)]" dir="ltr">
                  {tText(lang, "إجمالي", "Gross")} {Number(sess.gross_area_m2).toFixed(2)} ·{" "}
                  <span className="text-[var(--accent-crimson)]">-{Number(sess.exclusion_area_m2).toFixed(2)}</span>
                </div>
              </div>
            </section>
          )}

          {loading || !sess ? (
            <div className="sm-card p-12 text-center text-xs text-[var(--ink-secondary)]">
              {tText(lang, "جاري تحميل الجلسة الهندسية...", "Loading survey session...")}
            </div>
          ) : (
            <>
              {activeTab === "ar" && (
                <WebXrArMeasure
                  lang={lang}
                  suggestedStationM={nextSuggestedStation}
                  rawStationNumbers={draftStations.map((s) => Number(s.station_m))}
                  onSaveMeasuredStation={handleArStationCaptured}
                  onApplyCorrectedStations={handleApplyDriftCorrection}
                />
              )}

              {activeTab === "stations" && (
                <div className="space-y-3.5">
                  {calc && calc.pending_ai_exclusion_area_m2 > 0 && (
                    <div className="flex items-center gap-2.5 rounded-xl border border-[var(--accent-amber)]/40 bg-[var(--accent-amber-bg)] px-3.5 py-2.5 text-xs font-semibold text-[var(--accent-amber-fg)]">
                      <AlertCircle className="size-4 shrink-0" />
                      <span>
                        {tText(
                          lang,
                          `استقطاع مقترح بالذكاء الاصطناعي (${calc.pending_ai_exclusion_area_m2.toFixed(2)} م²) بانتظار موافقة المهندس ولم يُخصم تلقائياً.`,
                          `Pending AI exclusion (${calc.pending_ai_exclusion_area_m2.toFixed(2)} m²) requires engineer approval before deduction.`
                        )}
                      </span>
                    </div>
                  )}

                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <h2 className="text-sm font-bold text-[var(--ink-primary)]">
                      {tText(lang, "محطات الرصيف المتغيرة", "Variable Sidewalk Stations")}
                    </h2>
                    <div className="flex flex-wrap items-center gap-1.5">
                      <button
                        type="button"
                        onClick={() => setActiveTab("ar")}
                        className="inline-flex h-8.5 items-center gap-1.5 rounded-lg bg-[var(--accent-laser)] px-3 text-xs font-bold text-white"
                      >
                        <IconArTransit className="size-3.5" />
                        {tText(lang, "قياس AR", "Measure AR")}
                      </button>
                      <button
                        type="button"
                        disabled={isApprovedLocked}
                        onClick={() => handleAddStation(false)}
                        className="inline-flex h-8.5 items-center gap-1 rounded-lg border border-[var(--border-main)] bg-[var(--bg-surface)] px-2.5 text-xs font-semibold text-[var(--ink-primary)] disabled:opacity-40"
                      >
                        <Plus className="size-3.5" />
                        {tText(lang, "محطة", "Station")}
                      </button>
                      <button
                        type="button"
                        disabled={isApprovedLocked}
                        onClick={() => handleAddStation(true)}
                        className="inline-flex h-8.5 items-center gap-1 rounded-lg border border-[var(--border-main)] bg-[var(--bg-surface)] px-2.5 text-xs font-semibold text-[var(--ink-secondary)] disabled:opacity-40"
                      >
                        <Plus className="size-3.5" />
                        {tText(lang, "ارتداد", "Setback")}
                      </button>
                      <button
                        type="button"
                        disabled={saving || isApprovedLocked}
                        onClick={() => persistStationsList(draftStations, "Updated stations via workspace")}
                        className="inline-flex h-8.5 items-center gap-1.5 rounded-lg bg-[var(--ink-primary)] px-3 text-xs font-bold text-[var(--bg-surface)] disabled:opacity-40"
                      >
                        <Save className="size-3.5" />
                        {saving ? tText(lang, "حفظ...", "Saving...") : tText(lang, "حفظ وحساب", "Save")}
                      </button>
                    </div>
                  </div>

                  <div tabIndex={0} role="region" aria-label="Stations Schedule" className="precision-table-wrap">
                    <table className="precision-table">
                      <thead>
                        <tr>
                          <th scope="col">#</th>
                          <th scope="col">{tText(lang, "المحطة", "Chainage")}</th>
                          <th scope="col">{tText(lang, "المسافة (م)", "Station (m)")}</th>
                          <th scope="col">{tText(lang, "العرض (م)", "Width (m)")}</th>
                          <th scope="col">{tText(lang, "نصف القطر", "Curve R")}</th>
                          <th scope="col">{tText(lang, "ملاحظة", "Note")}</th>
                          <th scope="col" />
                        </tr>
                      </thead>
                      <tbody>
                        {draftStations.map((st, idx) => (
                          <tr key={idx}>
                            <td className="font-metric text-xs text-[var(--ink-muted)]">{idx + 1}</td>
                            <td className="font-metric text-xs font-bold text-[var(--accent-laser-fg)]">
                              {formatStationLabel(Number(st.station_m) || 0)}
                            </td>
                            <td>
                              <input
                                type="number"
                                step="0.05"
                                min="0"
                                disabled={isApprovedLocked}
                                value={st.station_m}
                                onChange={(e) => handleStationField(idx, "station_m", parseFloat(e.target.value) || 0)}
                                className="sm-input font-metric w-20 px-2 py-1 text-xs"
                              />
                            </td>
                            <td>
                              <input
                                type="number"
                                step="0.05"
                                min="0"
                                disabled={isApprovedLocked}
                                value={st.width_m}
                                onChange={(e) => handleStationField(idx, "width_m", parseFloat(e.target.value) || 0)}
                                className="sm-input font-metric w-20 px-2 py-1 text-xs font-bold"
                              />
                            </td>
                            <td>
                              <input
                                type="number"
                                step="0.5"
                                placeholder="—"
                                disabled={isApprovedLocked}
                                value={st.curve_radius_m ?? ""}
                                onChange={(e) =>
                                  handleStationField(idx, "curve_radius_m", e.target.value === "" ? null : parseFloat(e.target.value))
                                }
                                className="sm-input font-metric w-16 px-2 py-1 text-xs"
                              />
                            </td>
                            <td>
                              <input
                                type="text"
                                disabled={isApprovedLocked}
                                value={st.notes ?? ""}
                                onChange={(e) => handleStationField(idx, "notes", e.target.value)}
                                className="sm-input w-36 px-2 py-1 text-xs"
                              />
                            </td>
                            <td>
                              <button
                                type="button"
                                disabled={isApprovedLocked || draftStations.length <= 2}
                                onClick={() => setDraftStations((p) => p.filter((_, i) => i !== idx))}
                                aria-label="Delete station"
                                className="rounded-lg p-1.5 text-[var(--ink-muted)] hover:text-[var(--accent-crimson)] disabled:opacity-30"
                              >
                                <Trash2 className="size-3.5" />
                              </button>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>

                  {calc && (
                    <div className="space-y-2">
                      <h3 className="text-xs font-bold text-[var(--ink-secondary)]">
                        {tText(lang, "تفاصيل المساحة الجزئية والتراكمية — شبه المنحرف", "Trapezoidal Partial & Cumulative Breakdown")}
                      </h3>
                      <div tabIndex={0} role="region" aria-label="Trapezoidal Calculation" className="precision-table-wrap">
                        <table className="precision-table">
                          <thead>
                            <tr>
                              <th scope="col">{tText(lang, "المقطع", "Span")}</th>
                              <th scope="col">L (m)</th>
                              <th scope="col">{tText(lang, "المعادلة", "Formula")}</th>
                              <th scope="col">{tText(lang, "جزئي", "Partial")}</th>
                              <th scope="col">{tText(lang, "تراكمي", "Cumulative")}</th>
                            </tr>
                          </thead>
                          <tbody>
                            {calc.intervals.map((iv, i) => (
                              <tr key={i}>
                                <td className="font-metric text-xs font-semibold">
                                  {iv.start_station_label} - {iv.end_station_label}
                                </td>
                                <td className="font-metric text-xs text-[var(--ink-secondary)]">{iv.length_m.toFixed(2)}</td>
                                <td className="font-metric text-[11px] text-[var(--ink-secondary)]">{iv.formula_used}</td>
                                <td className="font-metric text-xs font-bold text-[var(--ink-primary)]">{iv.horizontal_area_m2.toFixed(2)} m²</td>
                                <td className="font-metric text-xs font-bold text-[var(--accent-emerald)]">{iv.cumulative_horizontal_area_m2.toFixed(2)} m²</td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                    </div>
                  )}

                  {/* Exclusions Manager */}
                  <div className="sm-card space-y-3 p-4">
                    <h3 className="text-xs font-bold text-[var(--ink-primary)]">
                      {tText(lang, "الاستقطاعات والفتحات (منهولات، أحواض أشجار، مداخل)", "Exclusions & Deductions")}
                    </h3>
                    <div className="space-y-2">
                      {bundle.exclusions.map((ex) => (
                        <div
                          key={ex.id}
                          className="flex items-center justify-between gap-2 rounded-xl border border-[var(--border-main)] bg-[var(--bg-subtle)] px-3 py-2.5"
                        >
                          <div className="min-w-0">
                            <div className="truncate text-xs font-bold text-[var(--ink-primary)]">
                              {tText(lang, ex.label_ar, ex.label_en)}
                            </div>
                            <div className="font-metric text-[11px] text-[var(--ink-secondary)]">
                              {ex.shape_type} · <span className="text-[var(--accent-crimson)]">-{Number(ex.computed_area_m2).toFixed(3)} m²</span>
                            </div>
                          </div>
                          <div className="flex items-center gap-1.5">
                            <button
                              type="button"
                              onClick={() => handleToggleExclusion(ex.id, !ex.engineer_approved)}
                              className={`rounded-lg px-2.5 py-1 text-[11px] font-bold ${
                                ex.engineer_approved
                                  ? "bg-[var(--accent-emerald-bg)] text-[var(--accent-emerald)] ring-1 ring-[var(--accent-emerald)]/30"
                                  : "bg-[var(--accent-amber-bg)] text-[var(--accent-amber-fg)] ring-1 ring-[var(--accent-amber)]/35"
                              }`}
                            >
                              {ex.engineer_approved ? tText(lang, "معتمد", "Approved") : tText(lang, "اعتماد الخصم", "Approve")}
                            </button>
                            <button
                              type="button"
                              onClick={() => handleDeleteExclusion(ex.id)}
                              aria-label="Remove exclusion"
                              className="rounded-lg p-1.5 text-[var(--ink-muted)] hover:text-[var(--accent-crimson)]"
                            >
                              <Trash2 className="size-3.5" />
                            </button>
                          </div>
                        </div>
                      ))}
                    </div>

                    <form onSubmit={handleAddExclusion} className="grid grid-cols-2 gap-2 pt-1 sm:grid-cols-6">
                      <input required placeholder={tText(lang, "الاسم عربي", "Arabic label")} value={exLabelAr} onChange={(e) => setExLabelAr(e.target.value)} className="sm-input px-2.5 py-2 text-xs" />
                      <input required placeholder={tText(lang, "الاسم إنجليزي", "English label")} value={exLabelEn} onChange={(e) => setExLabelEn(e.target.value)} className="sm-input px-2.5 py-2 text-xs" />
                      <select value={exShape} onChange={(e) => setExShape(e.target.value as any)} className="sm-input px-2 py-2 text-xs">
                        <option value="RECTANGLE">Rectangle</option>
                        <option value="CIRCLE">Circle</option>
                        <option value="DIRECT_AREA">Area m²</option>
                      </select>
                      {exShape === "RECTANGLE" ? (
                        <>
                          <input type="number" step="0.05" value={exLen} onChange={(e) => setExLen(e.target.value)} placeholder="L (m)" className="sm-input font-metric px-2.5 py-2 text-xs" />
                          <input type="number" step="0.05" value={exWid} onChange={(e) => setExWid(e.target.value)} placeholder="W (m)" className="sm-input font-metric px-2.5 py-2 text-xs" />
                        </>
                      ) : exShape === "CIRCLE" ? (
                        <input type="number" step="0.05" value={exRad} onChange={(e) => setExRad(e.target.value)} placeholder="Radius (m)" className="sm-input font-metric col-span-2 px-2.5 py-2 text-xs" />
                      ) : (
                        <input type="number" step="0.05" value={exDirect} onChange={(e) => setExDirect(e.target.value)} placeholder="Area m²" className="sm-input font-metric col-span-2 px-2.5 py-2 text-xs" />
                      )}
                      <button type="submit" className="rounded-lg bg-[var(--ink-primary)] px-3 py-2 text-xs font-bold text-[var(--bg-surface)]">
                        {tText(lang, "إضافة", "Add")}
                      </button>
                    </form>
                  </div>
                </div>
              )}

              {activeTab === "plan" && (
                <div className="space-y-3.5">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <h2 className="text-sm font-bold text-[var(--ink-primary)]">
                      {tText(lang, "المخطط الهندسي الذكي (2D CAD)", "Architectural 2D CAD Plan")}
                    </h2>
                    <div className="flex items-center gap-1.5">
                      <button
                        type="button"
                        disabled={saving || isApprovedLocked}
                        onClick={() => persistStationsList(draftStations, "Refined 2D blueprint handles")}
                        className="inline-flex h-8.5 items-center gap-1.5 rounded-lg bg-[var(--accent-laser)] px-3.5 text-xs font-bold text-white disabled:opacity-40"
                      >
                        <Save className="size-3.5" />
                        {tText(lang, "حفظ التعديل", "Save Edits")}
                      </button>
                      <a
                        href={`/api/sessions/${sess.id}/export/dxf`}
                        className="inline-flex h-8.5 items-center gap-1.5 rounded-lg border border-[var(--border-main)] bg-[var(--bg-surface)] px-3 text-xs font-bold text-[var(--ink-primary)]"
                      >
                        <Download className="size-3.5 text-[var(--accent-laser)]" />
                        DXF
                      </a>
                      <a
                        href={`/api/sessions/${sess.id}/export/svg?lang=${lang}`}
                        target="_blank"
                        rel="noreferrer"
                        className="inline-flex h-8.5 items-center gap-1.5 rounded-lg border border-[var(--border-main)] bg-[var(--bg-surface)] px-3 text-xs font-bold text-[var(--ink-primary)]"
                      >
                        SVG
                      </a>
                    </div>
                  </div>

                  <SmartBlueprintCanvas
                    lang={lang}
                    stations={draftStations}
                    intervals={calc?.intervals || []}
                    exclusions={bundle.exclusions}
                    readOnly={isApprovedLocked}
                    onWidthChange={(idx, w) => handleStationField(idx, "width_m", w)}
                  />
                </div>
              )}

              {activeTab === "boq" && (
                <div className="space-y-3.5">
                  <form onSubmit={handleAddBoqItem} className="sm-card space-y-3 p-4">
                    <h2 className="text-sm font-bold text-[var(--ink-primary)]">
                      {tText(lang, "حساب الكميات الهندسية (20 بنداً إنشائياً)", "Construction BOQ Calculator (20 Modules)")}
                    </h2>
                    <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-5">
                      <select
                        value={boqCode}
                        onChange={(e) => {
                          setBoqCode(e.target.value);
                          const item = catalog.find((c) => c.code === e.target.value);
                          if (item) {
                            setBoqThickness(String(item.default_thickness_m ?? 0.15));
                            setBoqWaste(String(item.default_waste_pct));
                          }
                        }}
                        className="sm-input col-span-2 px-3 py-2 text-xs"
                      >
                        {catalog.map((c) => (
                          <option key={c.code} value={c.code}>
                            {lang === "ar" ? `${c.name_ar} (${c.default_unit})` : `${c.name_en} (${c.default_unit})`}
                          </option>
                        ))}
                      </select>
                      <input type="number" step="0.01" value={boqThickness} onChange={(e) => setBoqThickness(e.target.value)} placeholder={tText(lang, "السمك (م)", "Thick (m)")} className="sm-input font-metric px-3 py-2 text-xs" />
                      <input type="number" step="0.5" value={boqWaste} onChange={(e) => setBoqWaste(e.target.value)} placeholder={tText(lang, "الهدر %", "Waste %")} className="sm-input font-metric px-3 py-2 text-xs" />
                      <input type="number" step="0.5" value={boqRate} onChange={(e) => setBoqRate(e.target.value)} placeholder={tText(lang, "السعر", "Rate")} className="sm-input font-metric px-3 py-2 text-xs" />
                    </div>
                    {selectedCatalogItem && (
                      <p className="text-[11px] leading-relaxed text-[var(--ink-secondary)]">
                        {tText(lang, selectedCatalogItem.specification_ar, selectedCatalogItem.specification_en)}
                      </p>
                    )}
                    <div className="flex justify-end gap-2">
                      {boqCode === "MANHOLES" && (
                        <input type="number" min="1" value={boqCount} onChange={(e) => setBoqCount(e.target.value)} className="sm-input font-metric w-20 px-2.5 py-2 text-xs" />
                      )}
                      <button type="submit" className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--accent-laser)] px-4 py-2 text-xs font-bold text-white">
                        <Plus className="size-3.5" />
                        {tText(lang, "حساب وإضافة للذرعة", "Calculate & Add")}
                      </button>
                    </div>
                  </form>

                  <div tabIndex={0} role="region" aria-label="BOQ Schedule" className="precision-table-wrap">
                    <table className="precision-table">
                      <thead>
                        <tr>
                          <th scope="col">{tText(lang, "البند", "Work Item")}</th>
                          <th scope="col">{tText(lang, "الوحدة", "Unit")}</th>
                          <th scope="col">{tText(lang, "الصافي", "Net Qty")}</th>
                          <th scope="col">{tText(lang, "الكلفة", "Cost")}</th>
                          <th scope="col" />
                        </tr>
                      </thead>
                      <tbody>
                        {bundle.quantity_items.map((item) => (
                          <tr key={item.id}>
                            <td>
                              <div className="text-xs font-bold text-[var(--ink-primary)]">
                                {tText(lang, item.description_ar, item.description_en)}
                              </div>
                              <div className="font-metric text-[10px] text-[var(--ink-secondary)]">{item.formula_expression}</div>
                            </td>
                            <td className="font-metric text-xs text-[var(--ink-secondary)]">{item.unit}</td>
                            <td className="font-metric text-xs font-bold text-[var(--accent-emerald)]">{Number(item.net_quantity).toFixed(2)}</td>
                            <td className="font-metric text-xs font-semibold text-[var(--ink-primary)]">
                              {item.total_cost != null ? Number(item.total_cost).toLocaleString(undefined, { minimumFractionDigits: 2 }) : "—"}
                            </td>
                            <td>
                              <button type="button" onClick={() => handleDeleteBoqItem(item.id)} aria-label="Delete item" className="rounded-lg p-1.5 text-[var(--ink-muted)] hover:text-[var(--accent-crimson)]">
                                <Trash2 className="size-3.5" />
                              </button>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              )}

              {activeTab === "projects" && (
                <div className="space-y-3.5">
                  <div className="sm-card space-y-3 p-4">
                    <div className="flex items-center justify-between">
                      <h2 className="text-sm font-bold text-[var(--ink-primary)]">
                        {tText(lang, "المشاريع وجلسات الذرعة", "Projects & Survey Sessions")}
                      </h2>
                      <button
                        type="button"
                        onClick={() => newSessionDialogRef.current?.showModal()}
                        className="inline-flex items-center gap-1 rounded-lg bg-[var(--accent-laser)] px-3 py-1.5 text-xs font-bold text-white"
                      >
                        <Plus className="size-3.5" />
                        {tText(lang, "جلسة جديدة", "New Session")}
                      </button>
                    </div>
                    <div className="space-y-2">
                      {companies.flatMap((c) =>
                        c.projects.flatMap((p) =>
                          p.districts.flatMap((d) =>
                            d.streets.flatMap((st) =>
                              st.sides.flatMap((sd) =>
                                sd.sessions.map((s) => {
                                  const active = s.id === selectedSessionId;
                                  return (
                                    <button
                                      key={s.id}
                                      type="button"
                                      onClick={() => {
                                        setSelectedSessionId(s.id);
                                        setActiveTab("stations");
                                      }}
                                      className={`flex w-full items-center justify-between rounded-xl border px-3.5 py-3 text-start transition ${
                                        active
                                          ? "border-[var(--accent-laser)] bg-[var(--accent-laser-bg)]"
                                          : "border-[var(--border-main)] bg-[var(--bg-subtle)] hover:border-[var(--ink-primary)]"
                                      }`}
                                    >
                                      <div className="min-w-0">
                                        <div className="text-xs font-bold text-[var(--ink-primary)]">
                                          {s.session_code} · {tText(lang, s.title_ar, s.title_en)}
                                        </div>
                                        <div className="text-[11px] text-[var(--ink-secondary)]">
                                          {tText(lang, p.name_ar, p.name_en)} · {tText(lang, sd.label_ar, sd.label_en)}
                                        </div>
                                      </div>
                                      <span className="font-metric shrink-0 text-xs font-bold text-[var(--accent-emerald)]" dir="ltr">
                                        {Number(s.net_area_m2).toFixed(2)} m²
                                      </span>
                                    </button>
                                  );
                                })
                              )
                            )
                          )
                        )
                      )}
                    </div>
                  </div>

                  <div className="grid grid-cols-1 gap-3.5 sm:grid-cols-2">
                    <form onSubmit={handleCalibration} className="sm-card space-y-3 p-4">
                      <h3 className="text-xs font-bold text-[var(--ink-primary)]">
                        {tText(lang, "فحص معايرة المسافة المرجعية", "Reference Distance Calibration")}
                      </h3>
                      <div className="grid grid-cols-2 gap-2">
                        <input type="number" step="0.001" value={calExpected} onChange={(e) => setCalExpected(e.target.value)} className="sm-input font-metric px-3 py-2 text-xs" />
                        <input type="number" step="0.001" value={calMeasured} onChange={(e) => setCalMeasured(e.target.value)} className="sm-input font-metric px-3 py-2 text-xs" />
                      </div>
                      <button type="submit" className="w-full rounded-lg bg-[var(--ink-primary)] py-2 text-xs font-bold text-[var(--bg-surface)]">
                        {tText(lang, "تحقق وسجّل المعايرة", "Verify & Log Calibration")}
                      </button>
                    </form>

                    <div className="sm-card space-y-3 p-4">
                      <h3 className="text-xs font-bold text-[var(--ink-primary)]">
                        {tText(lang, "الاعتماد الهندسي (4 مستويات)", "4-Tier Engineering Approval")}
                      </h3>
                      <input value={approverName} onChange={(e) => setApproverName(e.target.value)} className="sm-input w-full px-3 py-2 text-xs" />
                      <input value={approvalNote} onChange={(e) => setApprovalNote(e.target.value)} placeholder={tText(lang, "ملاحظة المصادقة", "Approval remarks")} className="sm-input w-full px-3 py-2 text-xs" />
                      <button type="button" onClick={() => handleApproval("APPROVED")} className="flex w-full items-center justify-center gap-1.5 rounded-lg bg-[var(--accent-emerald)] py-2 text-xs font-bold text-white">
                        <Check className="size-4" />
                        {tText(lang, "اعتماد هندسي نهائي", "Finalize Engineer Approval")}
                      </button>
                    </div>
                  </div>

                  <div className="sm-card space-y-3 p-4">
                    <h3 className="text-xs font-bold text-[var(--ink-primary)]">
                      {tText(lang, "التقارير والرسومات الهندسية", "Engineering Reports & CAD Exports")}
                    </h3>
                    <div className="grid grid-cols-2 gap-2 sm:grid-cols-3">
                      {[
                        { href: `/api/sessions/${sess.id}/export/xlsx?lang=${lang}`, label: "Excel BOQ (.xlsx)", icon: FileSpreadsheet },
                        { href: `/api/sessions/${sess.id}/export/pdf?lang=${lang}`, label: "PDF Report (.pdf)", icon: FileText },
                        { href: `/api/sessions/${sess.id}/export/dxf`, label: "AutoCAD (.dxf)", icon: IconCadBlueprint },
                        { href: `/api/sessions/${sess.id}/export/geojson`, label: "GeoJSON", icon: IconSurveyHub },
                        { href: `/api/sessions/${sess.id}/export/csv`, label: "CSV (UTF-8)", icon: Download },
                        { href: `/api/sessions/${sess.id}/export/svg?lang=${lang}`, label: "2D Plan (.svg)", icon: IconSidewalkSurvey },
                      ].map(({ href, label, icon: Icon }) => (
                        <a
                          key={label}
                          href={href}
                          target="_blank"
                          rel="noreferrer"
                          className="flex items-center gap-2 rounded-xl border border-[var(--border-main)] bg-[var(--bg-subtle)] px-3 py-2.5 text-xs font-bold text-[var(--ink-primary)] transition hover:border-[var(--accent-laser)]"
                        >
                          <Icon className="size-4 shrink-0 text-[var(--accent-laser)]" />
                          <span className="truncate">{label}</span>
                        </a>
                      ))}
                    </div>
                  </div>
                </div>
              )}
            </>
          )}
        </main>

        {/* SWISS INDUSTRIAL BOTTOM NAVIGATION BAR WITH ELEVATED LEICA LASER-RED AR BUTTON */}
        <nav
          aria-label={tText(lang, "شريط التنقل الرئيسي", "Primary Navigation")}
          className="safe-bottom fixed bottom-0 z-30 w-full max-w-[inherit] border-t border-[var(--border-main)] bg-[var(--bg-nav)] px-2 pt-1.5 backdrop-blur-lg"
        >
          <div className="grid grid-cols-5 items-end">
            {(
              [
                { id: "stations", ar: "الذرعات", en: "Survey", Icon: IconSidewalkSurvey },
                { id: "plan", ar: "المخطط", en: "Plan", Icon: IconCadBlueprint },
                { id: "ar", ar: "القياس AR", en: "AR Cam", Icon: IconArTransit, center: true },
                { id: "boq", ar: "الكميات", en: "BOQ", Icon: IconBoqQuantities },
                { id: "projects", ar: "المشاريع", en: "Projects", Icon: IconSurveyHub },
              ] as const
            ).map((item) => {
              const Icon = item.Icon;
              const active = activeTab === item.id;
              if ("center" in item && item.center) {
                return (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => setActiveTab(item.id)}
                    aria-current={active ? "page" : undefined}
                    className="flex flex-col items-center gap-1 pb-1"
                  >
                    <span
                      style={active ? { boxShadow: "var(--shadow-fab)" } : undefined}
                      className={`-mt-5 flex size-13 items-center justify-center rounded-full border-[3px] border-[var(--bg-shell)] transition ${
                        active
                          ? "bg-[var(--accent-laser)] text-white"
                          : "bg-[var(--bg-surface)] text-[var(--accent-laser)] ring-1 ring-[var(--border-main)]"
                      }`}
                    >
                      <Icon className="size-6" />
                    </span>
                    <span className={`text-[10px] font-bold ${active ? "text-[var(--accent-laser-fg)]" : "text-[var(--ink-secondary)]"}`}>
                      {tText(lang, item.ar, item.en)}
                    </span>
                  </button>
                );
              }
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => setActiveTab(item.id)}
                  aria-current={active ? "page" : undefined}
                  className={`flex flex-col items-center gap-1 py-1.5 transition ${
                    active ? "text-[var(--ink-primary)]" : "text-[var(--ink-muted)] hover:text-[var(--ink-primary)]"
                  }`}
                >
                  <span className={`relative flex items-center justify-center ${active ? "text-[var(--accent-laser)]" : ""}`}>
                    <Icon className="size-5" />
                  </span>
                  <span className={`text-[10px] ${active ? "font-bold text-[var(--ink-primary)]" : "font-medium"}`}>
                    {tText(lang, item.ar, item.en)}
                  </span>
                </button>
              );
            })}
          </div>
        </nav>
      </div>

      {/* Native <dialog> Modal for New Survey Session */}
      <dialog
        ref={newSessionDialogRef}
        className="sm-modal"
        aria-labelledby="new-sess-heading"
        {...({ closedby: "closerequest" } as Record<string, string>)}
      >
        <div className="p-5">
          <div className="mb-4 flex items-center justify-between border-b border-[var(--border-main)] pb-3">
            <h2 id="new-sess-heading" className="text-sm font-bold text-[var(--ink-primary)]">
              {tText(lang, "إنشاء جلسة ذرعة جديدة", "Create New Survey Session")}
            </h2>
            <button
              type="button"
              onClick={() => newSessionDialogRef.current?.close()}
              aria-label="Close"
              className="rounded-lg p-1 text-[var(--ink-secondary)] hover:text-[var(--ink-primary)]"
            >
              <X className="size-4" />
            </button>
          </div>
          <form onSubmit={handleCreateSession} className="space-y-3 text-xs">
            <select value={newSideId} onChange={(e) => setNewSideId(e.target.value)} className="sm-input w-full px-3 py-2.5">
              {allSides.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.label}
                </option>
              ))}
            </select>
            <div className="grid grid-cols-2 gap-2">
              <input required value={newSessCode} onChange={(e) => setNewSessCode(e.target.value)} className="sm-input font-metric px-3 py-2" />
              <select value={newMethod} onChange={(e) => setNewMethod(e.target.value)} className="sm-input px-2.5 py-2">
                <option value="ARCORE_RAW_DEPTH">ARCore + Raw Depth</option>
                <option value="BLUETOOTH_LASER">Bluetooth Laser</option>
                <option value="GNSS_RTK_FIX">RTK GNSS FIX</option>
                <option value="MANUAL_TAPE">Manual Survey Tape</option>
              </select>
            </div>
            <input required value={newTitleAr} onChange={(e) => setNewTitleAr(e.target.value)} placeholder="العنوان بالعربية" className="sm-input w-full px-3 py-2" />
            <input required value={newTitleEn} onChange={(e) => setNewTitleEn(e.target.value)} placeholder="English Title" className="sm-input w-full px-3 py-2" />
            <input required value={newEngineer} onChange={(e) => setNewEngineer(e.target.value)} placeholder="Engineer Name" className="sm-input w-full px-3 py-2" />
            <div className="flex justify-end gap-2 pt-2">
              <button type="button" onClick={() => newSessionDialogRef.current?.close()} className="rounded-lg border border-[var(--border-main)] px-4 py-2 font-semibold text-[var(--ink-secondary)]">
                {tText(lang, "إلغاء", "Cancel")}
              </button>
              <button type="submit" className="rounded-lg bg-[var(--accent-laser)] px-4 py-2 font-bold text-white">
                {tText(lang, "إنشاء الجلسة", "Create")}
              </button>
            </div>
          </form>
        </div>
      </dialog>
    </div>
  );
}
