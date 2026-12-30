"""Deterministic parsers for External Surveying Instruments:
1. External RTK GNSS Receivers via NMEA-0183 ($GNGGA/$GPGGA + $GNGST/$GPGST)
2. Bluetooth Laser Distance Meters (Leica DISTO BLE float32 & Bosch GLM packets)
"""

from __future__ import annotations

import math
import struct
from typing import Literal

from pydantic import BaseModel, ConfigDict

from .exceptions import SumerCalcError
from .models import GnssFixQuality


class NmeaGgaRecord(BaseModel):
    model_config = ConfigDict(frozen=True)

    utc_time: str
    latitude: float
    longitude: float
    fix_quality_code: int
    fix_quality: GnssFixQuality
    satellites_used: int
    hdop: float | None
    orthometric_altitude_m: float | None
    geoid_separation_m: float | None
    diff_age_s: float | None


class NmeaGstRecord(BaseModel):
    model_config = ConfigDict(frozen=True)

    utc_time: str
    sigma_lat_m: float
    sigma_lon_m: float
    sigma_alt_m: float
    horizontal_rms_m: float


class LaserMeasurementRecord(BaseModel):
    model_config = ConfigDict(frozen=True)

    instrument_family: Literal["LEICA_DISTO", "BOSCH_GLM", "GENERIC_LASER"]
    slope_distance_m: float
    inclination_deg: float
    horizontal_distance_m: float
    vertical_delta_m: float
    estimated_instrument_sigma_m: float


def verify_nmea_checksum(sentence: str) -> str:
    """Validate NMEA-0183 XOR checksum (*HH) and return payload between '$' and '*'."""
    s = sentence.strip()
    if not s.startswith("$") or "*" not in s:
        raise SumerCalcError("Invalid NMEA-0183 sentence: missing leading '$' or '*HH' checksum.")
    body, checksum_hex = s[1:].split("*", 1)
    expected = 0
    for ch in body:
        expected ^= ord(ch)
    try:
        actual = int(checksum_hex[:2], 16)
    except ValueError as exc:
        raise SumerCalcError("Invalid NMEA hexadecimal checksum.") from exc
    if expected != actual:
        raise SumerCalcError(f"NMEA checksum mismatch: expected {expected:02X}, got {actual:02X}.")
    return body


def _nmea_dm_to_dd(raw_dm: str, hemi: str) -> float:
    if not raw_dm:
        raise SumerCalcError("Empty NMEA coordinate field.")
    dot_idx = raw_dm.index(".")
    deg_len = dot_idx - 2
    degrees = float(raw_dm[:deg_len])
    minutes = float(raw_dm[deg_len:])
    dd = degrees + minutes / 60.0
    if hemi in ("S", "W"):
        dd = -dd
    return dd


def parse_nmea_gga(sentence: str) -> NmeaGgaRecord:
    """Parse $GNGGA / $GPGGA sentence from an external RTK GNSS rover (Emlid Reach, Trimble, u-blox ZED-F9P)."""
    body = verify_nmea_checksum(sentence)
    fields = body.split(",")
    if len(fields) < 14 or not fields[0].endswith("GGA"):
        raise SumerCalcError("Sentence is not a valid NMEA GGA fix record.")

    fix_code = int(fields[6] or "0")
    fix_map = {
        0: GnssFixQuality.NONE,
        1: GnssFixQuality.SINGLE,
        2: GnssFixQuality.DGPS,
        4: GnssFixQuality.RTK_FIX,
        5: GnssFixQuality.RTK_FLOAT,
    }
    fix_enum = fix_map.get(fix_code, GnssFixQuality.SINGLE)

    lat = _nmea_dm_to_dd(fields[2], fields[3])
    lon = _nmea_dm_to_dd(fields[4], fields[5])
    sats = int(fields[7] or "0")
    hdop = float(fields[8]) if fields[8] else None
    alt = float(fields[9]) if fields[9] else None
    geoid = float(fields[11]) if fields[11] else None
    diff_age = float(fields[13]) if fields[13] else None

    return NmeaGgaRecord(
        utc_time=fields[1],
        latitude=round(lat, 8),
        longitude=round(lon, 8),
        fix_quality_code=fix_code,
        fix_quality=fix_enum,
        satellites_used=sats,
        hdop=hdop,
        orthometric_altitude_m=alt,
        geoid_separation_m=geoid,
        diff_age_s=diff_age,
    )


def parse_nmea_gst(sentence: str) -> NmeaGstRecord:
    """Parse $GNGST / $GPGST pseudorange error statistics (true horizontal & vertical standard deviations)."""
    body = verify_nmea_checksum(sentence)
    fields = body.split(",")
    if len(fields) < 9 or not fields[0].endswith("GST"):
        raise SumerCalcError("Sentence is not a valid NMEA GST accuracy record.")

    sig_lat = float(fields[6])
    sig_lon = float(fields[7])
    sig_alt = float(fields[8])
    h_rms = math.hypot(sig_lat, sig_lon)

    return NmeaGstRecord(
        utc_time=fields[1],
        sigma_lat_m=round(sig_lat, 4),
        sigma_lon_m=round(sig_lon, 4),
        sigma_alt_m=round(sig_alt, 4),
        horizontal_rms_m=round(h_rms, 4),
    )


def parse_leica_disto_ble_payload(
    distance_bytes_le: bytes,
    inclination_bytes_le: bytes | None = None,
) -> LaserMeasurementRecord:
    """Decode Leica DISTO BLE GATT little-endian IEEE-754 float32 distance (m) & optional inclination (rad)."""
    if len(distance_bytes_le) < 4:
        raise SumerCalcError("Leica DISTO BLE distance characteristic requires 4 bytes (float32 LE).")
    slope_m = float(struct.unpack("<f", distance_bytes_le[:4])[0])
    if not math.isfinite(slope_m) or slope_m <= 0.0 or slope_m > 300.0:
        raise SumerCalcError(f"Out-of-range laser reading: {slope_m}")

    incl_deg = 0.0
    if inclination_bytes_le and len(inclination_bytes_le) >= 4:
        incl_rad = float(struct.unpack("<f", inclination_bytes_le[:4])[0])
        incl_deg = math.degrees(incl_rad)

    rad = math.radians(incl_deg)
    horiz = slope_m * math.cos(rad)
    vert = slope_m * math.sin(rad)

    return LaserMeasurementRecord(
        instrument_family="LEICA_DISTO",
        slope_distance_m=round(slope_m, 4),
        inclination_deg=round(incl_deg, 3),
        horizontal_distance_m=round(abs(horiz), 4),
        vertical_delta_m=round(vert, 4),
        estimated_instrument_sigma_m=0.0015,
    )


def parse_bosch_glm_measurement(slope_distance_m: float, inclination_deg: float = 0.0) -> LaserMeasurementRecord:
    """Normalize a Bosch Professional GLM Bluetooth laser reading with tilt projection."""
    if slope_distance_m <= 0.0 or slope_distance_m > 250.0:
        raise SumerCalcError(f"Out-of-range Bosch GLM distance: {slope_distance_m}")
    rad = math.radians(inclination_deg)
    return LaserMeasurementRecord(
        instrument_family="BOSCH_GLM",
        slope_distance_m=round(slope_distance_m, 4),
        inclination_deg=round(inclination_deg, 3),
        horizontal_distance_m=round(abs(slope_distance_m * math.cos(rad)), 4),
        vertical_delta_m=round(slope_distance_m * math.sin(rad), 4),
        estimated_instrument_sigma_m=0.0015,
    )
