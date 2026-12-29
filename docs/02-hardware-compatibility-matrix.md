# 02. Hardware Compatibility Matrix — Sumer Measure

Sumer Measure **never assumes** every smartphone supports LiDAR, ToF depth sensors, or advanced ARCore/ARKit features. At session startup, the mobile client probes device hardware (`DeviceCapabilityProfile`) and restricts available measurement modes, guidance UI, and maximum attainable `AccuracyClass`.

---

## 1. Device Capability Tiers

| Tier | Hardware Profile | Example Devices | Supported Measurement Modes | Typical Short-Span Uncertainty (≤4 m, Calibrated)* | Max Auto Accuracy Class (Without External Survey Verification) |
|---|---|---|---|---|---|
| **Tier 0 — Basic / No AR** | No ARCore/ARKit support or camera/IMU uncertified | Budget Android phones, rugged tablets without ARCore certification, Desktop browsers | Manual entry, Photo annotation, Bluetooth Laser Meter, External RTK GNSS, Map-based digitizing | Manual/Laser: ±1–5 mm (instrument dependent) | `FIELD_MEASURED` (with calibrated tape/laser) or `ESTIMATED` (manual sketch) |
| **Tier 1 — Standard AR (VIO Only)** | ARCore certified (no Depth API) or ARKit without LiDAR | Mid-range Android (API 24+), iPhone 11/12/13/14/15/16 (non-Pro), standard iPad | AR Plane-Based Point-to-Point, Ground Widths, Polygons (requires textured planar surfaces + initialization sweep) | ±2.5% – ±6.0% (degrades >5 m or on smooth/wet surfaces) | `ESTIMATED` (or `FIELD_MEASURED` only after reference-distance calibration check passes) |
| **Tier 2 — AR + Software Depth API** | ARCore certified + Depth API / Raw Depth API (no hardware ToF) | Most modern Android phones (Pixel 6–10, Samsung Galaxy S21–S26, Xiaomi/OnePlus flagships — >85% active ARCore fleet) | AR Raw Depth point-cloud snapping, non-planar curb/edge probing, confidence-gated measurements | ±1.5% – ±3.5% within 0.5–4.0 m when Raw Depth confidence ≥ 0.7 | `FIELD_MEASURED` (short spans with passing calibration) |
| **Tier 3 — Hardware Depth (LiDAR / dToF)** | Apple LiDAR Scanner or Android hardware ToF sensor exposed to ARCore | iPhone 12 Pro – 17 Pro / Pro Max, iPad Pro (2020+), select ToF Android devices | ARKit LiDAR Scene Reconstruction, instant mesh raycasting, **Apple RoomPlan** (iOS indoor only), 3D surface area | ±0.8% – ±2.0% within 0.5–4.5 m indoors/shaded outdoors; degrades in harsh direct IR sunlight >3.5 m | `FIELD_MEASURED` (requires known control check for `SURVEY_VERIFIED`) |
| **Tier 4 — Hybrid External Instrument** | Any Tier 0–3 device paired with Bluetooth Laser Meter and/or RTK GNSS Rover | Phone/Tablet + Leica DISTO X4/X6 or Bosch GLM 50-27 CG; Phone/Tablet + Emlid Reach RS3/RX / Trimble / Leica RTK | Sub-centimeter laser widths + centimeter RTK FIX boundary coordinates + NTRIP RTCM3 corrections | Laser: ±1.0–1.5 mm; RTK FIX: ±1–2 cm H / ±2–3 cm V | `SURVEY_VERIFIED` (when RTK `FIX` + control point check within project tolerance) |

*\*Ranges are engineering expectations subject to mandatory field validation (see Deliverable 8). Sumer Measure NEVER hardcodes or fabricates centimeter accuracy.*

---

## 2. OS & SDK Minimum Requirements

| Platform | Minimum OS | Recommended OS | Native SDKs | Hardware Capability Runtime Checks |
|---|---|---|---|---|
| **Android** | Android 8.0 (API 26) for Core/Manual/BLE; Android 10+ (API 29) for AR | Android 13–16 (API 33–36) | Kotlin 2.x, ARCore SDK (`com.google.ar:core`), AndroidX CameraX, Play Services Location, Android BLE (`BluetoothGatt`), Room (SQLite) | `ArCoreApk.checkAvailability()`, `session.isDepthModeSupported(Config.DepthMode.RAW_DEPTH_ONLY)`, `PackageManager.FEATURE_BLUETOOTH_LE`, `LocationManager.gnssCapabilities` |
| **iOS / iPadOS** | iOS 16.0 | iOS 17–19 | Swift 6, ARKit, RealityKit, RoomPlan (gated), CoreLocation, CoreBluetooth, GRDB/SQLite | `ARWorldTrackingConfiguration.isSupported`, `ARWorldTrackingConfiguration.supportsSceneReconstruction(.mesh)`, `RoomCaptureSession.isSupported` |
| **Web Dashboard** | Chrome/Edge 115+, Safari 17+, Firefox 115+ | Latest Evergreen | Next.js 15+, React 19, TypeScript 5.x, SVG/Canvas 2D CAD Editor, MapLibre GL JS (Phase 3) | Responsive Desktop/Tablet UI; RTL Arabic primary + LTR English |

---

## 3. Sensor & Peripheral Compatibility Matrix

| External Hardware Category | Protocol | Android Support | iOS Support | Key Telemetry Recorded |
|---|---|---|---|---|
| **Leica DISTO (D2, X3, X4, X6, S910)** | BLE GATT (Disto Service) | Native `BluetoothGatt` | Native `CoreBluetooth` | Distance (m), inclination/tilt (deg), horizontal projected distance, device serial |
| **Bosch Professional GLM (50-27 CG, 100-25 C, 150-27 C)** | BLE GATT (Bosch MT Protocol) | Native `BluetoothGatt` | Native `CoreBluetooth` | Distance (m), angle (deg), measurement reference edge (front/rear/pin) |
| **RTK GNSS Rovers (Emlid Reach, u-blox ZED-F9P, Trimble, Leica, CHCNAV)** | Bluetooth SPP (Android) / BLE UART / TCP NMEA-0183 + NTRIP v1/v2 | Direct socket parser (primary) + Mock Location fallback | External Accessory (MFi) / BLE UART NMEA parser | Lat, Lon, Ellipsoidal/Orthometric Height, Fix Quality (`GGA`), `HDOP`/`PDOP`, `GST` σN/σE/σU, Satellite count, Diff age |
| **Digital Measuring Wheel (BLE)** | BLE GATT / HID | Supported (optional chainage odometer) | Supported | Cumulative linear chainage (m), pulse count |
| **Total Station Exports (CSV / DXF / LandXML / GSI)** | File import (USB/Cloud/Web) | File picker | File picker | Control points (E, N, Z), traverse points, surveyed boundaries |

---

## 4. Graceful Degradation Rules

1. **No ARCore/ARKit:** Hide AR camera entry points; default to **Manual + Laser + Photo + Map** workflow without crashing or faking AR.
2. **ARCore without Depth API:** Disable Raw Depth snapping; require explicit horizontal plane detection + wider tolerance warning banner.
3. **iOS without LiDAR:** Hide RoomPlan and Scene Mesh modes; use ARKit plane raycasting with `ESTIMATED` badge until calibrated.
4. **Tracking Lost (`PAUSED` / `LIMITED`):** Immediately **lock "Add Point" button**, freeze measurement capture, display Arabic/English tracking recovery banner, and log a tracking-interruption event in session telemetry.
5. **RTK Drops from `FIX` to `FLOAT`/`SINGLE`:** Show live degradation alert, flag vertices captured under non-FIX state, and prevent automatic `SURVEY_VERIFIED` classification.
