package com.kinly.backend.location;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ServerApproximationTransformTest {
    @Test
    void equatorAndRepeatedReadsProduceStableFiniteCell() {
        var first = ServerApproximationTransform.transform(0, 0, 5);
        var second = ServerApproximationTransform.transform(0, 0, 5);
        assertEquals(first, second);
        assertEquals(0.0, first.latitude(), 0.01);
        assertEquals(0.0, first.longitude(), 0.01);
        assertTrue(first.uncertaintyMeters() >= 712);
    }

    @Test
    void southernHighLatitudeAndAntimeridianRemainNormalized() {
        var result = ServerApproximationTransform.transform(-33.9249, 179.9999, 20);
        assertTrue(result.latitude() >= -85.05112878 && result.latitude() <= 85.05112878);
        assertTrue(result.longitude() >= -180 && result.longitude() <= 180);
        assertEquals(1, result.algorithmVersion());
    }

    @Test
    void sourceAccuracyIsAddedToDisclosureBound() {
        var result = ServerApproximationTransform.transform(51.5, -0.12, 1_500);
        assertEquals(2_208, result.uncertaintyMeters());
    }

    @Test
    void rejectsInvalidAndUnsafeCoordinates() {
        assertThrows(IllegalArgumentException.class, () -> ServerApproximationTransform.transform(Double.NaN, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> ServerApproximationTransform.transform(86, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> ServerApproximationTransform.transform(0, 181, 1));
        assertThrows(IllegalArgumentException.class, () -> ServerApproximationTransform.transform(0, 0, -1));
    }
}
