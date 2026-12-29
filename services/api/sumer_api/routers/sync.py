"""Offline-First Field Synchronization router (idempotent outbox push + conflict detection)."""

from __future__ import annotations

import json

from fastapi import APIRouter

from ..db import db_connection
from ..schemas import OfflineSyncPushRequest, StationPayload
from ..service import create_revision_snapshot, new_id, recalculate_and_persist_session, rows_to_dicts, utc_now_iso

router = APIRouter(prefix="/api/sync", tags=["offline-sync"])


@router.post("/push")
def sync_push(payload: OfflineSyncPushRequest) -> dict:
    """Process batched offline mutations from mobile SQLite outbox with idempotency & conflict detection."""
    results = []
    now = utc_now_iso()

    with db_connection() as conn:
        for mut in payload.mutations:
            # Check idempotency ledger
            existing = conn.execute(
                "SELECT status FROM sync_outbox WHERE mutation_id = ?", (mut.mutation_id,)
            ).fetchone()
            if existing and existing["status"] == "SYNCED":
                results.append({"mutation_id": mut.mutation_id, "status": "ALREADY_SYNCED"})
                continue

            if mut.entity_type == "SESSION_STATIONS":
                sess = conn.execute(
                    "SELECT server_version, approval_status FROM measurement_sessions WHERE id = ?",
                    (mut.entity_id,),
                ).fetchone()
                if not sess:
                    results.append({"mutation_id": mut.mutation_id, "status": "FAILED", "reason": "Session not found"})
                    continue

                if sess["approval_status"] == "APPROVED" or int(sess["server_version"]) > mut.base_server_version:
                    # Never silently overwrite field work — record conflict for senior engineer resolution
                    conn.execute(
                        """
                        INSERT OR REPLACE INTO sync_outbox
                            (mutation_id, entity_type, entity_id, operation, base_server_version, payload_json, status, last_error, created_at, updated_at)
                        VALUES (?, ?, ?, 'UPDATE', ?, ?, 'CONFLICT', ?, ?, ?)
                        """,
                        (
                            mut.mutation_id,
                            mut.entity_type,
                            mut.entity_id,
                            mut.base_server_version,
                            json.dumps(mut.payload, ensure_ascii=False),
                            f"Server version {sess['server_version']} > client base {mut.base_server_version} (status={sess['approval_status']})",
                            now,
                            now,
                        ),
                    )
                    results.append(
                        {
                            "mutation_id": mut.mutation_id,
                            "status": "CONFLICT",
                            "server_version": int(sess["server_version"]),
                        }
                    )
                    continue

                # Apply station update cleanly
                raw_stations = mut.payload.get("stations", [])
                parsed = [StationPayload(**s) for s in raw_stations]
                conn.execute("DELETE FROM sidewalk_stations WHERE session_id = ?", (mut.entity_id,))
                for seq_idx, st in enumerate(parsed, start=1):
                    conn.execute(
                        """
                        INSERT INTO sidewalk_stations (
                            id, session_id, segment_index, sequence_order, station_m, width_m, raw_width_m,
                            elevation_m, cross_slope_pct, curve_radius_m, boundary_change_reason,
                            method, is_manual_override, uncertainty_m, tracking_state, notes, captured_at
                        )
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                        (
                            new_id("stn-"),
                            mut.entity_id,
                            st.segment_index,
                            seq_idx,
                            st.station_m,
                            st.width_m,
                            st.raw_width_m if st.raw_width_m is not None else st.width_m,
                            st.elevation_m,
                            st.cross_slope_pct,
                            st.curve_radius_m,
                            st.boundary_change_reason,
                            st.method.value,
                            1 if st.is_manual_override else 0,
                            st.uncertainty_m,
                            st.tracking_state.value,
                            st.notes,
                            now,
                        ),
                    )
                recalculate_and_persist_session(conn, mut.entity_id, bump_version=True)
                create_revision_snapshot(
                    conn,
                    mut.entity_id,
                    mut.payload.get("author_name", f"Offline Sync ({payload.device_id})"),
                    f"Offline sync push {mut.mutation_id}",
                )
                conn.execute(
                    """
                    INSERT OR REPLACE INTO sync_outbox
                        (mutation_id, entity_type, entity_id, operation, base_server_version, payload_json, status, created_at, updated_at)
                    VALUES (?, ?, ?, 'UPDATE', ?, ?, 'SYNCED', ?, ?)
                    """,
                    (
                        mut.mutation_id,
                        mut.entity_type,
                        mut.entity_id,
                        mut.base_server_version,
                        json.dumps(mut.payload, ensure_ascii=False),
                        now,
                        now,
                    ),
                )
                new_ver = conn.execute(
                    "SELECT server_version FROM measurement_sessions WHERE id = ?", (mut.entity_id,)
                ).fetchone()["server_version"]
                results.append({"mutation_id": mut.mutation_id, "status": "SYNCED", "server_version": int(new_ver)})
            else:
                results.append({"mutation_id": mut.mutation_id, "status": "UNSUPPORTED_ENTITY"})

    return {"device_id": payload.device_id, "processed": len(results), "results": results}


@router.get("/conflicts")
def list_sync_conflicts() -> dict:
    with db_connection() as conn:
        rows = rows_to_dicts(
            conn.execute("SELECT * FROM sync_outbox WHERE status = 'CONFLICT' ORDER BY created_at DESC").fetchall()
        )
    return {"count": len(rows), "conflicts": rows}
