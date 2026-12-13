package com.clinai.anomaly;

import org.springframework.stereotype.Component;
import java.util.*;

@Component
public class AnomalyDetectionEngine {
    public Evaluation evaluate(List<Double> historicalValues, Double candidate, int minimumSamples, double threshold) {
        if (candidate == null) return new Evaluation(false, "NOT_EVALUATED", null, null,
                "Observation has no numeric value.");
        List<Double> values = historicalValues == null ? List.of() :
                historicalValues.stream().filter(Objects::nonNull).toList();
        if (values.size() < minimumSamples) return new Evaluation(false, "INSUFFICIENT_BASELINE", null, null,
                "Not enough historical observations to establish a participant-specific baseline.");
        double median = median(values);
        List<Double> deviations = values.stream().map(v -> Math.abs(v - median)).toList();
        double mad = median(deviations);
        if (mad == 0.0) {
            double min = values.stream().mapToDouble(Double::doubleValue).min().orElse(median);
            double max = values.stream().mapToDouble(Double::doubleValue).max().orElse(median);
            boolean outside = candidate < min || candidate > max;
            return new Evaluation(outside, outside ? "POTENTIAL_ANOMALY" : "WITHIN_BASELINE",
                    median, null, outside ? "Candidate is outside the historical observed range." :
                    "Candidate is within the historical observed range.");
        }
        double robustZ = 0.6745 * (candidate - median) / mad;
        boolean anomalous = Math.abs(robustZ) >= threshold;
        return new Evaluation(anomalous, anomalous ? "POTENTIAL_ANOMALY" : "WITHIN_BASELINE",
                median, robustZ, anomalous ? "Candidate deviates from the participant-specific historical baseline." :
                "Candidate is consistent with the participant-specific historical baseline.");
    }

    private double median(List<Double> input) {
        double[] sorted = input.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        int middle = sorted.length / 2;
        return sorted.length % 2 == 0 ? (sorted[middle - 1] + sorted[middle]) / 2.0 : sorted[middle];
    }

    public record Evaluation(boolean anomaly, String status, Double baselineMedian,
                             Double robustZScore, String explanation) {}
}
