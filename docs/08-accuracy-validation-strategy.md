# 08. Accuracy Validation Strategy — Sumer Measure

Engineering measurement systems earn field trust through **reproducible validation against independent physical references**, never marketing claims.

---

## 1. Four-Tier Accuracy Classification Policy

| Class | Arabic Label | Entry Requirements | Allowed Uses |
|---|---|---|---|
| **1. `ESTIMATED`** | تقديري | Default for uncalibrated AR VIO, smartphone internal GPS, AI-only draft polygons, or sessions with tracking-loss events. | Preliminary feasibility, visual scoping, rough tender estimates. **Not billable.** |
| **2. `FIELD_MEASURED`** | مقاس ميدانياً | Calibrated tape, BLE Laser Meter, or AR Depth/LiDAR with passing pre-session reference check ($\le$ project linear tolerance) and zero unmitigated tracking losses. | Routine progress tracking, site quantity checks, municipal minor works. |
| **3. `SURVEY_VERIFIED`** | مدقق مساحياً | Surveyed via RTK GNSS (`FIX` quality=4, HDOP $\le 1.5$, diff age $\le 5\text{ s}$) or Total Station import, tied to $\ge 1$ verified `survey_control_point` within project tolerance. | Contractual BOQ, Interim Payment Certificates (IPC), as-built CAD. |
| **4. `ENGINEER_APPROVED`** | معتمد هندسياً | Must already be `FIELD_MEASURED` or `SURVEY_VERIFIED` + formal review & sign-off by `SENIOR_APPROVER` with immutable revision snapshot. | Official billing, municipal handover, ERP export. |

---

## 2. Multi-Layer Verification Protocol

### Layer A — Deterministic Mathematical Verification (Automated CI)
- **Unit & Analytical Benchmarks:** Closed-form known shapes (rectangles, right triangles, irregular 90 m sidewalk benchmark, circular annular sidewalk arcs, polygons with interior holes, 3D inclined planes at 30°/45°, prismoidal vs. average-end-area earthwork solids).
- **Geodesic Cross-Check:** Verify UTM projected area vs. WGS84 ellipsoidal geodesic area (`pyproj.Geod`) agrees within known UTM scale factor ($\le 0.08\%$ within central zone, e.g., Baghdad `EPSG:32638`).
- **Adversarial Edge Cases:** Zero-length setback step, duplicate vertices, self-intersecting bow-tie polygons (must raise `GeometryValidationError`), negative dimensions, exclusions exceeding gross area, unapproved AI exclusions.

### Layer B — Pre-Session Field Calibration Procedure
Before capturing AR or hybrid measurements, the engineer measures a **Known Reference Distance** (e.g., 2.000 m steel tape, standard curbstone length, or laser check baseline):
1. Record `expected_value_m` and `measured_value_m`.
2. Compute $|\Delta| = |m - e|$ and relative error $\varepsilon = \frac{|\Delta|}{e} \times 100\%$.
3. Compare against `project.tolerance_linear_pct` (default `1.5%`, configurable per contract).
4. If `passed == False`: block promotion to `FIELD_MEASURED`, display recalibration prompt, and store failed check in `calibration_records`.

### Layer C — Runtime Sensor Integrity & Drift Monitoring (Phase 2–3)
- **Tracking Loss Gate:** If ARCore `camera.trackingState != TRACKING` or ARKit `camera.trackingState != .normal`, lock point capture immediately.
- **VIO Drift Guard:** Flag `drift_warning_flag = True` whenever cumulative AR walking distance exceeds `15.0 m` without a loop-closure anchor, laser check, or RTK tie-in.
- **Repeated Measurement Check:** For critical widths, support 2–3 repeated captures; compute sample mean $\bar{x}$, sample std dev $s$, and reject/warn if spread exceeds tolerance.
- **RTK Fix Guard:** Parse `$GNGGA` + `$GNGST`; downgrade any point where `quality != 4` (not RTK FIX) or $\sqrt{\sigma_E^2 + \sigma_N^2} > \text{project\_threshold}$.

### Layer D — Physical Field Validation Campaign (Before Production Sign-Off)
Execute standardized field trials on a real 90 m irregular sidewalk with independently surveyed Total Station control points (gold standard $\pm 3\text{ mm}$):

| Test Scenario | Device Class | Reference Ground Truth | Recorded Metrics |
|---|---|---|---|
| 1. Short width spans (1.0–3.5 m) | Tier 1 (AR VIO), Tier 2 (Raw Depth), Tier 3 (LiDAR), Tier 4 (BLE Laser) | Total Station + Steel Tape | Mean Bias (mm), RMSE (mm), 95th Percentile Error (%) |
| 2. 90 m Irregular Sidewalk Area | Manual Tape, BLE Laser + Wheel, AR + Stationing, RTK GNSS Polygon | Total Station Polygon | Gross Area Error (%), Net Area Error (%), Drift vs. Chainage |
| 3. Environmental Stress Tests | All Tiers | Same 90 m benchmark | Midday Iraqi summer sunlight (>80k lux), wet asphalt glare, smooth concrete, pedestrian occlusion |
| 4. Offline Recovery & Sync | Android + iOS | Server PostGIS audit | Zero data loss across airplane-mode kill/restart + concurrent edit conflict test |

All measured field errors and hardware limitations are published transparently in a **Field Validation Report** attached to each release.
