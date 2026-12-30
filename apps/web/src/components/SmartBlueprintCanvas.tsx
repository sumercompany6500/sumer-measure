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

  const svgW = 940;
  const svgH = 386;
  const padX = 58;
  const baselineY = 278;
  const planW = svgW - padX * 2;

  const minSta = stations.length ? Math.min(...stations.map((s) => s.station_m)) : 0;
  const maxSta = stations.length ? Math.max(...stations.map((s) => s.station_m)) : 90;
  const spanX = Math.max(1, maxSta - minSta);
  const maxW = Math.max(2.5, ...stations.map((s) => s.width_m)) + 0.75;
  const scaleY = 186 / maxW;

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

  const totalLenM = maxSta - minSta;

  return (
    <div className="space-y-2.5">
      {/* Compact Drafting Legend */}
      <div className="flex flex-wrap items-center justify-between gap-2 text-[11px] text-[var(--ink-secondary)]">
        <span>
          {tText(
            lang,
            "اسحب نقاط التحكم الحمراء عمودياً لضبط عرض أي محطة قبل الحفظ أو تصدير DXF.",
            "Drag red target handles vertically to refine station width prior to saving or DXF export."
          )}
        </span>
        <div className="flex items-center gap-3.5 font-medium">
          <span className="inline-flex items-center gap-1.5">
            <span className="inline-block size-2 rounded-full bg-[var(--cad-dim)]" />
            {tText(lang, "أبعاد العرض", "Width Dim")}
          </span>
          <span className="inline-flex items-center gap-1.5">
            <span className="inline-block size-2.5 rounded-xs border border-[var(--accent-crimson)] bg-[var(--accent-crimson)]/20" />
            {tText(lang, "استقطاع معتمد", "Approved Excl.")}
          </span>
          <span className="inline-flex items-center gap-1.5">
            <span className="inline-block size-2.5 rounded-xs border border-dashed border-[var(--accent-amber)] bg-[var(--accent-amber)]/20" />
            {tText(lang, "مقترح AI", "Pending AI")}
          </span>
        </div>
      </div>

      {/* Swiss Precision CAD Viewport (always LTR for canonical left-to-right 0+000 -> 0+090 stationing) */}
      <div dir="ltr" className="overflow-x-auto rounded-2xl border border-[var(--border-main)] bg-[var(--cad-bg)] shadow-2xs">
        <svg
          ref={svgRef}
          direction="ltr"
          viewBox={`0 0 ${svgW} ${svgH}`}
          style={{ direction: "ltr" }}
          className="h-auto w-full min-w-[700px] select-none"
          role="img"
          aria-label="Sumer Measure Architectural 2D CAD Plan"
          onPointerMove={handlePointerMove}
          onPointerUp={() => setDragIdx(null)}
          onPointerLeave={() => setDragIdx(null)}
        >
          <defs>
            {/* Fine Architectural Drafting Grid */}
            <pattern id="cadMinorGrid" width="16" height="16" patternUnits="userSpaceOnUse">
              <path d="M 16 0 L 0 0 0 16" fill="none" stroke="var(--cad-grid)" strokeWidth="0.6" />
            </pattern>
            <pattern id="cadMajorGrid" width="80" height="80" patternUnits="userSpaceOnUse">
              <rect width="80" height="80" fill="url(#cadMinorGrid)" />
              <path d="M 80 0 L 0 0 0 80" fill="none" stroke="var(--cad-grid-major)" strokeWidth="0.85" />
            </pattern>

            {/* Concrete / Interlock Subtle Architectural Hatch */}
            <pattern id="sidewalkArchFill" width="10" height="10" patternUnits="userSpaceOnUse" patternTransform="rotate(45)">
              <rect width="10" height="10" fill="var(--cad-area-fill)" fillOpacity="0.045" />
              <line x1="0" y1="0" x2="0" y2="10" stroke="var(--cad-stroke)" strokeOpacity="0.08" strokeWidth="1" />
            </pattern>

            {/* Exclusions Cross-Hatch */}
            <pattern id="exclCadRed" width="7" height="7" patternUnits="userSpaceOnUse" patternTransform="rotate(45)">
              <line x1="0" y1="0" x2="0" y2="7" stroke="#D92D20" strokeWidth="1.5" />
            </pattern>
            <pattern id="exclCadAmber" width="7" height="7" patternUnits="userSpaceOnUse" patternTransform="rotate(-45)">
              <line x1="0" y1="0" x2="0" y2="7" stroke="#D97706" strokeWidth="1.5" />
            </pattern>

            {/* CAD Dimension Arrowheads */}
            <marker id="cadArrowRedEnd" viewBox="0 0 8 8" refX="7" refY="4" markerWidth="6" markerHeight="6" orient="auto">
              <path d="M0,1 L7,4 L0,7 Z" fill="var(--cad-dim)" />
            </marker>
            <marker id="cadArrowRedStart" viewBox="0 0 8 8" refX="1" refY="4" markerWidth="6" markerHeight="6" orient="auto">
              <path d="M8,1 L1,4 L8,7 Z" fill="var(--cad-dim)" />
            </marker>
            <marker id="cadArrowInkEnd" viewBox="0 0 8 8" refX="7" refY="4" markerWidth="6" markerHeight="6" orient="auto">
              <path d="M0,1 L7,4 L0,7 Z" fill="var(--cad-subtext)" />
            </marker>
            <marker id="cadArrowInkStart" viewBox="0 0 8 8" refX="1" refY="4" markerWidth="6" markerHeight="6" orient="auto">
              <path d="M8,1 L1,4 L8,7 Z" fill="var(--cad-subtext)" />
            </marker>
          </defs>

          {/* Background Grid */}
          <rect width={svgW} height={svgH} fill="var(--cad-bg)" />
          <rect width={svgW} height={svgH} fill="url(#cadMajorGrid)" />

          {/* Architectural Frame Hairline */}
          <rect x="10" y="10" width={svgW - 20} height={svgH - 20} rx="8" fill="none" stroke="var(--cad-grid-major)" strokeWidth="1" />

          {/* CAD Title Block (Top Right) */}
          <g transform={`translate(${svgW - 266}, 20)`}>
            <rect width="244" height="28" rx="6" fill="var(--cad-bg)" fillOpacity="0.94" stroke="var(--cad-grid-major)" strokeWidth="1" />
            <circle cx="14" cy="14" r="3.5" fill="var(--cad-dim)" />
            <text x="26" y="17.5" textAnchor="start" fontSize="9.5" fontWeight="700" fill="var(--cad-text)" fontFamily="monospace" letterSpacing="0.5">
              SUMER CAD 2D · UTM 38N · AUTO
            </text>
          </g>

          {/* Horizontal Width Reference Rulers (1.0m, 2.0m, 3.0m) */}
          {[1, 2, 3].map((w) => {
            const y = sy(w);
            if (y < 46) return null;
            return (
              <g key={w}>
                <line x1={padX} y1={y} x2={svgW - padX} y2={y} stroke="var(--cad-grid-major)" strokeDasharray="3,5" strokeWidth="1" />
                <text x={padX - 10} y={y + 3.5} textAnchor="end" fontSize="9.5" fill="var(--cad-subtext)" fontFamily="monospace">
                  {w.toFixed(1)}m
                </text>
              </g>
            );
          })}

          {/* Sidewalk Polygon + Curbline Baseline */}
          {stations.length >= 2 && (
            <>
              <polygon points={polygonPoints} fill="url(#sidewalkArchFill)" stroke="var(--cad-stroke)" strokeWidth="2.1" strokeLinejoin="round" />
              {/* Bold Curbstone Baseline */}
              <line x1={sx(minSta)} y1={baselineY} x2={sx(maxSta)} y2={baselineY} stroke="var(--cad-base)" strokeWidth="3.2" strokeLinecap="round" />
              <text x={padX} y={baselineY + 14} fontSize="9" fontWeight="700" fill="var(--cad-subtext)" fontFamily="monospace">
                CURB BASELINE
              </text>
            </>
          )}

          {/* Partial Interval Area Callout Pills */}
          {intervals.map((iv, idx) => {
            if (iv.length_m <= 0) return null;
            const x1 = sx(iv.start_station_m);
            const x2 = sx(iv.end_station_m);
            if (x2 - x1 < 48) return null;
            const midX = (x1 + x2) / 2;
            const midY = sy(iv.average_width_m * 0.45);
            return (
              <g key={`${iv.start_station_m}-${idx}`}>
                <rect
                  x={midX - 24}
                  y={midY - 9}
                  width="48"
                  height="16"
                  rx="4"
                  fill="var(--cad-bg)"
                  fillOpacity="0.9"
                  stroke="var(--cad-grid-major)"
                  strokeWidth="0.9"
                />
                <text
                  x={midX}
                  y={midY + 2.5}
                  textAnchor="middle"
                  fontSize="9.5"
                  fontWeight="700"
                  fill="var(--cad-text)"
                  fontFamily="monospace"
                >
                  {iv.horizontal_area_m2.toFixed(1)}m²
                </text>
              </g>
            );
          })}

          {/* Exclusions & Obstacles */}
          {exclusions.map((ex) => {
            const cx = sx(ex.station_from_m ?? minSta + spanX * 0.15);
            const approved = Boolean(ex.engineer_approved);
            const stroke = approved ? "#D92D20" : "#D97706";
            const fill = approved ? "url(#exclCadRed)" : "url(#exclCadAmber)";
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
                  strokeWidth="1.75"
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
                strokeWidth="1.75"
                strokeDasharray={dash}
              />
            );
          })}

          {/* Station CAD Width Dimension Lines, Arrows & Draggable Optical Handles */}
          {stations.map((st, idx) => {
            const x = sx(st.station_m);
            const y = sy(st.width_m);
            const active = dragIdx === idx;
            return (
              <g key={`${st.station_m}-${idx}`}>
                {/* Vertical CAD Width Dimension Arrow */}
                <line
                  x1={x}
                  y1={baselineY - 4}
                  x2={x}
                  y2={y + 8}
                  stroke="var(--cad-dim)"
                  strokeOpacity={active ? "1" : "0.65"}
                  strokeWidth={active ? "1.6" : "1.15"}
                  markerStart="url(#cadArrowRedStart)"
                  markerEnd="url(#cadArrowRedEnd)"
                />
                {/* Curb Baseline Tick Mark */}
                <line x1={x} y1={baselineY - 5} x2={x} y2={baselineY + 10} stroke="var(--cad-base)" strokeWidth="1.4" />

                {/* Draggable Swiss Target Handle */}
                <circle
                  cx={x}
                  cy={y}
                  r={active ? 8.5 : 6}
                  fill="var(--cad-bg)"
                  stroke="var(--cad-dim)"
                  strokeWidth={active ? "2.6" : "2.1"}
                  className={readOnly ? "cursor-default" : "cursor-ns-resize"}
                  onPointerDown={(e) => {
                    if (readOnly) return;
                    e.currentTarget.setPointerCapture(e.pointerId);
                    setDragIdx(idx);
                  }}
                />
                <circle cx={x} cy={y} r="2" fill="var(--cad-dim)" className="pointer-events-none" />

                {/* Framed Width Label Pill */}
                <rect
                  x={x - 20}
                  y={y - 25}
                  width="40"
                  height="15"
                  rx="4"
                  fill={active ? "var(--cad-dim)" : "var(--cad-bg)"}
                  stroke={active ? "var(--cad-dim)" : "var(--cad-grid-major)"}
                  strokeWidth="0.9"
                />
                <text
                  x={x}
                  y={y - 14.5}
                  textAnchor="middle"
                  fontSize="9.5"
                  fontWeight="700"
                  fill={active ? "#FFFFFF" : "var(--cad-text)"}
                  fontFamily="monospace"
                >
                  {st.width_m.toFixed(2)}m
                </text>

                {/* Station Chainage Label */}
                <text x={x} y={baselineY + 25} textAnchor="middle" fontSize="9.5" fontWeight="600" fill="var(--cad-subtext)" fontFamily="monospace">
                  {formatStationLabel(st.station_m)}
                </text>
              </g>
            );
          })}

          {/* Overall Total Corridor Length CAD Dimension Line (Bottom) */}
          {stations.length >= 2 && (
            <g>
              <line x1={sx(minSta)} y1={baselineY + 32} x2={sx(minSta)} y2={baselineY + 60} stroke="var(--cad-subtext)" strokeWidth="1" strokeOpacity="0.6" />
              <line x1={sx(maxSta)} y1={baselineY + 32} x2={sx(maxSta)} y2={baselineY + 60} stroke="var(--cad-subtext)" strokeWidth="1" strokeOpacity="0.6" />
              <line
                x1={sx(minSta) + 4}
                y1={baselineY + 50}
                x2={sx(maxSta) - 4}
                y2={baselineY + 50}
                stroke="var(--cad-subtext)"
                strokeWidth="1.25"
                markerStart="url(#cadArrowInkStart)"
                markerEnd="url(#cadArrowInkEnd)"
              />
              <rect
                x={(sx(minSta) + sx(maxSta)) / 2 - 58}
                y={baselineY + 40}
                width="116"
                height="20"
                rx="10"
                fill="var(--cad-bg)"
                stroke="var(--cad-grid-major)"
                strokeWidth="1"
              />
              <text
                x={(sx(minSta) + sx(maxSta)) / 2}
                y={baselineY + 53.5}
                textAnchor="middle"
                fontSize="10.5"
                fontWeight="700"
                fill="var(--cad-text)"
                fontFamily="monospace"
              >
                L = {totalLenM.toFixed(2)} m
              </text>
            </g>
          )}
        </svg>
      </div>
    </div>
  );
}
