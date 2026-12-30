"use client";

import React from "react";

interface IconProps {
  className?: string;
}

/** Custom Sumer Measure Ziggurat + Precision Optical Reticle (1.75px uniform stroke) */
export function IconSumerMark({ className = "size-6" }: IconProps) {
  return (
    <svg viewBox="0 0 32 32" fill="none" className={className} aria-hidden="true">
      <path d="M5 24h22M8 19.5h16M11 15h10M13.5 11h5" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" opacity="0.4" />
      <circle cx="16" cy="17" r="7" stroke="currentColor" strokeWidth="1.75" />
      <path d="M16 5.5v4M16 24.5v3M4.5 17h4M23.5 17h4" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" />
      <circle cx="16" cy="17" r="2" fill="currentColor" />
    </svg>
  );
}

/** Precision AR Camera Viewfinder + Optical Crosshair (Leica / Apple Measure style) */
export function IconArTransit({ className = "size-5" }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className={className} aria-hidden="true">
      <path d="M4 8.5V6a2 2 0 0 1 2-2h2.5M15.5 4H18a2 2 0 0 1 2 2v2.5M20 15.5V18a2 2 0 0 1-2 2h-2.5M8.5 20H6a2 2 0 0 1-2-2v-2.5" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" />
      <circle cx="12" cy="12" r="4" stroke="currentColor" strokeWidth="1.75" />
      <path d="M12 6.5v1.8M12 15.7v1.8M6.5 12h1.8M15.7 12h1.8" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" />
      <circle cx="12" cy="12" r="1.25" fill="currentColor" />
    </svg>
  );
}

/** Variable-Spacing Linear Sidewalk Survey Corridor */
export function IconSidewalkSurvey({ className = "size-5" }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className={className} aria-hidden="true">
      <path d="M3.5 18.5h17" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" />
      <path d="M4 13.5L9.5 11L15 8L20 11" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round" />
      <path d="M4 13.5v5M9.5 11v7.5M15 8v10.5M20 11v7.5" stroke="currentColor" strokeWidth="1.5" strokeDasharray="2 2" opacity="0.7" />
      <circle cx="9.5" cy="11" r="1.5" fill="currentColor" />
      <circle cx="15" cy="8" r="1.5" fill="currentColor" />
    </svg>
  );
}

/** Architectural 2D CAD Dimensioned Blueprint */
export function IconCadBlueprint({ className = "size-5" }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className={className} aria-hidden="true">
      <rect x="3.5" y="4.5" width="17" height="15" rx="2" stroke="currentColor" strokeWidth="1.75" />
      <path d="M7 15h10V10l-4-2-6 3v4Z" fill="currentColor" fillOpacity="0.1" stroke="currentColor" strokeWidth="1.6" strokeLinejoin="round" />
      <path d="M7 17.5h10M7 16.5v2M17 16.5v2" stroke="currentColor" strokeWidth="1.4" strokeLinecap="round" opacity="0.7" />
    </svg>
  );
}

/** Construction Quantity Surveying BOQ Stack */
export function IconBoqQuantities({ className = "size-5" }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className={className} aria-hidden="true">
      <path d="M12 3.5L20 7.8L12 12.1L4 7.8L12 3.5Z" fill="currentColor" fillOpacity="0.1" stroke="currentColor" strokeWidth="1.75" strokeLinejoin="round" />
      <path d="M4 12.2L12 16.5L20 12.2" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round" />
      <path d="M4 16.5L12 20.8L20 16.5" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
}

/** Survey Control & Project Management Hub */
export function IconSurveyHub({ className = "size-5" }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className={className} aria-hidden="true">
      <path d="M12 4.5L19.5 18.5H4.5L12 4.5Z" fill="currentColor" fillOpacity="0.1" stroke="currentColor" strokeWidth="1.75" strokeLinejoin="round" />
      <circle cx="12" cy="13.8" r="1.6" fill="currentColor" />
      <path d="M12 2.5v2M3.5 18.5h17" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" opacity="0.65" />
    </svg>
  );
}

/** OpenCV Object, Edge & Corner Recognition Scanner */
export function IconVisionObjects({ className = "size-5" }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className={className} aria-hidden="true">
      <path d="M4 7.5V5.5A1.5 1.5 0 0 1 5.5 4h2M16.5 4h2A1.5 1.5 0 0 1 20 5.5v2M20 16.5v2a1.5 1.5 0 0 1-1.5 1.5h-2M7.5 20h-2A1.5 1.5 0 0 1 4 18.5v-2" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" />
      <path d="M8.5 9.5L12 7.5L15.5 9.5V14.5L12 16.5L8.5 14.5V9.5Z" fill="currentColor" fillOpacity="0.1" stroke="currentColor" strokeWidth="1.65" strokeLinejoin="round" />
      <path d="M12 12v4.5M12 12l3.5-2.5M12 12L8.5 9.5" stroke="currentColor" strokeWidth="1.5" />
    </svg>
  );
}

/** Leica-Style Laser Rangefinder & RTK Sensor Icon */
export function IconLaserSensor({ className = "size-5" }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className={className} aria-hidden="true">
      <rect x="3.5" y="6.5" width="8.5" height="13.5" rx="2" stroke="currentColor" strokeWidth="1.75" />
      <rect x="5.5" y="9" width="4.5" height="3.5" rx="0.75" fill="currentColor" fillOpacity="0.18" />
      <path d="M12 10.5h8" stroke="currentColor" strokeWidth="1.75" strokeDasharray="2.5 2" strokeLinecap="round" />
      <circle cx="20.5" cy="10.5" r="1.75" fill="currentColor" />
    </svg>
  );
}

/** Chainage Drift Correction & Calibration Scale Icon */
export function IconDriftScale({ className = "size-5" }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className={className} aria-hidden="true">
      <path d="M3.5 15.5h17M3.5 12.5v6M20.5 12.5v6M9.5 14v3M14.5 14v3" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" />
      <path d="M6.5 8.5h11M15 6l2.5 2.5L15 11M9 6L6.5 8.5L9 11" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
}

/** Daylight Sun Icon */
export function IconDaylightSun({ className = "size-4" }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className={className} aria-hidden="true">
      <circle cx="12" cy="12" r="4" stroke="currentColor" strokeWidth="1.75" />
      <path d="M12 3v2M12 19v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M3 12h2M19 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" />
    </svg>
  );
}

/** OLED Night Moon Icon */
export function IconNightOled({ className = "size-4" }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className={className} aria-hidden="true">
      <path d="M20 14.5A8 8 0 0 1 9.5 4a8.2 8.2 0 1 0 10.5 10.5Z" fill="currentColor" fillOpacity="0.14" stroke="currentColor" strokeWidth="1.75" strokeLinejoin="round" />
    </svg>
  );
}
