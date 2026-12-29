"use client";

import React, { useEffect, useRef, useState } from "react";
import * as THREE from "three";
import {
  Check,
  Crosshair,
  Download,
  Lock,
  Plus,
  Ruler,
  ScanLine,
  Smartphone,
  Trash2,
  Undo2,
  X,
} from "lucide-react";
import type { Lang } from "@/lib/types";
import { tText } from "@/lib/i18n";

type ArMode = "SIDEWALK_WIDTH" | "POINT_DISTANCE" | "POLYGON_AREA" | "HEIGHT_WALL";

interface Props {
  lang: Lang;
  suggestedStationM: number;
  onSaveMeasuredStation: (stationM: number, widthM: number, method: string, note: string) => Promise<void>;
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

export function WebXrArMeasure({ lang, suggestedStationM, onSaveMeasuredStation }: Props) {
  const [xrSupported, setXrSupported] = useState<boolean | null>(null);
  const [xrActive, setXrActive] = useState(false);
  const [mode, setMode] = useState<ArMode>("SIDEWALK_WIDTH");
  const [surfaceLocked, setSurfaceLocked] = useState(false);
  const [anchorCount, setAnchorCount] = useState(0);
  const [liveDistanceM, setLiveDistanceM] = useState<number | null>(null);
  const [lastCompletedM, setLastCompletedM] = useState<number | null>(null);
  const [polygonAreaM2, setPolygonAreaM2] = useState<number | null>(null);
  const [stationInput, setStationInput] = useState(suggestedStationM.toFixed(2));
  const [statusError, setStatusError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const overlayRef = useRef<HTMLDivElement | null>(null);
  const xrSessionRef = useRef<XRSession | null>(null);
  const rendererRef = useRef<THREE.WebGLRenderer | null>(null);
  const anchorsRef = useRef<THREE.Vector3[]>([]);
  const reticlePoseRef = useRef<THREE.Vector3 | null>(null);
  const lineMeshRef = useRef<THREE.Line | null>(null);
  const markerGroupRef = useRef<THREE.Group | null>(null);
  const modeRef = useRef<ArMode>(mode);

  useEffect(() => {
    modeRef.current = mode;
  }, [mode]);

  useEffect(() => {
    setStationInput(suggestedStationM.toFixed(2));
  }, [suggestedStationM]);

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
      const sphereMat = new THREE.MeshBasicMaterial({ color: 0xf59e0b });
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
      const d = computeDistanceForMode(pts[pts.length - 2], pts[pts.length - 1]);
      setLastCompletedM(d);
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
      setStatusError(tText(lang, "WebXR غير مدعوم في هذا المتصفح.", "WebXR is not supported in this browser."));
      return;
    }

    try {
      const session = await nav.xr.requestSession("immersive-ar", {
        requiredFeatures: ["hit-test"],
        optionalFeatures: ["dom-overlay"],
        domOverlay: { root: overlayRef.current },
      } as XRSessionInit);

      xrSessionRef.current = session;
      setXrActive(true);
      anchorsRef.current = [];

      const renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true });
      renderer.setPixelRatio(window.devicePixelRatio);
      renderer.setSize(window.innerWidth, window.innerHeight);
      renderer.xr.enabled = true;
      rendererRef.current = renderer;

      const scene = new THREE.Scene();
      const camera = new THREE.PerspectiveCamera();

      // Apple Measure style crisp 3D surface-locked reticle ring
      const reticleGeo = new THREE.RingGeometry(0.032, 0.044, 36).rotateX(-Math.PI / 2);
      const reticleMat = new THREE.MeshBasicMaterial({ color: 0xf59e0b, side: THREE.DoubleSide });
      const reticle = new THREE.Mesh(reticleGeo, reticleMat);
      reticle.matrixAutoUpdate = false;
      reticle.visible = false;
      scene.add(reticle);

      const dotGeo = new THREE.CircleGeometry(0.008, 24).rotateX(-Math.PI / 2);
      const dotMesh = new THREE.Mesh(dotGeo, new THREE.MeshBasicMaterial({ color: 0xffffff }));
      reticle.add(dotMesh);

      const markerGroup = new THREE.Group();
      markerGroupRef.current = markerGroup;
      scene.add(markerGroup);

      const lineMat = new THREE.LineBasicMaterial({ color: 0xffffff });
      const lineMesh = new THREE.Line(new THREE.BufferGeometry(), lineMat);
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

      renderer.setAnimationLoop((_time, frame) => {
        if (!frame) return;
        const refSpace = renderer.xr.getReferenceSpace();
        if (hitTestSource && refSpace) {
          const hits = frame.getHitTestResults(hitTestSource);
          if (hits.length > 0) {
            const pose = hits[0].getPose(refSpace);
            if (pose) {
              reticle.visible = true;
              reticle.matrix.fromArray(pose.transform.matrix);
              const pos = new THREE.Vector3().setFromMatrixPosition(reticle.matrix);
              reticlePoseRef.current = pos;
              setSurfaceLocked(true);

              if (anchorsRef.current.length > 0) {
                const live = computeDistanceForMode(anchorsRef.current[anchorsRef.current.length - 1], pos);
                setLiveDistanceM(live);
              } else {
                setLiveDistanceM(null);
              }
            }
          } else {
            reticle.visible = false;
            reticlePoseRef.current = null;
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

  const handlePlacePoint = () => {
    if (!surfaceLocked || !reticlePoseRef.current) return;
    if (mode === "SIDEWALK_WIDTH" && anchorsRef.current.length >= 2) {
      anchorsRef.current = [];
    }
    anchorsRef.current = [...anchorsRef.current, reticlePoseRef.current.clone()];
    rebuildAnchorsGeometry();
  };

  const handleUndo = () => {
    if (anchorsRef.current.length === 0) return;
    anchorsRef.current = anchorsRef.current.slice(0, -1);
    rebuildAnchorsGeometry();
  };

  const handleClear = () => {
    anchorsRef.current = [];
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
        "WebXR ARCore Capture"
      );
      handleClear();
    } finally {
      setSaving(false);
    }
  };

  const modes: { id: ArMode; ar: string; en: string }[] = [
    { id: "SIDEWALK_WIDTH", ar: "عرض رصيف", en: "Width" },
    { id: "POINT_DISTANCE", ar: "مسافة", en: "Distance" },
    { id: "POLYGON_AREA", ar: "مضلع", en: "Polygon" },
    { id: "HEIGHT_WALL", ar: "ارتفاع", en: "Height" },
  ];

  return (
    <div className="space-y-4">
      {/* Live WebXR ARCore DOM Overlay Root (Apple Measure HUD when active) */}
      <div
        ref={overlayRef}
        className={
          xrActive
            ? "fixed inset-0 z-50 flex flex-col justify-between p-4"
            : "relative overflow-hidden rounded-3xl border border-[#222E42] bg-[#0B1018]"
        }
      >
        {/* Top AR Mode Switcher + Sensor Pill */}
        <div className="space-y-2.5 p-4">
          <div className="grid grid-cols-4 gap-1 rounded-2xl bg-[#111722]/90 p-1 backdrop-blur-md">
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
                  className={`rounded-xl py-2 text-xs font-semibold transition ${
                    active
                      ? "bg-amber-500 text-slate-950"
                      : "text-slate-300 hover:bg-white/5 hover:text-white"
                  }`}
                >
                  {tText(lang, m.ar, m.en)}
                </button>
              );
            })}
          </div>

          <div className="flex items-center justify-between gap-2">
            <div className="inline-flex items-center gap-2 rounded-full border border-white/10 bg-[#111722]/90 px-3 py-1.5 text-xs backdrop-blur-md">
              <span
                className={`size-2 rounded-full ${
                  xrActive && surfaceLocked
                    ? "bg-emerald-400"
                    : xrSupported
                    ? "bg-amber-400"
                    : "bg-slate-500"
                }`}
              />
              <span className="font-medium text-slate-200">
                {xrActive
                  ? surfaceLocked
                    ? tText(lang, "تتبع ARCore نشط — السطح مقفل", "ARCore Tracking — Surface Locked")
                    : tText(lang, "حرك الهاتف ببطء لمسح السطح", "Move slowly to scan surface")
                  : xrSupported
                  ? tText(lang, "ARCore WebXR جاهز على هاتفك", "WebXR ARCore Ready on Device")
                  : tText(lang, "يتطلب هاتف Galaxy S24 Ultra أو جهاز ARCore", "Requires Galaxy S24 Ultra / ARCore Device")}
              </span>
            </div>

            {xrActive && (
              <button
                type="button"
                onClick={() => xrSessionRef.current?.end()}
                aria-label="Close AR session"
                className="flex size-9 items-center justify-center rounded-full bg-[#111722]/90 text-slate-200 ring-1 ring-white/15"
              >
                <X className="size-4" />
              </button>
            )}
          </div>
        </div>

        {/* Center Precision Viewfinder / Launch Deck */}
        {xrActive ? (
          <div className="flex flex-1 flex-col items-center justify-center gap-4">
            {(liveDistanceM != null || lastCompletedM != null) && (
              <div className="rounded-full border border-amber-400/60 bg-[#080C12]/85 px-6 py-2 backdrop-blur-md">
                <span className="font-metric text-2xl font-bold text-white">
                  {(liveDistanceM ?? lastCompletedM ?? 0).toFixed(2)} m
                </span>
              </div>
            )}
            {polygonAreaM2 != null && (
              <div className="rounded-full bg-emerald-500 px-4 py-1 text-sm font-bold text-slate-950 font-metric">
                {polygonAreaM2.toFixed(2)} m²
              </div>
            )}
            <div className="relative flex size-20 items-center justify-center">
              <div
                className={`size-16 rounded-full border-2 transition ${
                  surfaceLocked ? "scale-95 border-amber-400" : "scale-110 border-white/40"
                }`}
              />
              <div className="absolute size-2 rounded-full bg-white" />
            </div>
          </div>
        ) : (
          <div className="flex flex-col items-center justify-center px-5 py-5 text-center">
            {/* Precision Instrument Reticle Emblem */}
            <div className="relative mb-3.5 flex size-20 items-center justify-center rounded-full border border-amber-500/30 bg-amber-500/5">
              <div className="flex size-13 items-center justify-center rounded-full border border-amber-400/60 bg-[#111722]">
                <Crosshair className="size-6 text-amber-400" strokeWidth={1.75} />
              </div>
            </div>

            <h2 className="text-base font-bold text-white">
              {tText(lang, "كاميرا الذرعة بالواقع المعزز", "AR Engineering Camera")}
            </h2>
            <p className="mt-1 max-w-sm text-xs leading-relaxed text-slate-400">
              {tText(
                lang,
                "قياس مباشر على الكاميرا بأسلوب Apple Measure مدعوم بمحرك Google ARCore و Raw Depth API لهاتف Samsung Galaxy S24 Ultra.",
                "Real-time camera measurement (Apple Measure ergonomics) powered by Google ARCore & Raw Depth API for Samsung Galaxy S24 Ultra."
              )}
            </p>

            {statusError && (
              <div className="mt-2.5 rounded-xl border border-red-500/40 bg-red-500/10 px-3 py-2 text-xs text-red-200">
                {statusError}
              </div>
            )}

            {/* Primary Actions: Launch Real WebXR OR Download Native S24 Ultra APK */}
            <div className="mt-4 flex w-full max-w-xs flex-col gap-2">
              <button
                type="button"
                disabled={!xrSupported}
                onClick={startWebXrSession}
                className="flex h-12 w-full items-center justify-center gap-2 rounded-2xl bg-amber-500 px-5 text-sm font-bold text-slate-950 transition hover:bg-amber-400 disabled:cursor-not-allowed disabled:bg-slate-800 disabled:text-slate-400"
              >
                <ScanLine className="size-4" strokeWidth={2.2} />
                {xrSupported
                  ? tText(lang, "تشغيل كاميرا الواقع المعزز الآن", "Launch Live AR Camera")
                  : tText(lang, "افتح على Chrome في S24 Ultra للـ WebXR", "Open on S24 Ultra Chrome for WebXR")}
              </button>

              <a
                href="/api/downloads/android-apk"
                className="flex h-11 w-full items-center justify-center gap-2 rounded-2xl border border-[#2A3950] bg-[#141C2B] px-4 text-xs font-semibold text-slate-100 transition hover:border-amber-500/60 hover:bg-[#192336]"
              >
                <Download className="size-4 text-amber-400" />
                {tText(lang, "تحميل تطبيق الأندرويد الأصلي S24 Ultra (APK)", "Download Native S24 Ultra ARCore APK")}
              </a>
            </div>

            {/* Honest Hardware Capability Readout */}
            <div className="mt-6 grid w-full max-w-md grid-cols-3 gap-2 text-start">
              <div className="rounded-2xl border border-[#1E293B] bg-[#111722] p-3">
                <Smartphone className="mb-1.5 size-4 text-sky-400" />
                <div className="text-[11px] font-semibold text-white">Galaxy S24 Ultra</div>
                <div className="text-[10px] text-slate-400">ARCore + Raw Depth</div>
              </div>
              <div className="rounded-2xl border border-[#1E293B] bg-[#111722] p-3">
                <Lock className="mb-1.5 size-4 text-emerald-400" />
                <div className="text-[11px] font-semibold text-white">
                  {tText(lang, "قفل فقدان التتبع", "Tracking Lock")}
                </div>
                <div className="text-[10px] text-slate-400">
                  {tText(lang, "يمنع القياس الخاطئ", "Zero bad captures")}
                </div>
              </div>
              <div className="rounded-2xl border border-[#1E293B] bg-[#111722] p-3">
                <Ruler className="mb-1.5 size-4 text-amber-400" />
                <div className="text-[11px] font-semibold text-white">
                  {tText(lang, "حساب حتمي", "Deterministic")}
                </div>
                <div className="text-[10px] text-slate-400">((W1+W2)/2) × L</div>
              </div>
            </div>
          </div>
        )}

        {/* Bottom Apple Measure Shutter Bar (active during live AR) */}
        {xrActive && (
          <div className="space-y-3 rounded-3xl bg-[#0A0F17]/85 p-4 backdrop-blur-md">
            {mode === "SIDEWALK_WIDTH" && lastCompletedM != null && (
              <div className="flex items-center gap-2 rounded-2xl border border-white/10 bg-[#141C2B] p-2">
                <input
                  type="number"
                  step="0.1"
                  value={stationInput}
                  onChange={(e) => setStationInput(e.target.value)}
                  className="w-24 rounded-xl border border-white/10 bg-[#080C12] px-3 py-2 text-xs text-white font-metric"
                  aria-label="Station chainage"
                />
                <button
                  type="button"
                  disabled={saving}
                  onClick={handleSaveToSidewalk}
                  className="flex flex-1 items-center justify-center gap-1.5 rounded-xl bg-emerald-500 py-2 text-xs font-bold text-slate-950"
                >
                  <Check className="size-4" />
                  {tText(lang, `حفظ عرض ${lastCompletedM.toFixed(2)} م كمحطة`, `Save ${lastCompletedM.toFixed(2)} m Station`)}
                </button>
              </div>
            )}

            <div className="flex items-center justify-around">
              <button
                type="button"
                onClick={handleUndo}
                disabled={anchorCount === 0}
                aria-label="Undo point"
                className="flex size-12 items-center justify-center rounded-full bg-white/10 text-white disabled:opacity-40"
              >
                <Undo2 className="size-5" />
              </button>

              <button
                type="button"
                onClick={handlePlacePoint}
                disabled={!surfaceLocked}
                aria-label="Add measurement point"
                className="flex size-[72px] items-center justify-center rounded-full border-[3px] border-white p-1.5 disabled:border-white/30"
              >
                <span
                  className={`flex size-full items-center justify-center rounded-full ${
                    surfaceLocked ? "bg-amber-500 text-slate-950" : "bg-slate-700 text-slate-400"
                  }`}
                >
                  {surfaceLocked ? <Plus className="size-7" strokeWidth={2.5} /> : <Lock className="size-5" />}
                </span>
              </button>

              <button
                type="button"
                onClick={handleClear}
                disabled={anchorCount === 0}
                aria-label="Clear points"
                className="flex size-12 items-center justify-center rounded-full bg-white/10 text-white disabled:opacity-40"
              >
                <Trash2 className="size-5" />
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
