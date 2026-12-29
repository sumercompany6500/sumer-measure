"use client";

import React, { useRef, useState } from "react";
import type { ExclusionRow, Lang, SidewalkInterval, StationRow } from "@/lib/types";
import { formatStationLabel, tText } from "@/lib/i18n";

interface Props {
  lang: Lang;
  stations: StationRow[];
  intervals: SidewalkInterval[];
  exclusions: ExclusionRow[];
  readOnly: boolean;
  onWidthChange: (index: number, newWidthM: number) => void;
}

export function SmartBlueprintCanvas({
  lang,
  stations,
  intervals,
  exclusions,
  readOnly,
  onWidthChange,
}: Props) {
  const svgRef = useRef<SVGSVGElement | null>(null);
  const [dragIdx, setDragIdx] = useState<number | null>(null);

  const svgW = 920;
  const svgH = 340;
  const padX = 52;
  const baselineY = 266;
  const planW = svgW - padX * 2;

  const minSta = stations.length ? Math.min(...stations.map((s) => s.station_m)) : 0;
  const maxSta = stations.length ? Math.max(...stations.map((s) => s.station_m)) : 90;
  const spanX = Math.max(1, maxSta - minSta);
  const maxW = Math.max(2.5, ...stations.map((s) => s.width_m)) + 0.65;
  const scaleY = 188 / maxW;

  const sx = (sta: number) => padX + ((sta - minSta) / spanX) * planW;
  const sy = (w: number) => baselineY - w * scaleY;

  const handlePointerMove = (e: React.PointerEvent<SVGSVGElement>) => {
    if (dragIdx === null || readOnly || !svgRef.current) return;
    const rect = svgRef.current.getBoundingClientRect();
    const relY = ((e.clientY - rect.top) / rect.height) * svgH;
    const newWidth = Math.max(0.2, Math.min(12.0, (baselineY - relY) / scaleY));
    onWidthChange(dragIdx, Math.round(newWidth * 20) / 20);
  };

  const bottomPts = stations.map((s) => `${sx(s.station_m).toFixed(1)},${baselineY}`);
  const topPts = [...stations]
    .reverse()
    .map((s) => `${sx(s.station_m).toFixed(1)},${sy(s.width_m).toFixed(1)}`);
  const polygonPoints = [...bottomPts, ...topPts].join(" ");

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-400">
        <span>
          {tText(
            lang,
            "اسحب نقاط العرض الذهبية للأعلى أو الأسفل لتعديل المخطط مباشرة قبل الحفظ والتصدير.",
            "Drag amber width handles vertically to refine geometry before saving or exporting."
          )}
        </span>
        <div className="flex items-center gap-4 text-[11px]">
          <span className="inline-flex items-center gap-1.5">
            <span className="inline-block size-2.5 rounded-xs border border-red-400 bg-red-500/30" />
            {tText(lang, "استقطاع معتمد", "Approved Exclusion")}
          </span>
          <span className="inline-flex items-center gap-1.5">
            <span className="inline-block size-2.5 rounded-xs border border-dashed border-amber-400 bg-amber-500/20" />
            {tText(lang, "مقترح AI معلق", "Pending AI Draft")}
          </span>
        </div>
      </div>

      <div className="overflow-x-auto rounded-2xl border border-[#222E42] bg-[#0B1018]">
        <svg
          ref={svgRef}
          viewBox={`0 0 ${svgW} ${svgH}`}
          className="h-auto w-full min-w-[680px] select-none"
          role="img"
          aria-label="Sumer Measure Smart 2D Engineering Plan"
          onPointerMove={handlePointerMove}
          onPointerUp={() => setDragIdx(null)}
          onPointerLeave={() => setDragIdx(null)}
        >
          <defs>
            <linearGradient id="sidewalkFill" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stopColor="#38BDF8" stopOpacity="0.28" />
              <stop offset="100%" stopColor="#38BDF8" stopOpacity="0.06" />
            </linearGradient>
            <pattern id="exclDarkRed" width="8" height="8" patternUnits="userSpaceOnUse" patternTransform="rotate(45)">
              <line x1="0" y1="0" x2="0" y2="8" stroke="#F87171" strokeWidth="1.5" />
            </pattern>
            <pattern id="exclDarkAmber" width="8" height="8" patternUnits="userSpaceOnUse" patternTransform="rotate(-45)">
              <line x1="0" y1="0" x2="0" y2="8" stroke="#FBBF24" strokeWidth="1.5" />
            </pattern>
          </defs>

          <rect width={svgW} height={svgH} fill="#0B1018" />

          {/* Clean subtle elevation ruler guides (no noisy grid) */}
          {[1, 2, 3].map((w) => {
            const y = sy(w);
            if (y < 24) return null;
            return (
              <g key={w}>
                <line x1={padX} y1={y} x2={svgW - padX} y2={y} stroke="#1B2536" strokeDasharray="3,5" strokeWidth="1" />
                <text x={padX - 10} y={y + 4} textAnchor="end" fontSize="10" fill="#64748B" fontFamily="monospace">
                  {w.toFixed(1)}m
                </text>
              </g>
            );
          })}

          {stations.length >= 2 && (
            <>
              <polygon points={polygonPoints} fill="url(#sidewalkFill)" stroke="#38BDF8" strokeWidth="2.2" />
              <line x1={sx(minSta)} y1={baselineY} x2={sx(maxSta)} y2={baselineY} stroke="#E2E8F0" strokeWidth="3" />
            </>
          )}

          {/* Interval partial area labels */}
          {intervals.map((iv, idx) => {
            if (iv.length_m <= 0) return null;
            const x1 = sx(iv.start_station_m);
            const x2 = sx(iv.end_station_m);
            if (x2 - x1 < 44) return null;
            return (
              <text
                key={`${iv.start_station_m}-${idx}`}
                x={(x1 + x2) / 2}
                y={sy(iv.average_width_m * 0.45)}
                textAnchor="middle"
                fontSize="11"
                fontWeight="600"
                fill="#7DD3FC"
                fontFamily="monospace"
              >
                {iv.horizontal_area_m2.toFixed(1)} m²
              </text>
            );
          })}

          {/* Exclusions */}
          {exclusions.map((ex) => {
            const cx = sx(ex.station_from_m ?? minSta + spanX * 0.15);
            const approved = Boolean(ex.engineer_approved);
            const stroke = approved ? "#F87171" : "#FBBF24";
            const fill = approved ? "url(#exclDarkRed)" : "url(#exclDarkAmber)";
            const dash = approved ? undefined : "4,2";
            if (ex.shape_type === "CIRCLE" && ex.radius_m) {
              const rPx = Math.max(9, Math.min(18, ex.radius_m * 22));
              return (
                <circle
                  key={ex.id}
                  cx={cx}
                  cy={baselineY - rPx - 8}
                  r={rPx}
                  fill={fill}
                  stroke={stroke}
                  strokeWidth="1.8"
                  strokeDasharray={dash}
                />
              );
            }
            const rw = Math.max(18, Math.min(42, (ex.length_m ?? 1.5) * 13));
            const rh = Math.max(14, Math.min(32, (ex.width_m ?? 1.0) * 18));
            return (
              <rect
                key={ex.id}
                x={cx}
                y={baselineY - rh - 8}
                width={rw}
                height={rh}
                fill={fill}
                stroke={stroke}
                strokeWidth="1.8"
                strokeDasharray={dash}
              />
            );
          })}

          {/* Station dimension lines & interactive amber handles */}
          {stations.map((st, idx) => {
            const x = sx(st.station_m);
            const y = sy(st.width_m);
            const active = dragIdx === idx;
            return (
              <g key={`${st.station_m}-${idx}`}>
                <line x1={x} y1={baselineY} x2={x} y2={y} stroke="#F59E0B" strokeOpacity="0.45" strokeWidth="1.4" strokeDasharray="4,3" />
                <circle cx={x} cy={baselineY} r="3.5" fill="#E2E8F0" />
                <circle
                  cx={x}
                  cy={y}
                  r={active ? 8.5 : 6.2}
                  fill="#F59E0B"
                  stroke="#080C12"
                  strokeWidth="2.2"
                  className={readOnly ? "cursor-default" : "cursor-ns-resize"}
                  onPointerDown={(e) => {
                    if (readOnly) return;
                    e.currentTarget.setPointerCapture(e.pointerId);
                    setDragIdx(idx);
                  }}
                />
                <text x={x} y={y - 13} textAnchor="middle" fontSize="11" fontWeight="700" fill="#F8FAFC" fontFamily="monospace">
                  {st.width_m.toFixed(2)}m
                </text>
                <text x={x} y={baselineY + 22} textAnchor="middle" fontSize="10" fill="#94A3B8" fontFamily="monospace">
                  {formatStationLabel(st.station_m)}
                </text>
              </g>
            );
          })}
        </svg>
      </div>
    </div>
  );
}
