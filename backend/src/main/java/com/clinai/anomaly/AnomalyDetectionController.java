package com.clinai.anomaly;

import com.clinai.security.StudyAccessService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

@RestController
@RequestMapping("/api/v1/studies/{studyId}/anomaly-detection")
public class AnomalyDetectionController {
    private static final int MINIMUM_BASELINE_SAMPLES = 5;
    private static final double ROBUST_Z_THRESHOLD = 3.5;

    private final JdbcTemplate jdbc;
    private final StudyAccessService access;
    private final AnomalyDetectionEngine engine;
    private final ObjectMapper mapper;

    public AnomalyDetectionController(JdbcTemplate jdbc, StudyAccessService access,
                                      AnomalyDetectionEngine engine, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.access = access;
        this.engine = engine;
        this.mapper = mapper;
    }

    @PostMapping("/observations/{observationId}/evaluate")
    public AnomalyResponse evaluate(@PathVariable UUID studyId, @PathVariable UUID observationId,
                                    Authentication authentication) {
        access.requireAccess(studyId, authentication.getName(), "REVIEW");
        Map<String, Object> candidate;
        try {
            candidate = jdbc.queryForMap("""
                SELECT id, participant_id, observation_code, observation_name, value_numeric, unit, created_at
                FROM clinical_observations WHERE id = ? AND study_id = ? AND superseded_at IS NULL
                """, observationId, studyId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Observation not found");
        }

        UUID participantId = (UUID) candidate.get("participant_id");
        String code = (String) candidate.get("observation_code");
        Number rawValue = (Number) candidate.get("value_numeric");
        Double value = rawValue == null ? null : rawValue.doubleValue();

        List<Double> baseline = jdbc.query("""
            SELECT value_numeric FROM clinical_observations
            WHERE study_id = ? AND participant_id = ? AND observation_code = ?
              AND id <> ? AND value_numeric IS NOT NULL AND superseded_at IS NULL
              AND created_at < ?
            ORDER BY observed_at DESC NULLS LAST, created_at DESC
            LIMIT 100
            """, (rs, row) -> rs.getDouble(1), studyId, participantId, code, observationId, candidate.get("created_at"));

        AnomalyDetectionEngine.Evaluation result = engine.evaluate(
                baseline, value, MINIMUM_BASELINE_SAMPLES, ROBUST_Z_THRESHOLD);

        Map<String, Object> output = new LinkedHashMap<>();
        output.put("observationId", observationId);
        output.put("observationCode", code);
        output.put("value", value);
        output.put("unit", candidate.get("unit"));
        output.put("baselineSamples", baseline.size());
        output.put("minimumBaselineSamples", MINIMUM_BASELINE_SAMPLES);
        output.put("threshold", ROBUST_Z_THRESHOLD);
        output.put("status", result.status());
        output.put("baselineMedian", result.baselineMedian());
        output.put("robustZScore", result.robustZScore());
        output.put("explanation", result.explanation());
        output.put("requiresHumanReview", result.anomaly());

        try {
            String json = mapper.writeValueAsString(output);
            jdbc.update("""
                INSERT INTO ai_review_logs
                  (study_id, actor_user_id, entity_type, entity_id, task_type,
                   provider, model_name, prompt_version, input_hash, output_json, confidence, human_decision)
                VALUES (?, (SELECT id FROM app_users WHERE lower(email)=lower(?)),
                        'CLINICAL_OBSERVATION', ?, 'STATISTICAL_ANOMALY_SCREEN',
                        'INTERNAL_STATISTICAL_ENGINE', 'MEDIAN_MAD_V1', 'v1', ?, ?::jsonb, NULL, 'PENDING')
                """, studyId, authentication.getName(), observationId,
                    sha256(studyId + "|" + participantId + "|" + code + "|" + value + "|" + baseline), json);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not persist anomaly review record", ex);
        }

        return new AnomalyResponse(observationId, code, value, baseline.size(), result.status(),
                result.baselineMedian(), result.robustZScore(), result.explanation(), result.anomaly());
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    public record AnomalyResponse(UUID observationId, String observationCode, Double value,
                                  int baselineSamples, String status, Double baselineMedian,
                                  Double robustZScore, String explanation, boolean requiresHumanReview) {}
}
