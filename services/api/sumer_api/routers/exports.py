"""Export router: Excel (.xlsx), PDF (.pdf), AutoCAD DXF (.dxf), GeoJSON, CSV, and 2D SVG plan."""

from __future__ import annotations

from fastapi import APIRouter, HTTPException, Query
from fastapi.responses import Response

from ..db import db_connection
from ..exporters.csv_exporter import generate_csv_export
from ..exporters.dxf_exporter import generate_dxf_drawing
from ..exporters.excel_exporter import generate_excel_report
from ..exporters.geojson_exporter import generate_geojson
from ..exporters.pdf_exporter import generate_pdf_report
from ..exporters.svg_drawing import generate_svg_drawing
from ..service import fetch_full_session_bundle

router = APIRouter(prefix="/api/sessions", tags=["exports"])


@router.get("/{session_id}/export/{fmt}")
def export_session(
    session_id: str,
    fmt: str,
    lang: str = Query(default="ar", pattern="^(ar|en)$"),
) -> Response:
    with db_connection() as conn:
        bundle = fetch_full_session_bundle(conn, session_id)
    if not bundle:
        raise HTTPException(status_code=404, detail="Measurement session not found")

    code = bundle["session"]["session_code"]
    f = fmt.lower().strip()

    if f == "xlsx":
        data = generate_excel_report(bundle, lang=lang)
        return Response(
            content=data,
            media_type="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            headers={"Content-Disposition": f'attachment; filename="sumer_{code}.xlsx"'},
        )
    if f == "pdf":
        data = generate_pdf_report(bundle, lang=lang)
        return Response(
            content=data,
            media_type="application/pdf",
            headers={"Content-Disposition": f'attachment; filename="sumer_{code}.pdf"'},
        )
    if f == "dxf":
        data = generate_dxf_drawing(bundle)
        return Response(
            content=data,
            media_type="application/dxf",
            headers={"Content-Disposition": f'attachment; filename="sumer_{code}.dxf"'},
        )
    if f == "geojson":
        data = generate_geojson(bundle)
        return Response(
            content=data,
            media_type="application/geo+json",
            headers={"Content-Disposition": f'attachment; filename="sumer_{code}.geojson"'},
        )
    if f == "csv":
        data = generate_csv_export(bundle)
        return Response(
            content=data,
            media_type="text/csv; charset=utf-8",
            headers={"Content-Disposition": f'attachment; filename="sumer_{code}.csv"'},
        )
    if f == "svg":
        svg = generate_svg_drawing(bundle, lang=lang)
        return Response(
            content=svg.encode("utf-8"),
            media_type="image/svg+xml",
            headers={"Content-Disposition": f'inline; filename="sumer_{code}.svg"'},
        )

    raise HTTPException(status_code=400, detail=f"Unsupported export format '{fmt}'. Use xlsx, pdf, dxf, geojson, csv, or svg.")


from pathlib import Path
from fastapi.responses import FileResponse

download_router = APIRouter(prefix="/api/downloads", tags=["downloads"])


@download_router.get("/android-apk")
def download_android_apk():
    """Serve the compiled native Android Kotlin + ARCore APK tailored for Samsung Galaxy S24 Ultra."""
    repo_root = Path(__file__).resolve().parents[4]
    apk_path = repo_root / "apps" / "android" / "app" / "build" / "outputs" / "apk" / "debug" / "app-debug.apk"
    if not apk_path.exists():
        raise HTTPException(
            status_code=404,
            detail="Android APK is still compiling or has not been built yet.",
        )
    return FileResponse(
        path=str(apk_path),
        media_type="application/vnd.android.package-archive",
        filename="SumerMeasure-GalaxyS24Ultra-ARCore.apk",
    )

