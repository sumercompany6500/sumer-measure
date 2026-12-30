"use client";

import React, { useEffect, useRef, useState } from "react";
import * as THREE from "three";
import {
  AlertTriangle,
  Check,
  ChevronUp,
  Lock,
  Plus,
  Trash2,
  Undo2,
  Unlock,
  Upload,
  X,
} from "lucide-react";
import type { Lang } from "@/lib/types";
import { formatStationLabel, tText } from "@/lib/i18n";
import {
  IconArTransit,
  IconDriftScale,
  IconLaserSensor,
  IconVisionObjects,
} from "@/components/EngineeringIcons";

type ArMode = "SIDEWALK_WIDTH" | "POINT_DISTANCE" | "POLYGON_AREA" | "HEIGHT_WALL";
type ActiveSheet = "vision" | "instruments" | "drift" | null;

interface PersistentArItem {
  id: string;
  label: string;
  mode: ArMode;
  meters: number;
  areaM2: number | null;
  surfaceLabel: string;
  locked: boolean;
}

interface VisionDetectedObject {
  id: string;
  label_ar: string;
  label_en: string;
  vertices_count: number;
  aspect_ratio: number;
  length_px: number;
  width_px: number;
  oriented_bbox: { x_norm: number; y_norm: number }[];
  polygon: { x_norm: number; y_norm: number }[];
  metric_estimate: {
    length_m: number;
    width_m: number;
    perimeter_m: number;
    surface_area_m2: number;
    height_m?: number;
    estimated_volume_m3?: number;
  } | null;
  provenance: string;
  engineer_approved: boolean;
}

interface VisionResponse {
  engine: string;
  image_width_px: number;
  image_height_px: number;
  calibration_notice: string;
  corners_detected: number;
  corners: { x_norm: number; y_norm: number }[];
  objects_detected: number;
  objects: VisionDetectedObject[];
}

interface Props {
  lang: Lang;
  suggestedStationM: number;
  rawStationNumbers: number[];
  onSaveMeasuredStation: (stationM: number, widthM: number, method: string, note: string) => Promise<void>;
  onApplyCorrectedStations?: (correctedStationsM: number[]) => Promise<void>;
}

function calcPolygonAreaXZ(points: THREE.Vector3[]): number {
  if (points.length < 3) return 0;
  let sum = 0;
  for (let i = 0; i < points.length; i++) {
    const a = points[i];
    const b = points[(i + 1) % points.length];
    sum += a.x * b.z - b.x * a.z;
  }
  return Math.abs(sum) * 0.5;
}

function classifyMatrixSurface(matrix: THREE.Matrix4, lang: Lang): { label: string; tiltDeg: number } {
  const normal = new THREE.Vector3(0, 1, 0).transformDirection(matrix).normalize();
  const tiltDeg = THREE.MathUtils.radToDeg(Math.acos(Math.min(1, Math.abs(normal.y))));
  if (tiltDeg <= 8) {
    return {
      label: normal.y >= 0 ? tText(lang, "أرضية أفقية", "Floor / Horizontal") : tText(lang, "سقف أفقي", "Ceiling"),
      tiltDeg,
    };
  }
  if (Math.abs(90 - tiltDeg) <= 8) {
    return { label: tText(lang, "جدار عمودي", "Vertical Wall"), tiltDeg };
  }
  return {
    label: tText(lang, `سطح مائل (${tiltDeg.toFixed(0)}°)`, `Inclined (${tiltDeg.toFixed(0)}°)`),
    tiltDeg,
  };
}

export function WebXrArMeasure({
  lang,
  suggestedStationM,
  rawStationNumbers,
  onSaveMeasuredStation,
  onApplyCorrectedStations,
}: Props) {
  // Native One UI / Apple Measure Slide-Up Bottom Sheet State
  const [activeSheet, setActiveSheet] = useState<ActiveSheet>(null);
  const sheetDialogRef = useRef<HTMLDialogElement | null>(null);

  // --- WebXR ARCore State ---
  const [xrSupported, setXrSupported] = useState<boolean | null>(null);
  const [xrActive, setXrActive] = useState(false);
  const [mode, setMode] = useState<ArMode>("SIDEWALK_WIDTH");
  const [surfaceLocked, setSurfaceLocked] = useState(false);
  const [surfaceLabel, setSurfaceLabel] = useState<string>("");
  const [anchorCount, setAnchorCount] = useState(0);
  const [liveDistanceM, setLiveDistanceM] = useState<number | null>(null);
  const [lastCompletedM, setLastCompletedM] = useState<number | null>(null);
  const [polygonAreaM2, setPolygonAreaM2] = useState<number | null>(null);
  const [persistentItems, setPersistentItems] = useState<PersistentArItem[]>([]);
  const [stationInput, setStationInput] = useState(suggestedStationM.toFixed(2));
  const [statusError, setStatusError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const overlayRef = useRef<HTMLDivElement | null>(null);
  const xrSessionRef = useRef<XRSession | null>(null);
  const anchorsRef = useRef<THREE.Vector3[]>([]);
  const xrAnchorsRef = useRef<any[]>([]);
  const reticlePoseRef = useRef<THREE.Vector3 | null>(null);
  const reticleHitRef = useRef<XRHitTestResult | null>(null);
  const lineMeshRef = useRef<THREE.Line | null>(null);
  const markerGroupRef = useRef<THREE.Group | null>(null);
  const modeRef = useRef<ArMode>(mode);
  const surfaceLabelRef = useRef<string>("");

  // --- OpenCV Real Photo Object & Boundary Analysis State ---
  const [photoDataUrl, setPhotoDataUrl] = useState<string | null>(null);
  const [scalePpm, setScalePpm] = useState<string>("1000");
  const [assumedHeightM, setAssumedHeightM] = useState<string>("0.075");
  const [visionLoading, setVisionLoading] = useState(false);
  const [visionResult, setVisionResult] = useState<VisionResponse | null>(null);
  const [visionError, setVisionError] = useState<string | null>(null);

  // --- External Instruments (RTK NMEA, BLE Laser, Drift Correction) ---
  const [nmeaInput, setNmeaInput] = useState(
    "$GNGGA,081520.00,3317.8105,N,04425.2663,E,4,18,0.6,34.250,M,-12.4,M,1.0,0000*4F"
  );
  const [nmeaOut, setNmeaOut] = useState<Record<string, any> | null>(null);
  const [laserSlope, setLaserSlope] = useState("2.150");
  const [laserTilt, setLaserTilt] = useState("3.5");
  const [laserOut, setLaserOut] = useState<Record<string, any> | null>(null);
  const [driftRefLen, setDriftRefLen] = useState("90.00");
  const [driftOut, setDriftOut] = useState<Record<string, any> | null>(null);

  useEffect(() => {
    modeRef.current = mode;
  }, [mode]);

  useEffect(() => {
    setStationInput(suggestedStationM.toFixed(2));
  }, [suggestedStationM]);

  // Synchronize native <dialog className="sm-sheet"> open/close state
  useEffect(() => {
    const dlg = sheetDialogRef.current;
    if (!dlg) return;
    if (activeSheet && !dlg.open) {
      dlg.showModal();
    } else if (!activeSheet && dlg.open) {
      dlg.close();
    }
  }, [activeSheet]);

  useEffect(() => {
    let active = true;
    const nav = navigator as Navigator & { xr?: XRSystem };
    if (!nav.xr) {
      setXrSupported(false);
      return;
    }
    nav.xr
      .isSessionSupported("immersive-ar")
      .then((ok) => {
        if (active) setXrSupported(ok);
      })
      .catch(() => {
        if (active) setXrSupported(false);
      });
    return () => {
      active = false;
    };
  }, []);

  const computeDistanceForMode = (a: THREE.Vector3, b: THREE.Vector3): number => {
    if (modeRef.current === "HEIGHT_WALL") return Math.abs(b.y - a.y);
    if (modeRef.current === "SIDEWALK_WIDTH") return Math.hypot(b.x - a.x, b.z - a.z);
    return a.distanceTo(b);
  };

  const rebuildAnchorsGeometry = () => {
    const group = markerGroupRef.current;
    const line = lineMeshRef.current;
    const pts = anchorsRef.current;

    if (group) {
      while (group.children.length > 0) group.remove(group.children[0]);
      const sphereGeo = new THREE.SphereGeometry(0.014, 16, 16);
      const sphereMat = new THREE.MeshBasicMaterial({ color: 0xd92d20 });
      for (const p of pts) {
        const m = new THREE.Mesh(sphereGeo, sphereMat);
        m.position.copy(p);
        group.add(m);
      }
    }
    if (line) {
      const geo = new THREE.BufferGeometry().setFromPoints(pts);
      line.geometry.dispose();
      line.geometry = geo;
    }

    setAnchorCount(pts.length);
    if (pts.length >= 2) {
      setLastCompletedM(computeDistanceForMode(pts[pts.length - 2], pts[pts.length - 1]));
    } else {
      setLastCompletedM(null);
    }
    if (modeRef.current === "POLYGON_AREA" && pts.length >= 3) {
      setPolygonAreaM2(calcPolygonAreaXZ(pts));
    } else {
      setPolygonAreaM2(null);
    }
  };

  const startWebXrSession = async () => {
    setStatusError(null);
    const nav = navigator as Navigator & { xr?: XRSystem };
    if (!nav.xr || !overlayRef.current) {
      setStatusError(tText(lang, "WebXR غير مدعوم في هذا المتصفح.", "WebXR is not supported here."));
      return;
    }
    try {
      const session = await nav.xr.requestSession("immersive-ar", {
        requiredFeatures: ["hit-test"],
        optionalFeatures: ["anchors", "dom-overlay", "depth-sensing"],
        domOverlay: { root: overlayRef.current },
      } as XRSessionInit);

      xrSessionRef.current = session;
      setXrActive(true);
      anchorsRef.current = [];
      xrAnchorsRef.current = [];

      const renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true });
      renderer.setPixelRatio(window.devicePixelRatio);
      renderer.setSize(window.innerWidth, window.innerHeight);
      renderer.xr.enabled = true;

      const scene = new THREE.Scene();
      const camera = new THREE.PerspectiveCamera();

      const reticleGeo = new THREE.RingGeometry(0.032, 0.044, 36).rotateX(-Math.PI / 2);
      const reticleMat = new THREE.MeshBasicMaterial({ color: 0xd92d20, side: THREE.DoubleSide });
      const reticle = new THREE.Mesh(reticleGeo, reticleMat);
      reticle.matrixAutoUpdate = false;
      reticle.visible = false;
      scene.add(reticle);

      const dotMesh = new THREE.Mesh(
        new THREE.CircleGeometry(0.008, 24).rotateX(-Math.PI / 2),
        new THREE.MeshBasicMaterial({ color: 0xffffff })
      );
      reticle.add(dotMesh);

      const markerGroup = new THREE.Group();
      markerGroupRef.current = markerGroup;
      scene.add(markerGroup);

      const lineMesh = new THREE.Line(new THREE.BufferGeometry(), new THREE.LineBasicMaterial({ color: 0xffffff }));
      lineMeshRef.current = lineMesh;
      scene.add(lineMesh);

      renderer.xr.setReferenceSpaceType("local");
      await renderer.xr.setSession(session);

      const viewerSpace = await session.requestReferenceSpace("viewer");
      const hitTestSource = session.requestHitTestSource
        ? await session.requestHitTestSource({ space: viewerSpace })
        : null;

      session.addEventListener("end", () => {
        setXrActive(false);
        setSurfaceLocked(false);
        xrSessionRef.current = null;
        renderer.setAnimationLoop(null);
        renderer.dispose();
      });

      renderer.setAnimationLoop((_t, frame) => {
        if (!frame) return;
        const refSpace = renderer.xr.getReferenceSpace();
        if (!refSpace) return;

        if (xrAnchorsRef.current.length > 0 && xrAnchorsRef.current.length === anchorsRef.current.length) {
          let moved = false;
          xrAnchorsRef.current.forEach((xa, idx) => {
            if (!xa?.anchorSpace) return;
            const aPose = frame.getPose(xa.anchorSpace, refSpace);
            if (aPose) {
              const p = aPose.transform.position;
              anchorsRef.current[idx].set(p.x, p.y, p.z);
              moved = true;
            }
          });
          if (moved) rebuildAnchorsGeometry();
        }

        if (hitTestSource) {
          const hits = frame.getHitTestResults(hitTestSource);
          if (hits.length > 0) {
            const pose = hits[0].getPose(refSpace);
            if (pose) {
              reticle.visible = true;
              reticle.matrix.fromArray(pose.transform.matrix);
              reticleHitRef.current = hits[0];
              const pos = new THREE.Vector3().setFromMatrixPosition(reticle.matrix);
              reticlePoseRef.current = pos;

              const surf = classifyMatrixSurface(reticle.matrix, lang);
              surfaceLabelRef.current = surf.label;
              setSurfaceLabel(surf.label);
              setSurfaceLocked(true);

              if (anchorsRef.current.length > 0) {
                setLiveDistanceM(computeDistanceForMode(anchorsRef.current[anchorsRef.current.length - 1], pos));
              } else {
                setLiveDistanceM(null);
              }
            }
          } else {
            reticle.visible = false;
            reticlePoseRef.current = null;
            reticleHitRef.current = null;
            setSurfaceLocked(false);
          }
        }
        renderer.render(scene, camera);
      });
    } catch (err) {
      setStatusError(err instanceof Error ? err.message : String(err));
      setXrActive(false);
    }
  };

  const handlePlacePoint = async () => {
    if (!surfaceLocked || !reticlePoseRef.current) return;
    if (mode === "SIDEWALK_WIDTH" && anchorsRef.current.length >= 2) {
      if (lastCompletedM != null) {
        setPersistentItems((prev) => [
          {
            id: `ar-${Date.now()}`,
            label: `W-${prev.length + 1}`,
            mode,
            meters: lastCompletedM,
            areaM2: polygonAreaM2,
            surfaceLabel: surfaceLabelRef.current || "Surface",
            locked: false,
          },
          ...prev,
        ]);
      }
      anchorsRef.current = [];
      xrAnchorsRef.current = [];
    }

    let createdXrAnchor: any = null;
    const hitAny = reticleHitRef.current as any;
    if (hitAny && typeof hitAny.createAnchor === "function") {
      try {
        createdXrAnchor = await hitAny.createAnchor();
      } catch {
        createdXrAnchor = null;
      }
    }

    anchorsRef.current = [...anchorsRef.current, reticlePoseRef.current.clone()];
    xrAnchorsRef.current = [...xrAnchorsRef.current, createdXrAnchor];
    rebuildAnchorsGeometry();
  };

  const handleUndo = () => {
    if (anchorsRef.current.length === 0) return;
    anchorsRef.current = anchorsRef.current.slice(0, -1);
    xrAnchorsRef.current = xrAnchorsRef.current.slice(0, -1);
    rebuildAnchorsGeometry();
  };

  const handleClear = () => {
    anchorsRef.current = [];
    xrAnchorsRef.current = [];
    setLiveDistanceM(null);
    rebuildAnchorsGeometry();
  };

  const handleSaveToSidewalk = async () => {
    if (lastCompletedM == null || lastCompletedM <= 0.05) return;
    setSaving(true);
    try {
      await onSaveMeasuredStation(
        parseFloat(stationInput) || suggestedStationM,
        Number(lastCompletedM.toFixed(3)),
        "ARCORE_RAW_DEPTH",
        `WebXR ARCore (${surfaceLabel || "Surface"})`
      );
      handleClear();
    } finally {
      setSaving(false);
    }
  };

  // --- OpenCV Real Photo Analysis Handlers ---
  const handleFileUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      setPhotoDataUrl(String(reader.result));
      setVisionResult(null);
      setVisionError(null);
    };
    reader.readAsDataURL(file);
  };

  const runOpenCvAnalysis = async () => {
    if (!photoDataUrl) return;
    setVisionLoading(true);
    setVisionError(null);
    try {
      const ppmVal = parseFloat(scalePpm);
      const hVal = parseFloat(assumedHeightM);
      const res = await fetch("/api/vision/analyze", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          image_base64: photoDataUrl,
          pixels_per_meter: Number.isFinite(ppmVal) && ppmVal > 0 ? ppmVal : null,
          assumed_height_m: Number.isFinite(hVal) && hVal > 0 ? hVal : null,
        }),
      });
      const json = await res.json();
      if (!res.ok) throw new Error(json.detail || "Vision analysis failed");
      setVisionResult(json);
    } catch (err) {
      setVisionError(String(err));
    } finally {
      setVisionLoading(false);
    }
  };

  // --- External Instruments & Drift Handlers ---
  const runNmeaVerify = async () => {
    const res = await fetch("/api/calc/nmea-parse", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ gga_sentence: nmeaInput }),
    });
    setNmeaOut(await res.json());
  };

  const runLaserProject = async () => {
    const res = await fetch("/api/calc/laser-project", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        slope_distance_m: parseFloat(laserSlope) || 1.0,
        inclination_deg: parseFloat(laserTilt) || 0.0,
      }),
    });
    setLaserOut(await res.json());
  };

  const runDriftCorrection = async () => {
    if (rawStationNumbers.length < 2) return;
    const res = await fetch("/api/calc/drift-correction", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        raw_stations_m: rawStationNumbers,
        reference_total_length_m: parseFloat(driftRefLen) || 90.0,
      }),
    });
    setDriftOut(await res.json());
  };

  const modes: { id: ArMode; ar: string; en: string }[] = [
    { id: "SIDEWALK_WIDTH", ar: "عرض رصيف", en: "Width" },
    { id: "POINT_DISTANCE", ar: "مسافة", en: "Distance" },
    { id: "POLYGON_AREA", ar: "مضلع", en: "Polygon" },
    { id: "HEIGHT_WALL", ar: "ارتفاع", en: "Height" },
  ];

  const closeSheet = () => setActiveSheet(null);

  return (
    <div className="space-y-3">
      {/* ============================================================
          CLEAN LEICA / APPLE MEASURE AR VIEWPORT STAGE (NO DOUBLE TABS!)
         ============================================================ */}
      <div
        ref={overlayRef}
        className={
          xrActive
            ? "fixed inset-0 z-50 flex flex-col justify-between p-4"
            : "sm-card overflow-hidden"
        }
      >
        {/* Single Crisp AR Mode Selector + Sensor Status */}
        <div className="flex flex-col gap-2.5 border-b border-[var(--border-soft)] p-3">
          <div className="grid grid-cols-4 gap-1 rounded-xl bg-[var(--bg-subtle)] p-1">
            {modes.map((m) => {
              const active = mode === m.id;
              return (
                <button
                  key={m.id}
                  type="button"
                  onClick={() => {
                    setMode(m.id);
                    handleClear();
                  }}
                  className={`rounded-lg py-1.5 text-xs font-bold transition ${
                    active
                      ? "bg-[var(--bg-surface)] text-[var(--ink-primary)] shadow-2xs ring-1 ring-[var(--border-main)]"
                      : "text-[var(--ink-secondary)] hover:text-[var(--ink-primary)]"
                  }`}
                >
                  {tText(lang, m.ar, m.en)}
                </button>
              );
            })}
          </div>

          <div className="flex items-center justify-between gap-2 text-[11px]">
            <div className="inline-flex min-w-0 items-center gap-2 font-semibold text-[var(--ink-primary)]">
              <span
                className={`size-2 shrink-0 rounded-full ${
                  xrActive && surfaceLocked
                    ? "bg-[var(--accent-emerald)]"
                    : xrSupported
                    ? "bg-[var(--accent-laser)]"
                    : "bg-[var(--ink-muted)]"
                }`}
              />
              <span className="truncate">
                {xrActive
                  ? surfaceLocked
                    ? `${surfaceLabel} · Spatial Anchors`
                    : tText(lang, "وجّه الكاميرا ببطء لمسح السطح...", "Move slowly to detect plane...")
                  : xrSupported
                  ? tText(lang, "ARCore WebXR جاهز للقياس المكاني", "ARCore WebXR Spatial Tracking Ready")
                  : tText(lang, "كاميرا ARCore متاحة على Galaxy S24 Ultra", "ARCore Camera ready on Galaxy S24 Ultra")}
              </span>
            </div>

            <span className="font-metric shrink-0 rounded-md border border-[var(--border-main)] bg-[var(--bg-subtle)] px-2 py-0.5 text-[10px] font-bold text-[var(--ink-secondary)]" dir="ltr">
              NEXT {formatStationLabel(suggestedStationM)}
            </span>

            {xrActive && (
              <button
                type="button"
                onClick={() => xrSessionRef.current?.end()}
                aria-label="Close AR"
                className="flex size-8 items-center justify-center rounded-full bg-black/75 text-white"
              >
                <X className="size-4" />
              </button>
            )}
          </div>
        </div>

        {/* Optical Viewfinder Area */}
        {xrActive ? (
          <div className="flex flex-1 flex-col items-center justify-center gap-4">
            {(liveDistanceM != null || lastCompletedM != null) && (
              <div className="rounded-full border border-white/25 bg-black/80 px-6 py-2 shadow-xl backdrop-blur-md">
                <span className="font-metric text-2xl font-bold tracking-tight text-white" dir="ltr">
                  {(liveDistanceM ?? lastCompletedM ?? 0).toFixed(2)} m
                </span>
              </div>
            )}
            {polygonAreaM2 != null && (
              <div className="font-metric rounded-full bg-[var(--accent-emerald)] px-4 py-1 text-sm font-bold text-white" dir="ltr">
                {polygonAreaM2.toFixed(2)} m²
              </div>
            )}
            {/* Apple Measure / Leica Optical Reticle */}
            <div className="relative flex size-20 items-center justify-center">
              <div
                className={`size-16 rounded-full border-2 transition ${
                  surfaceLocked ? "scale-95 border-[#EF4444]" : "scale-110 border-white/40"
                }`}
              />
              <div className="absolute size-2 rounded-full bg-white" />
            </div>
          </div>
        ) : (
          <div className="p-3">
            {/* Sleek Precision Optical Instrument Stage */}
            <div className="relative overflow-hidden rounded-2xl border border-[#22262f] bg-[#111318] px-5 py-7 text-center text-white">
              {/* Optical Corner Brackets */}
              <span className="pointer-events-none absolute left-3.5 top-3.5 size-4 border-l-2 border-t-2 border-white/25" />
              <span className="pointer-events-none absolute right-3.5 top-3.5 size-4 border-r-2 border-t-2 border-white/25" />
              <span className="pointer-events-none absolute bottom-3.5 left-3.5 size-4 border-b-2 border-l-2 border-white/25" />
              <span className="pointer-events-none absolute bottom-3.5 right-3.5 size-4 border-b-2 border-r-2 border-white/25" />

              {/* Subtle Optical Hairline Crosshair */}
              <div className="mx-auto mb-4 flex size-20 items-center justify-center rounded-full border border-white/15 bg-white/[0.03]">
                <div className="relative flex size-14 items-center justify-center rounded-full border border-[#EF4444]/80">
                  <span className="absolute h-px w-16 bg-[#EF4444]/40" />
                  <span className="absolute h-16 w-px bg-[#EF4444]/40" />
                  <span className="size-2 rounded-full bg-[#EF4444]" />
                </div>
              </div>

              <h2 className="text-sm font-bold tracking-tight text-white">
                {tText(lang, "عدسة القياس بالواقع المعزز — ARCore", "Precision ARCore Optical Viewfinder")}
              </h2>
              <p className="mx-auto mt-1 max-w-sm text-[11px] leading-relaxed text-zinc-400">
                {tText(
                  lang,
                  "التقاط تلقائي للأرضيات والجدران والأسطح المائلة مع مراسي مكانية ثابتة (Spatial Anchors) وقفل أمان عند فقدان التتبع.",
                  "Auto floor, wall & slope snapping with persistent 3D spatial anchors and tracking-loss guard."
                )}
              </p>

              {statusError && (
                <div className="mx-auto mt-3 max-w-sm rounded-xl border border-red-500/40 bg-red-500/15 px-3 py-2 text-[11px] text-red-200">
                  {statusError}
                </div>
              )}

              <div className="mx-auto mt-4 max-w-xs">
                <button
                  type="button"
                  disabled={!xrSupported}
                  onClick={startWebXrSession}
                  className="flex h-11 w-full items-center justify-center gap-2 rounded-full bg-[var(--accent-laser)] px-5 text-xs font-bold text-white shadow-lg transition hover:bg-[var(--accent-laser-hover)] disabled:cursor-not-allowed disabled:bg-white/10 disabled:text-zinc-400"
                >
                  <IconArTransit className="size-4" />
                  {xrSupported
                    ? tText(lang, "تشغيل الكاميرا والقياس المباشر", "Start Live ARCore Measure")
                    : tText(lang, "متاح عبر Chrome في Galaxy S24 Ultra", "Open on Galaxy S24 Ultra Chrome")}
                </button>
              </div>

              {/* Compact Instrument Spec Footer */}
              <div className="mt-5 flex flex-wrap items-center justify-center gap-x-4 gap-y-1 border-t border-white/10 pt-3 font-metric text-[10px] text-zinc-400" dir="ltr">
                <span>PLANES: H / V / SLOPE</span>
                <span>·</span>
                <span>ANCHORS: 3D PERSISTENT</span>
                <span>·</span>
                <span>S24 ULTRA DEPTH API</span>
              </div>
            </div>
          </div>
        )}

        {/* Active WebXR Bottom Capture Controls */}
        {xrActive && (
          <div className="space-y-3 rounded-3xl bg-black/80 p-4 backdrop-blur-md">
            {mode === "SIDEWALK_WIDTH" && lastCompletedM != null && (
              <div className="flex items-center gap-2 rounded-2xl border border-white/10 bg-zinc-900 p-2">
                <input
                  type="number"
                  step="0.1"
                  value={stationInput}
                  onChange={(e) => setStationInput(e.target.value)}
                  className="font-metric w-24 rounded-xl border border-white/15 bg-black px-3 py-2 text-xs text-white"
                />
                <button
                  type="button"
                  disabled={saving}
                  onClick={handleSaveToSidewalk}
                  className="flex flex-1 items-center justify-center gap-1.5 rounded-xl bg-[var(--accent-emerald)] py-2 text-xs font-bold text-white"
                >
                  <Check className="size-4" />
                  {tText(lang, `حفظ ${lastCompletedM.toFixed(2)} م كمحطة`, `Save ${lastCompletedM.toFixed(2)} m`)}
                </button>
              </div>
            )}
            <div className="flex items-center justify-around">
              <button
                type="button"
                onClick={handleUndo}
                disabled={anchorCount === 0}
                aria-label="Undo"
                className="flex size-12 items-center justify-center rounded-full bg-white/12 text-white disabled:opacity-35"
              >
                <Undo2 className="size-5" />
              </button>
              <button
                type="button"
                onClick={handlePlacePoint}
                disabled={!surfaceLocked}
                aria-label="Place anchor"
                className="flex size-[72px] items-center justify-center rounded-full border-[3px] border-white p-1.5 disabled:border-white/30"
              >
                <span
                  className={`flex size-full items-center justify-center rounded-full ${
                    surfaceLocked ? "bg-[var(--accent-laser)] text-white" : "bg-zinc-700 text-zinc-400"
                  }`}
                >
                  {surfaceLocked ? <Plus className="size-7" strokeWidth={2.5} /> : <Lock className="size-5" />}
                </span>
              </button>
              <button
                type="button"
                onClick={handleClear}
                disabled={anchorCount === 0}
                aria-label="Clear"
                className="flex size-12 items-center justify-center rounded-full bg-white/12 text-white disabled:opacity-35"
              >
                <Trash2 className="size-5" />
              </button>
            </div>
          </div>
        )}
      </div>

      {/* ============================================================
          FLOATING PRECISION TOOLS DOCK (OPENS CLEAN BOTTOM SHEETS)
         ============================================================ */}
      {!xrActive && (
        <div className="grid grid-cols-3 gap-2">
          <button
            type="button"
            onClick={() => setActiveSheet("vision")}
            className="sm-card flex flex-col items-center justify-center gap-1.5 px-2 py-3 text-center transition hover:border-[var(--accent-laser)]"
          >
            <span className="flex size-9 items-center justify-center rounded-xl bg-[var(--bg-subtle)] text-[var(--ink-primary)]">
              <IconVisionObjects className="size-4.5" />
            </span>
            <span className="text-[11px] font-bold text-[var(--ink-primary)]">
              {tText(lang, "كشف الأجسام", "OpenCV Scan")}
            </span>
            <span className="inline-flex items-center gap-0.5 text-[10px] text-[var(--ink-muted)]">
              <ChevronUp className="size-3" />
              OpenCV 5.1
            </span>
          </button>

          <button
            type="button"
            onClick={() => setActiveSheet("instruments")}
            className="sm-card flex flex-col items-center justify-center gap-1.5 px-2 py-3 text-center transition hover:border-[var(--accent-laser)]"
          >
            <span className="flex size-9 items-center justify-center rounded-xl bg-[var(--bg-subtle)] text-[var(--ink-primary)]">
              <IconLaserSensor className="size-4.5" />
            </span>
            <span className="text-[11px] font-bold text-[var(--ink-primary)]">
              {tText(lang, "RTK والليزر", "RTK & Laser")}
            </span>
            <span className="inline-flex items-center gap-0.5 text-[10px] text-[var(--ink-muted)]">
              <ChevronUp className="size-3" />
              NMEA · BLE
            </span>
          </button>

          <button
            type="button"
            onClick={() => setActiveSheet("drift")}
            className="sm-card flex flex-col items-center justify-center gap-1.5 px-2 py-3 text-center transition hover:border-[var(--accent-laser)]"
          >
            <span className="flex size-9 items-center justify-center rounded-xl bg-[var(--bg-subtle)] text-[var(--ink-primary)]">
              <IconDriftScale className="size-4.5" />
            </span>
            <span className="text-[11px] font-bold text-[var(--ink-primary)]">
              {tText(lang, "تصحيح الانحراف", "Drift Guard")}
            </span>
            <span className="inline-flex items-center gap-0.5 text-[10px] text-[var(--ink-muted)]">
              <ChevronUp className="size-3" />
              {tText(lang, "مسار طويل", "Corridor")}
            </span>
          </button>
        </div>
      )}

      {/* Persistent Anchored Measurements List (Only shown when items exist) */}
      {!xrActive && persistentItems.length > 0 && (
        <div className="sm-card space-y-2 p-3.5">
          <div className="text-[11px] font-bold text-[var(--ink-secondary)]">
            {tText(lang, "القياسات المثبتة مكانياً (Spatial Anchors)", "Persistent Spatial Anchors")}
          </div>
          {persistentItems.map((it) => (
            <div
              key={it.id}
              className="flex items-center justify-between rounded-xl border border-[var(--border-main)] bg-[var(--bg-subtle)] px-3 py-2 text-xs"
            >
              <div>
                <span className="font-metric font-bold text-[var(--ink-primary)]">{it.label}</span>
                <span className="mx-2 font-metric font-bold text-[var(--accent-laser)]" dir="ltr">
                  {it.areaM2 != null ? `${it.areaM2.toFixed(2)} m²` : `${it.meters.toFixed(2)} m`}
                </span>
                <span className="text-[10px] text-[var(--ink-secondary)]">{it.surfaceLabel}</span>
              </div>
              <div className="flex items-center gap-1">
                <button
                  type="button"
                  onClick={() =>
                    setPersistentItems((p) => p.map((x) => (x.id === it.id ? { ...x, locked: !x.locked } : x)))
                  }
                  aria-label="Lock measurement"
                  className="rounded-lg p-1.5 text-[var(--ink-secondary)] hover:text-[var(--ink-primary)]"
                >
                  {it.locked ? <Lock className="size-3.5" /> : <Unlock className="size-3.5" />}
                </button>
                <button
                  type="button"
                  disabled={it.locked}
                  onClick={() => setPersistentItems((p) => p.filter((x) => x.id !== it.id))}
                  aria-label="Delete measurement"
                  className="rounded-lg p-1.5 text-[var(--ink-secondary)] hover:text-[var(--accent-crimson)] disabled:opacity-30"
                >
                  <Trash2 className="size-3.5" />
                </button>
              </div>
            </div>
          ))}
        </div>
      )}

      {/* ============================================================
          NATIVE ONE UI / APPLE MEASURE SLIDE-UP BOTTOM SHEET (<dialog>)
         ============================================================ */}
      <dialog
        ref={sheetDialogRef}
        className="sm-sheet"
        onClose={() => setActiveSheet(null)}
        {...({ closedby: "closerequest" } as Record<string, string>)}
      >
        {/* Drag Handle Pill + Header */}
        <div className="shrink-0 border-b border-[var(--border-main)] px-5 pb-3 pt-2.5">
          <div className="mx-auto mb-2.5 h-1 w-10 rounded-full bg-[var(--border-main)]" />
          <div className="flex items-center justify-between gap-2">
            <h3 className="text-sm font-bold text-[var(--ink-primary)]">
              {activeSheet === "vision" && tText(lang, "كشف الأجسام والحواف والزوايا (OpenCV 5.1)", "OpenCV Edge, Corner & Object Detection")}
              {activeSheet === "instruments" && tText(lang, "أجهزة المساحة الخارجية (RTK GNSS & BLE Laser)", "External Survey Instruments (RTK & Laser)")}
              {activeSheet === "drift" && tText(lang, "تصحيح انحراف المسافات الطويلة (Corridor Drift)", "Long-Distance Corridor Drift Correction")}
            </h3>
            <button
              type="button"
              onClick={closeSheet}
              aria-label="Close sheet"
              className="flex size-8 items-center justify-center rounded-full bg-[var(--bg-subtle)] text-[var(--ink-secondary)] hover:text-[var(--ink-primary)]"
            >
              <X className="size-4" />
            </button>
          </div>
        </div>

        {/* Scrollable Sheet Body */}
        <div className="flex-1 overflow-y-auto p-5">
          {/* SHEET 1: OPENCV OBJECT & EDGE SCANNER */}
          {activeSheet === "vision" && (
            <div className="space-y-4">
              <p className="text-xs leading-relaxed text-[var(--ink-secondary)]">
                {tText(
                  lang,
                  "التقط أو ارفع صورة حقيقية (طابوقة، صندوق، قالب رصيف، منهول) مع معامل المعايرة لحساب الطول والعرض والمحيط والمساحة التقديرية.",
                  "Upload or capture a real photo (brick, box, curbstone, manhole) with px/m calibration to compute edges, corners, and estimated dimensions."
                )}
              </p>

              <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-3">
                <label className="flex cursor-pointer items-center justify-center gap-2 rounded-xl border border-dashed border-[var(--border-main)] bg-[var(--bg-subtle)] px-3 py-2.5 text-xs font-semibold text-[var(--ink-primary)] hover:border-[var(--accent-laser)]">
                  <Upload className="size-4 text-[var(--accent-laser)]" />
                  <span>{tText(lang, "اختيار أو التقاط صورة", "Select / Capture Photo")}</span>
                  <input type="file" accept="image/*" capture="environment" onChange={handleFileUpload} className="hidden" />
                </label>
                <input
                  type="number"
                  step="10"
                  value={scalePpm}
                  onChange={(e) => setScalePpm(e.target.value)}
                  placeholder={tText(lang, "المقياس (بكسل/متر)", "Scale (px/m)")}
                  aria-label="Pixels per meter"
                  className="sm-input font-metric px-3 py-2 text-xs"
                />
                <input
                  type="number"
                  step="0.005"
                  value={assumedHeightM}
                  onChange={(e) => setAssumedHeightM(e.target.value)}
                  placeholder={tText(lang, "الارتفاع (م)", "Height (m)")}
                  aria-label="Assumed height"
                  className="sm-input font-metric px-3 py-2 text-xs"
                />
              </div>

              {photoDataUrl && (
                <div className="space-y-3">
                  <div className="relative overflow-hidden rounded-xl border border-[var(--border-main)] bg-black">
                    <img src={photoDataUrl} alt="Site analysis input" className="max-h-64 w-full object-contain" />
                    {visionResult && (
                      <svg viewBox="0 0 100 100" preserveAspectRatio="none" className="pointer-events-none absolute inset-0 size-full">
                        {visionResult.objects.map((obj) => (
                          <polygon
                            key={obj.id}
                            points={obj.oriented_bbox.map((p) => `${p.x_norm * 100},${p.y_norm * 100}`).join(" ")}
                            fill="rgba(217,45,32,0.16)"
                            stroke="#EF4444"
                            strokeWidth="0.7"
                          />
                        ))}
                        {visionResult.corners.slice(0, 24).map((c, idx) => (
                          <circle key={idx} cx={c.x_norm * 100} cy={c.y_norm * 100} r="0.9" fill="#38BDF8" />
                        ))}
                      </svg>
                    )}
                  </div>

                  <button
                    type="button"
                    disabled={visionLoading}
                    onClick={runOpenCvAnalysis}
                    className="flex h-10 w-full items-center justify-center gap-2 rounded-xl bg-[var(--accent-laser)] text-xs font-bold text-white transition hover:bg-[var(--accent-laser-hover)]"
                  >
                    <IconVisionObjects className="size-4" />
                    {visionLoading
                      ? tText(lang, "جاري تحليل الصورة بـ OpenCV...", "Running OpenCV Analysis...")
                      : tText(lang, "تحليل الحواف والزوايا والأجسام", "Analyze Edges, Corners & Objects")}
                  </button>
                </div>
              )}

              {visionError && (
                <div className="rounded-xl border border-[var(--accent-crimson)]/40 bg-[var(--accent-crimson-bg)] p-2.5 text-xs text-[var(--accent-crimson)]">
                  {visionError}
                </div>
              )}

              {visionResult && (
                <div className="space-y-2">
                  <div className="flex items-center justify-between text-[11px] text-[var(--ink-secondary)]">
                    <span>
                      {visionResult.engine} · {visionResult.corners_detected} {tText(lang, "زاوية", "corners")} ·{" "}
                      {visionResult.objects_detected} {tText(lang, "جسم", "objects")}
                    </span>
                    <span className="rounded-full bg-[var(--accent-amber-bg)] px-2 py-0.5 font-semibold text-[var(--accent-amber-fg)]">
                      ESTIMATED · {tText(lang, "مراجعة المهندس", "Review")}
                    </span>
                  </div>

                  {visionResult.objects.map((obj) => (
                    <div key={obj.id} className="rounded-xl border border-[var(--border-main)] bg-[var(--bg-subtle)] p-3 text-xs">
                      <div className="font-bold text-[var(--ink-primary)]">
                        {tText(lang, obj.label_ar, obj.label_en)} ({obj.vertices_count} {tText(lang, "رؤوس", "vertices")})
                      </div>
                      {obj.metric_estimate ? (
                        <div className="font-metric mt-1 flex flex-wrap gap-3 text-[11px] text-[var(--accent-laser-fg)]" dir="ltr">
                          <span>L: {obj.metric_estimate.length_m} m</span>
                          <span>W: {obj.metric_estimate.width_m} m</span>
                          <span>P: {obj.metric_estimate.perimeter_m} m</span>
                          <span>A: {obj.metric_estimate.surface_area_m2} m²</span>
                          {obj.metric_estimate.estimated_volume_m3 != null && <span>V: {obj.metric_estimate.estimated_volume_m3} m³</span>}
                        </div>
                      ) : (
                        <div className="font-metric mt-1 text-[11px] text-[var(--ink-secondary)]" dir="ltr">
                          {obj.length_px} px × {obj.width_px} px
                        </div>
                      )}
                    </div>
                  ))}
                </div>
              )}
            </div>
          )}

          {/* SHEET 2: EXTERNAL INSTRUMENTS (RTK GNSS + BLE LASER) */}
          {activeSheet === "instruments" && (
            <div className="space-y-4">
              {/* RTK GNSS NMEA-0183 */}
              <div className="space-y-2.5 rounded-2xl border border-[var(--border-main)] bg-[var(--bg-subtle)] p-3.5">
                <h4 className="text-xs font-bold text-[var(--ink-primary)]">
                  {tText(lang, "مستقبل المساحة الخارجي RTK GNSS (NMEA-0183)", "External RTK GNSS NMEA-0183 Verifier")}
                </h4>
                <input
                  value={nmeaInput}
                  onChange={(e) => setNmeaInput(e.target.value)}
                  className="sm-input font-metric w-full bg-[var(--bg-surface)] px-3 py-2 text-[11px]"
                  dir="ltr"
                />
                <button
                  type="button"
                  onClick={runNmeaVerify}
                  className="w-full rounded-xl bg-[var(--ink-primary)] px-4 py-2 text-xs font-bold text-[var(--bg-surface)]"
                >
                  {tText(lang, "فحص جملة $GNGGA والتحقق من RTK FIX", "Verify $GNGGA Checksum & RTK FIX")}
                </button>
                {nmeaOut?.gga && (
                  <div className="font-metric grid grid-cols-2 gap-2 rounded-xl border border-[var(--border-main)] bg-[var(--bg-surface)] p-2.5 text-[11px]" dir="ltr">
                    <div>Fix: <strong className="text-[var(--accent-emerald)]">{nmeaOut.gga.fix_quality}</strong></div>
                    <div>Sats: <strong>{nmeaOut.gga.satellites_used}</strong> · HDOP: {nmeaOut.gga.hdop}</div>
                    <div>Lat: {nmeaOut.gga.latitude}</div>
                    <div>Lon: {nmeaOut.gga.longitude}</div>
                  </div>
                )}
                {nmeaOut?.detail && (
                  <div className="flex items-center gap-1.5 text-xs text-[var(--accent-crimson)]">
                    <AlertTriangle className="size-3.5" />
                    {nmeaOut.detail}
                  </div>
                )}
              </div>

              {/* Bluetooth Laser Rangefinder */}
              <div className="space-y-2.5 rounded-2xl border border-[var(--border-main)] bg-[var(--bg-subtle)] p-3.5">
                <h4 className="text-xs font-bold text-[var(--ink-primary)]">
                  {tText(lang, "مقياس الليزر البلوتوث (Leica DISTO / Bosch GLM)", "Bluetooth Laser Horizontal Projection")}
                </h4>
                <div className="grid grid-cols-3 gap-2">
                  <input
                    type="number"
                    step="0.001"
                    value={laserSlope}
                    onChange={(e) => setLaserSlope(e.target.value)}
                    placeholder="Slope (m)"
                    className="sm-input font-metric bg-[var(--bg-surface)] px-3 py-2 text-xs"
                  />
                  <input
                    type="number"
                    step="0.1"
                    value={laserTilt}
                    onChange={(e) => setLaserTilt(e.target.value)}
                    placeholder="Tilt (deg)"
                    className="sm-input font-metric bg-[var(--bg-surface)] px-3 py-2 text-xs"
                  />
                  <button
                    type="button"
                    onClick={runLaserProject}
                    className="rounded-xl bg-[var(--accent-laser)] px-3 py-2 text-xs font-bold text-white"
                  >
                    {tText(lang, "إسقاط أفقي", "Project")}
                  </button>
                </div>
                {laserOut && !laserOut.detail && (
                  <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-[var(--border-main)] bg-[var(--bg-surface)] px-3 py-2 text-xs">
                    <span className="font-metric text-[var(--ink-primary)]" dir="ltr">
                      Horiz: <strong>{laserOut.horizontal_distance_m} m</strong> · ΔZ: {laserOut.vertical_delta_m} m
                    </span>
                    <button
                      type="button"
                      onClick={async () => {
                        await onSaveMeasuredStation(
                          suggestedStationM,
                          laserOut.horizontal_distance_m,
                          "BLUETOOTH_LASER",
                          `Laser (${laserOut.inclination_deg}° tilt)`
                        );
                        closeSheet();
                      }}
                      className="rounded-lg bg-[var(--accent-emerald)] px-3 py-1 text-[11px] font-bold text-white"
                    >
                      {tText(lang, "حفظ كمحطة", "Save Width")}
                    </button>
                  </div>
                )}
              </div>
            </div>
          )}

          {/* SHEET 3: LONG-DISTANCE CORRIDOR DRIFT CORRECTION */}
          {activeSheet === "drift" && (
            <div className="space-y-4">
              <p className="text-xs leading-relaxed text-[var(--ink-secondary)]">
                {tText(
                  lang,
                  "أدخل الطول المرجعي المقاس بالشريط الفولاذي أو RTK لتوزيع وتصحيح انحراف التتبع البصري (VIO) خطياً على محطات الرصيف.",
                  "Enter reference corridor length (steel tape or RTK) to proportionally adjust VIO chainage drift across all recorded stations."
                )}
              </p>
              <div className="flex gap-2">
                <input
                  type="number"
                  step="0.05"
                  value={driftRefLen}
                  onChange={(e) => setDriftRefLen(e.target.value)}
                  className="sm-input font-metric flex-1 px-3 py-2.5 text-xs"
                  placeholder="Reference Length (m)"
                />
                <button
                  type="button"
                  onClick={runDriftCorrection}
                  className="rounded-xl bg-[var(--accent-laser)] px-5 py-2.5 text-xs font-bold text-white"
                >
                  {tText(lang, "حساب التصحيح", "Compute")}
                </button>
              </div>
              {driftOut && !driftOut.detail && (
                <div className="space-y-3 rounded-2xl border border-[var(--border-main)] bg-[var(--bg-subtle)] p-3.5 text-xs">
                  <div className="font-metric text-[var(--ink-primary)]" dir="ltr">
                    Drift: <strong>{driftOut.drift_error_m} m</strong> ({driftOut.drift_pct}%) · Scale: {driftOut.scale_factor}
                  </div>
                  {onApplyCorrectedStations && (
                    <button
                      type="button"
                      onClick={async () => {
                        await onApplyCorrectedStations(driftOut.corrected_stations_m);
                        closeSheet();
                      }}
                      className="w-full rounded-xl bg-[var(--accent-emerald)] py-2.5 text-xs font-bold text-white"
                    >
                      {tText(lang, "تطبيق التصحيح على المحطات", "Apply Correction to Stations")}
                    </button>
                  )}
                </div>
              )}
            </div>
          )}
        </div>
      </dialog>
    </div>
  );
}
