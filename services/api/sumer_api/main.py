"""Sumer Measure FastAPI Application Entrypoint."""

from __future__ import annotations

from contextlib import asynccontextmanager

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from .db import db_connection, init_db
from .routers import calc, exports, hierarchy, sessions, sync, vision
from .seed import seed_demo_data_if_empty


@asynccontextmanager
async def lifespan(_app: FastAPI):
    init_db()
    with db_connection() as conn:
        seed_demo_data_if_empty(conn)
    yield


app = FastAPI(
    title="Sumer Measure — Intelligent Engineering Survey & Measurement API",
    version="0.2.0",
    description="Deterministic engineering calculation engine, OpenCV boundary/object analysis, persistent spatial surveying, offline sync, and CAD/BOQ export API.",
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

app.include_router(hierarchy.router)
app.include_router(sessions.router)
app.include_router(calc.router)
app.include_router(vision.router)
app.include_router(exports.router)
app.include_router(exports.download_router)
app.include_router(sync.router)


@app.get("/api/health", tags=["system"])
def health_check() -> dict:
    return {
        "status": "ok",
        "service": "sumer-measure-api",
        "phase": 1,
        "engine": "sumer_calc (deterministic)",
    }
