package com.clinai.anomaly;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class AnomalyDetectionEngineTest {
    private final AnomalyDetectionEngine engine = new AnomalyDetectionEngine();

    @Test void detectsOutlierAgainstParticipantBaseline() {
        var result = engine.evaluate(List.of(10d, 10d, 11d, 10d, 9d, 10d), 30d, 5, 3.5);
        assertTrue(result.anomaly());
        assertEquals("POTENTIAL_ANOMALY", result.status());
    }

    @Test void acceptsValueConsistentWithBaseline() {
        var result = engine.evaluate(List.of(10d, 10d, 11d, 10d, 9d, 10d), 10.5d, 5, 3.5);
        assertFalse(result.anomaly());
        assertEquals("WITHIN_BASELINE", result.status());
    }

    @Test void requiresMinimumHistoricalSamples() {
        var result = engine.evaluate(List.of(10d, 11d, 12d), 30d, 5, 3.5);
        assertEquals("INSUFFICIENT_BASELINE", result.status());
        assertFalse(result.anomaly());
    }

    @Test void doesNotEvaluateMissingNumericValue() {
        var result = engine.evaluate(List.of(1d, 2d, 3d, 4d, 5d), null, 5, 3.5);
        assertEquals("NOT_EVALUATED", result.status());
    }

    @Test void handlesConstantBaseline() {
        var result = engine.evaluate(List.of(5d, 5d, 5d, 5d, 5d), 6d, 5, 3.5);
        assertTrue(result.anomaly());
    }
}
