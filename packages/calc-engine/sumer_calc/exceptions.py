"""Typed engineering validation exceptions for Sumer Measure."""


class SumerCalcError(ValueError):
    """Base exception for deterministic engineering calculation errors."""


class GeometryValidationError(SumerCalcError):
    """Raised when polygon, polyline, or station geometry is invalid or self-intersecting."""


class CoordinateSystemError(SumerCalcError):
    """Raised when geographic coordinates are misused as planar Cartesian coordinates or CRS is invalid."""


class ToleranceViolationError(SumerCalcError):
    """Raised when calibration or verification error exceeds project tolerance."""


class TrackingInvalidError(SumerCalcError):
    """Raised when a sensor/AR measurement is attempted while tracking is lost or invalid."""
