"use client";

import React, { useRef, useState } from "react";
import type { ExclusionRow, Lang, SidewalkInterval, StationRow } from "@/lib/types";
import { DICT, formatStationLabel } from "@/lib/i18n";

interface Props {
  lang: Lang;
  stations: StationRow[];
  intervals: SidewalkInterval[];
  exclusions: ExclusionRow[];
  readOnly: boolean;
  onWidthChange: (index: number, newWidthM: number) => void;
}

export function InteractivePlanCanvas({
  lang,
  stations,
  intervals,
  exclusions,
  readOnly,
  onWidthChange,
}: Props) {
  const svgRef = useRef<SVGSVGElement | null>(null);
  const [dragIdx, setDragIdx] = useState<number | null>(null);
  const t = DICT[lang];

  const svgW = 1040;
  const svgH = 340;
  const padX = 56;
  const baselineY = 264;
  const planW = svgW - padX * 2;

  const minSta = stations.length ? Math.min(...stations.map((s) => s.station_m)) : 0;
  const maxSta = stations.length ? Math.max(...stations.map((s) => s.station_m)) : 90;
  const spanX = Math.max(1, maxSta - minSta);
  const maxW = Math.max(2.5, ...stations.map((s) => s.width_m)) + 0.6;
  const scaleY = 185 / maxW;

  const sx = (sta: number) => padX + ((sta - minSta) / spanX) * planW;
  const sy = (w: number) => baselineY - w * scaleY;

  const handlePointerMove = (e: React.PointerEvent<SVGSVGElement>) => {
    if (dragIdx === null || readOnly || !svgRef.current) return;
    const rect = svgRef.current.getBoundingClientRect();
    const relY = ((e.clientY - rect.top) / rect.height) * svgH;
    const newWidth = Math.max(0.2, Math.min(12.0, (baselineY - relY) / scaleY));
    onWidthChange(dragIdx, Math.round(newWidth * 20) / 20); // snap to 5cm increments while dragging
  };

  const bottomPts = stations.map((s) => `${sx(s.station_m).toFixed(1)},${baselineY}`);
  const topPts = [...stations]
    .reverse()
    .map((s) => `${sx(s.station_m).toFixed(1)},${sy(s.width_m).toFixed(1)}`);
  const polygonPoints = [...bottomPts, ...topPts].join(" ");

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-600">
        <span>{t.planEditHint}</span>
        <div className="flex items-center gap-4">
          <span className="inline-flex items-center gap-1.5">
            <span className="inline-block size-3 rounded-xs border border-red-600 bg-red-200" />
            {t.approvedBadge}
          </span>
          <span className="inline-flex items-center gap-1.5">
            <span className="inline-block size-3 rounded-xs border border-dashed border-amber-600 bg-amber-100" />
            {t.pendingAiBadge}
          </span>
        </div>
      </div>

      <div className="overflow-x-auto rounded-lg border border-slate-300 bg-white shadow-xs">
        <svg
          ref={svgRef}
          viewBox={`0 0 ${svgW} ${svgH}`}
          className="h-auto w-full min-w-[760px] select-none"
          role="img"
          aria-label="Interactive 2D Sidewalk Engineering Plan"
          onPointerMove={handlePointerMove}
          onPointerUp={() => setDragIdx(null)}
          onPointerLeave={() => setDragIdx(null)}
        >
          <defs>
            <pattern id="cadGrid" width="24" height="24" patternUnits="userSpaceOnUse">
              <path d="M 24 0 L 0 0 0 24" fill="none" stroke="#e2e8f0" strokeWidth="0.8" />
            </pattern>
            <pattern id="exclRed" width="8" height="8" patternUnits="userSpaceOnUse" patternTransform="rotate(45)">
              <line x1="0" y1="0" x2="0" y2="8" stroke="#dc2626" strokeWidth="1.6" />
            </pattern>
            <pattern id="exclAmber" width="8" height="8" patternUnits="userSpaceOnUse" patternTransform="rotate(-45)">
              <line x1="0" y1="0" x2="0" y2="8" stroke="#d97706" strokeWidth="1.6" />
            </pattern>
          </defs>

          <rect width={svgW} height={svgH} fill="url(#cadGrid)" />

          {/* Scale Y guide lines */}
          {[1, 2, 3].map((w) => {
            const y = sy(w);
            if (y < 24) return null;
            return (
              <g key={w}>
                <line x1={padX} y1={y} x2={svgW - padX} y2={y} stroke="#cbd5e1" strokeDasharray="3,4" strokeWidth="1" />
                <text x={padX - 8} y={y + 4} textAnchor="end" fontSize="10" fill="#64748b">
                  {w.toFixed(1)}m
                </text>
              </g>
            );
          })}

          {stations.length >= 2 && (
            <>
              <polygon points={polygonPoints} fill="#0284c7" fillOpacity="0.16" stroke="#0369a1" strokeWidth="2.5" />
              <line x1={sx(minSta)} y1={baselineY} x2={sx(maxSta)} y2={baselineY} stroke="#0f172a" strokeWidth="3.5" />
            </>
          )}

          {/* Partial Area Callouts */}
          {intervals.map((iv, idx) => {
            if (iv.length_m <= 0) return null;
            const x1 = sx(iv.start_station_m);
            const x2 = sx(iv.end_station_m);
            if (x2 - x1 < 44) return null;
            const mx = (x1 + x2) / 2;
            const my = sy(iv.average_width_m * 0.48);
            return (
              <text
                key={`${iv.start_station_m}-${idx}`}
                x={mx}
                y={my}
                textAnchor="middle"
                fontSize="11"
                fontWeight="700"
                fill="#0369a1"
              >
                {iv.horizontal_area_m2.toFixed(2)} m²
              </text>
            );
          })}

          {/* Exclusions Overlay */}
          {exclusions.map((ex) => {
            const cx = sx(ex.station_from_m ?? minSta + spanX * 0.15);
            const approved = Boolean(ex.engineer_approved);
            const stroke = approved ? "#dc2626" : "#d97706";
            const fill = approved ? "url(#exclRed)" : "url(#exclAmber)";
            const dash = approved ? undefined : "4,2";
            if (ex.shape_type === "CIRCLE" && ex.radius_m) {
              const rPx = Math.max(9, Math.min(20, ex.radius_m * 24));
              return (
                <g key={ex.id}>
                  <circle cx={cx} cy={baselineY - rPx - 8} r={rPx} fill={fill} stroke={stroke} strokeWidth="1.8" strokeDasharray={dash} />
                </g>
              );
            }
            const rw = Math.max(18, Math.min(44, (ex.length_m ?? 1.5) * 14));
            const rh = Math.max(14, Math.min(34, (ex.width_m ?? 1.0) * 18));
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

          {/* Station Dimension Lines & Draggable Handles */}
          {stations.map((st, idx) => {
            const x = sx(st.station_m);
            const y = sy(st.width_m);
            const active = dragIdx === idx;
            return (
              <g key={`${st.station_m}-${idx}`}>
                <line x1={x} y1={baselineY} x2={x} y2={y} stroke="#0284c7" strokeWidth="1.5" strokeDasharray="4,3" />
                <circle cx={x} cy={baselineY} r="3.5" fill="#0f172a" />
                <circle
                  cx={x}
                  cy={y}
                  r={active ? 8 : 6}
                  fill={active ? "#0284c7" : "#0f2b46"}
                  stroke="#ffffff"
                  strokeWidth="2"
                  className={readOnly ? "cursor-default" : "cursor-ns-resize"}
                  onPointerDown={(e) => {
                    if (readOnly) return;
                    e.currentTarget.setPointerCapture(e.pointerId);
                    setDragIdx(idx);
                  }}
                />
                <text x={x} y={y - 12} textAnchor="middle" fontSize="11.5" fontWeight="700" fill="#0f2b46">
                  {st.width_m.toFixed(2)}m
                </text>
                <text x={x} y={baselineY + 20} textAnchor="middle" fontSize="10.5" fill="#334155">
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
