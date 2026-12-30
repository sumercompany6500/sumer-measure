# 10. Field Calibration & Accuracy Validation Procedure — Sumer Measure

This procedure is mandatory for field engineers using **Samsung Galaxy S24 Ultra** (ARCore + Depth API / Raw Depth API), **OpenCV Photo Boundary Analysis**, **Bluetooth Laser Distance Meters**, or **External RTK GNSS Rovers**.

---

## 1. Pre-Session ARCore Calibration (Samsung Galaxy S24 Ultra)

1. **Environmental Check:** Ensure surfaces have visible texture (concrete grain, paver joints, curbstone edges). Avoid mirror-smooth wet surfaces or shooting straight into direct midday sun without shade.
2. **Surface Initialization Sweep:** Slowly sweep the camera in a smooth figure-8 arc over the ground/curb for 3–5 seconds until the HUD indicator displays **Surface Locked (Floor / Horizontal)** and **ARCore + Raw Depth**.
3. **Known-Distance Reference Check:**
   - Place a certified steel tape or standard reference baseline (recommended **2.000 m** or **5.000 m**).
   - Measure the exact reference baseline using two AR points.
   - Enter `Expected = 2.000 m` and `Measured = <AR reading>` in the **QC Calibration** screen.
   - **Pass Gate:** Relative error $\le 1.50\%$ (`<= 30 mm` over 2.0 m) unlocks `FIELD_MEASURED`. If error $> 1.50\%$, reset tracking and recalibrate before collecting billable quantities.

---

## 2. Long-Distance Sidewalk Drift & Loop Closure Protocol

- **ARCore VIO Drift Limit:** Smartphone VIO accumulates 1%–5% longitudinal scale drift over distances $>15\text{ m}$.
- **Mandatory Procedure for Streets >15 m:**
  1. Measure transverse sidewalk widths ($1.0\text{ m} - 4.5\text{ m}$) locally with ARCore + Raw Depth (or BLE Laser for $\pm 1.5\text{ mm}$ precision).
  2. Anchor longitudinal chainage at known control points, measuring wheel ticks, laser legs, or **RTK GNSS FIX** stations.
  3. Run **Linear Drift Correction** (`/api/calc/drift-correction`) or **Bowditch Loop Closure** (`/api/calc/loop-closure`) at the end of the corridor and verify misclosure $\le 1.0\%$.

---

## 3. OpenCV Photo Object & Boundary Calibration

- Never accept uncalibrated pixel estimates as metric survey data.
- Place a known-dimension scale object (e.g., standard Iraqi clay brick `0.240 m`, curbstone `0.500 m`, or 1.000 m survey ruler) co-planar with the target surface to establish `pixels_per_meter`.
- Review, edit polygon corners manually if shadowed, and explicitly approve every AI/CV suggestion before deducting from BOQ quantities.

---

## 4. External Instrument Verification (RTK GNSS & BLE Laser)

- **RTK GNSS:** Confirm `$GNGGA` fix quality `4 (RTK FIX)`, `HDOP <= 1.5`, differential age `<= 5 s`, and `$GNGST` horizontal RMS `<= 0.030 m`. Check against a project benchmark (`survey_control_points`) before promoting to `SURVEY_VERIFIED`.
- **Bluetooth Laser (Leica DISTO / Bosch GLM):** Confirm measurement reference plane (rear base vs. front edge) and record tilt inclination so horizontal projection $d_h = d \cos\theta$ is applied deterministically.
