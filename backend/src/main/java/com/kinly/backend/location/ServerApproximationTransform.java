package com.kinly.backend.location;

/** Deterministic, server-owned approximation transform; not wired to an API in Feature 3A. */
public final class ServerApproximationTransform {
    public static final int ALGORITHM_VERSION = 1;
    public static final double GRID_METERS = 1_000.0;
    private static final double EARTH_RADIUS_METERS = 6_378_137.0;
    private static final double MAX_LATITUDE = 85.05112878;

    private ServerApproximationTransform() { }

    public static ApproximateLocation transform(double latitude, double longitude, double sourceAccuracyMeters) {
        if (!Double.isFinite(latitude) || !Double.isFinite(longitude)
                || !Double.isFinite(sourceAccuracyMeters) || sourceAccuracyMeters < 0
                || latitude < -MAX_LATITUDE || latitude > MAX_LATITUDE
                || longitude < -180 || longitude > 180) {
            throw new IllegalArgumentException("Invalid WGS84 approximation input");
        }
        double world = 2 * Math.PI * EARTH_RADIUS_METERS;
        double x = EARTH_RADIUS_METERS * Math.toRadians(longitude);
        double y = EARTH_RADIUS_METERS * Math.log(Math.tan(Math.PI / 4 + Math.toRadians(latitude) / 2));
        double quantizedX = Math.floor(x / GRID_METERS) * GRID_METERS + GRID_METERS / 2;
        double quantizedY = Math.floor(y / GRID_METERS) * GRID_METERS + GRID_METERS / 2;
        double wrappedX = quantizedX >= world / 2 ? quantizedX - world : quantizedX;
        double outputLongitude = Math.toDegrees(wrappedX / EARTH_RADIUS_METERS);
        double outputLatitude = Math.toDegrees(2 * Math.atan(Math.exp(quantizedY / EARTH_RADIUS_METERS)) - Math.PI / 2);
        double uncertainty = Math.ceil(sourceAccuracyMeters + GRID_METERS * Math.sqrt(2) / 2);
        return new ApproximateLocation(outputLatitude, outputLongitude, uncertainty, ALGORITHM_VERSION);
    }

    public record ApproximateLocation(double latitude, double longitude, double uncertaintyMeters, int algorithmVersion) { }
}
