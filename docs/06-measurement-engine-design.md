# 06. Measurement & Calculation Engine Design — Sumer Measure

The **Engineering Calculation Engine** (`packages/calc-engine`, Python package `sumer_calc`) is an independent, deterministic mathematical library with **zero UI, zero database, and zero LLM dependencies**.

---

## 1. Module Architecture

```text
packages/calc-engine/sumer_calc/
├── models.py              # Strongly-typed immutable Pydantic v2 schemas & engineering enums
├── sidewalk.py            # Smart Linear Sidewalk Engine (variable spacing, segments, curves, polygon fallback)
├── geometry.py            # Shoelace, polygon with holes, polyline, curved arc/chord, 2D vs 3D surface, angles
├── earthworks.py          # Cross-sections, Average-End-Area, Prismoidal volumes, cut/fill balance
├── geodesic.py            # WGS84 -> Auto-UTM / Local Engineering CRS (pyproj) & ellipsoidal geodesic area
├── quantity_surveying.py  # 20 civil/architectural BOQ modules with configurable formulas & deduction rules
├── quality_control.py     # Device tiers, calibration verification, drift detection, uncertainty propagation, 4-tier classification
└── exceptions.py          # Typed engineering validation errors (never silent NaN or wrong signs)
```

---

## 2. Smart Linear Sidewalk Engine (`sidewalk.py`)

### 2.1 Variable-Spacing Trapezoidal Integration
Stations are sorted per `segment_index` by `station_m`. **Fixed 5-meter intervals are NEVER enforced** — stations may occur at `0.00, 3.40, 5.00, 5.01 (sudden setback), 12.75, 20.00, ...`.

For each consecutive pair of stations $i$ and $i+1$ within the same segment:
- Interval length: $L_i = s_{i+1} - s_i$ (horizontal)
- If vertical elevation change $\Delta z_i = z_{i+1} - z_i$ is present:
  - 3D slope length: $L_{3D,i} = \sqrt{L_i^2 + \Delta z_i^2}$
- Partial horizontal projected area:
  $$A_{\text{horiz}, i} = \frac{W_i + W_{i+1}}{2} \times L_i$$
- Partial actual 3D surface area (accounting for longitudinal grade and average cross-slope $\bar{g}_i$):
  $$A_{3D, i} = \frac{W_i + W_{i+1}}{2} \times \sqrt{1 + \bar{g}_i^2} \times L_{3D,i}$$
- **Curved Sidewalk Correction:** When a segment interval defines a horizontal curve radius $R$ (centerline or inner-edge radius), the engine computes the true annular sector area rather than a flat chord trapezoid:
  - Given inner-edge radius $R_{\text{in}}$ and arc length $L_{\text{arc}}$ along the inner edge (central angle $\theta = L_{\text{arc}} / R_{\text{in}}$) with linearly varying width $W(\phi)$ from $W_1$ to $W_2$:
    $$A_{\text{curve}} = \int_{0}^{\theta} \frac{1}{2}\left[(R_{\text{in}} + W(\phi))^2 - R_{\text{in}}^2\right] d\phi = \theta \left( R_{\text{in}}\frac{W_1 + W_2}{2} + \frac{W_1^2 + W_1 W_2 + W_2^2}{6} \right)$$
  - Notice that as $R_{\text{in}} \to \infty$ (with $\theta R_{\text{in}} = L$), this exact integral converges smoothly to $\frac{W_1 + W_2}{2} L$!
- **Sudden Width Step / Geometry Change:** Engineers can enter two stations at the same chainage (e.g., `0+010.00` W=1.20m and `0+010.00` W=2.00m) for a perpendicular setback without dividing by zero ($L_i = 0 \implies A_i = 0$, boundary step clearly rendered in 2D plan!).

### 2.2 Polygon-First Mode When Reliable Boundary Coordinates Exist
If all stations in a segment carry valid projected 2D/3D edge pairs $(P_{1,i}, P_{2,i})$ (e.g., from RTK GNSS, Total Station, or verified local coordinates):
1. Construct the closed boundary ring: $P_{1,0} \to P_{1,1} \to \dots \to P_{1,n} \to P_{2,n} \to \dots \to P_{2,0} \to P_{1,0}$.
2. Validate topological simplicity via `shapely.is_valid` (detecting bow-tie / self-intersections!).
3. Compute exact polygon area via Shoelace / GEOS and subtract polygon exclusions (`shapely.difference`).
4. Cross-check polygon area against trapezoidal approximation and report the delta percentage for QA review!

### 2.3 Exclusions & Deductions
Exclusion zones (`RECTANGLE`, `CIRCLE`, `POLYGON`, `DIRECT_AREA`) are evaluated deterministically:
- `RECTANGLE`: $L \times W$
- `CIRCLE`: $\pi r^2$
- `POLYGON`: Shoelace area
- `DIRECT_AREA`: validated non-negative area
- **Safety Invariant:** Only `engineer_approved == True` exclusions deduct from billable `net_area_m2` (unapproved AI suggestions are itemized separately as `pending_ai_exclusion_area_m2`). Net area is clamped to $\ge 0$ with an explicit warning if exclusions exceed gross area.

---

## 3. Core Geometry & Earthworks (`geometry.py`, `earthworks.py`)

- **Shoelace Formula:** Signed and unsigned 2D polygon area with vertex ordering verification.
- **Polygons with Holes:** $A_{\text{net}} = A_{\text{outer}} - \sum A_{\text{hole},k}$ with containment & non-overlap validation via Shapely.
- **3D Surface Area:** Triangulated 3D mesh area via cross-product norm $\frac{1}{2} \|\vec{AB} \times \vec{AC}\|$ for sloped roofs, ramps, and embankments, paired with horizontal projected area.
- **Curved Boundary Approximation:** Circular arc (3-point or radius+chord) and Catmull-Rom / cubic spline discretization with configurable chord sagitta tolerance ($\le 5\text{ mm}$).
- **Cross-Sections & Cut/Fill:**
  - Cross-section area from offset/elevation pairs $(d_k, z_k)$ against design datum or existing-vs-proposed profiles.
  - **Average-End-Area Method:** $V = \frac{A_1 + A_2}{2} \times L$
  - **Prismoidal Formula:** $V = \frac{L}{6}(A_1 + 4 A_m + A_2)$ when mid-section $A_m$ is provided.
  - Separate cumulative Cut ($V_{\text{cut}}$), Fill ($V_{\text{fill}}$), and Net Balance ($V_{\text{cut}} - V_{\text{fill}}$).

---

## 4. Geospatial Integrity (`geodesic.py`)

- **Hard Rule:** Rejects any attempt to compute area directly from raw `(lat, lon)` degrees.
- **Automatic UTM Selection:** Given WGS84 centroid $(\phi, \lambda)$, computes zone $Z = \lfloor(\lambda + 180)/6\rfloor + 1$ and EPSG `32600 + Z` (Northern Hemisphere, e.g., `EPSG:32638` for Baghdad/Iraq) or `32700 + Z` (Southern Hemisphere).
- **Dual Verification:** Computes both projected UTM planar area (for CAD/DXF alignment) and WGS84 ellipsoidal geodesic area (`pyproj.Geod(ellps="WGS84").geometry_area_perimeter`), reporting projection scale factor distortion.
- **Local Engineering Coordinate System:** Supports 2D Helmert / rigid shift + rotation from UTM to site grid $(E_0, N_0, \alpha)$.

---

## 5. Uncertainty Propagation & Quality Control (`quality_control.py`)

For trapezoidal sidewalk interval $A_i = \frac{W_1 + W_2}{2} L$ with independent standard uncertainties $\sigma_{W_1}, \sigma_{W_2}, \sigma_L$:
$$\sigma_{A_i} = \sqrt{ \left(\frac{L}{2}\sigma_{W_1}\right)^2 + \left(\frac{L}{2}\sigma_{W_2}\right)^2 + \left(\frac{W_1 + W_2}{2}\sigma_L\right)^2 }$$
Cumulative session area uncertainty combines independent intervals in quadrature (plus systematic scale-bias term if uncalibrated):
$$\sigma_{A,\text{total}} = \sqrt{\sum_i \sigma_{A_i}^2} + \epsilon_{\text{sys}} A_{\text{total}}$$

**Classification Gate Rules:**
1. **`ESTIMATED`**: Uncalibrated AR VIO, internal GPS, unverified manual sketch, or tracking-loss contaminated session.
2. **`FIELD_MEASURED`**: Calibrated tape/laser/LiDAR/Raw-Depth with passing calibration check (`relative_error_pct <= project.tolerance_linear_pct`) and zero unmitigated tracking losses.
3. **`SURVEY_VERIFIED`**: RTK `FIX` GNSS or Total Station coordinates verified against a `survey_control_point` within project tolerance.
4. **`ENGINEER_APPROVED`**: Requires prior `FIELD_MEASURED` or `SURVEY_VERIFIED` status + explicit sign-off by `SENIOR_APPROVER` / licensed engineer recorded in `approval_history`.
