package com.clinai.ecrf;

import com.clinai.security.StudyAccessService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/v1/studies/{studyId}/ecrf/amendments")
public class EcrfAmendmentController {
    private final JdbcTemplate jdbc;
    private final StudyAccessService access;
    private final PasswordEncoder passwordEncoder;
    private final ObjectMapper mapper;

    public EcrfAmendmentController(JdbcTemplate jdbc, StudyAccessService access,
            PasswordEncoder passwordEncoder, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.access = access;
        this.passwordEncoder = passwordEncoder;
        this.mapper = mapper;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> requestAmendment(@PathVariable UUID studyId,
            @Valid @RequestBody AmendmentRequest request, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "EDIT");
        Map<String, Object> original = findSubmission(studyId, request.submissionId());
        JsonNode formSchema = readJson(jdbc.queryForObject(
                "SELECT schema_json::text FROM ecrf_definitions WHERE id=? AND study_id=?",
                String.class, original.get("form_definition_id"), studyId));
        JsonNode proposed = request.proposedData();
        validateSubmission(formSchema, proposed);
        UUID actorId = currentUserId(auth.getName());
        verifyPassword(actorId, request.password());

        UUID amendmentId = jdbc.queryForObject("""
            INSERT INTO ecrf_amendments(study_id,original_submission_id,requested_data_json,
                reason,requested_by,status)
            VALUES (?,?,?::jsonb,?,?,'PENDING') RETURNING id
            """, UUID.class, studyId, request.submissionId(), writeJson(proposed),
                request.reason().trim(), actorId);

        sign(studyId, amendmentId, actorId, "AUTHORSHIP",
                "I authored and submitted this proposed correction: " + request.reason().trim(),
                request.password(), proposed);
        audit(studyId, actorId, "ECRF_AMENDMENT_REQUESTED", amendmentId,
                Map.of("submissionId", request.submissionId(), "reason", request.reason().trim()));
        return findAmendment(studyId, amendmentId);
    }

    @GetMapping
    public List<Map<String, Object>> listAmendments(@PathVariable UUID studyId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID submissionId, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "READ");
        if (status != null && !Set.of("PENDING", "APPROVED", "REJECTED").contains(status))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid amendment status");
        return jdbc.queryForList("""
            SELECT a.id,a.study_id,a.original_submission_id,a.replacement_submission_id,
                a.reason,a.status,a.requested_by,a.requested_at,a.decided_by,a.decided_at,
                a.decision_reason
            FROM ecrf_amendments a
            WHERE a.study_id=? AND (?::text IS NULL OR a.status=?)
              AND (?::uuid IS NULL OR a.original_submission_id=?)
            ORDER BY a.requested_at DESC
            """, studyId, status, status, submissionId, submissionId);
    }

    @GetMapping("/{amendmentId}")
    public Map<String, Object> getAmendment(@PathVariable UUID studyId,
            @PathVariable UUID amendmentId, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "READ");
        return findAmendment(studyId, amendmentId);
    }

    @PostMapping("/{amendmentId}/decision")
    @Transactional
    public Map<String, Object> decide(@PathVariable UUID studyId,
            @PathVariable UUID amendmentId, @Valid @RequestBody DecisionRequest request,
            Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "REVIEW");
        Map<String, Object> amendment = findAmendment(studyId, amendmentId);
        if (!"PENDING".equals(amendment.get("status")))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Amendment is no longer pending");

        UUID actorId = currentUserId(auth.getName());
        if (actorId.equals(amendment.get("requested_by")))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "The amendment requester cannot approve or reject their own amendment");
        verifyPassword(actorId, request.password());

        String decision = request.decision().toUpperCase(Locale.ROOT);
        if (!Set.of("APPROVE", "REJECT").contains(decision))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Decision must be APPROVE or REJECT");

        UUID replacementId = null;
        String signatureMeaning;
        if ("APPROVE".equals(decision)) {
            replacementId = applyApprovedAmendment(studyId, amendment);
            signatureMeaning = "REVIEW_APPROVAL";
        } else {
            signatureMeaning = "REVIEW_REJECTION";
        }

        String status = "APPROVE".equals(decision) ? "APPROVED" : "REJECTED";
        int changed = jdbc.update("""
            UPDATE ecrf_amendments SET status=?,replacement_submission_id=?,
                decided_by=?,decided_at=now(),decision_reason=?
            WHERE id=? AND study_id=? AND status='PENDING'
            """, status, replacementId, actorId, request.reason().trim(), amendmentId, studyId);
        if (changed != 1) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Amendment was already decided");

        sign(studyId, amendmentId, actorId, signatureMeaning,
                ("APPROVE".equals(decision)
                        ? "I reviewed and approved the proposed eCRF correction. "
                        : "I reviewed and rejected the proposed eCRF correction. ")
                        + request.reason().trim(),
                request.password(), Map.of("decision", status, "reason", request.reason().trim(),
                        "replacementSubmissionId", replacementId == null ? "" : replacementId));
        audit(studyId, actorId, "ECRF_AMENDMENT_" + status, amendmentId,
                Map.of("replacementSubmissionId", replacementId == null ? "" : replacementId,
                        "reason", request.reason().trim()));
        return findAmendment(studyId, amendmentId);
    }

    @GetMapping("/{amendmentId}/signatures")
    public List<Map<String, Object>> signatures(@PathVariable UUID studyId,
            @PathVariable UUID amendmentId, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "READ");
        findAmendment(studyId, amendmentId);
        return jdbc.queryForList("""
            SELECT id,amendment_id,signed_by,signature_meaning,meaning_statement,
                signed_at,signed_payload_hash,authentication_method
            FROM electronic_signatures WHERE study_id=? AND amendment_id=?
            ORDER BY signed_at
            """, studyId, amendmentId);
    }

    private UUID applyApprovedAmendment(UUID studyId, Map<String, Object> amendment) {
        UUID originalId = (UUID) amendment.get("original_submission_id");
        Map<String, Object> original = findSubmission(studyId, originalId);
        JsonNode proposed = readJson(jdbc.queryForObject(
                "SELECT requested_data_json::text FROM ecrf_amendments WHERE id=?",
                String.class, amendment.get("id")));
        UUID formId = (UUID) original.get("form_definition_id");
        JsonNode schema = readJson(jdbc.queryForObject(
                "SELECT schema_json::text FROM ecrf_definitions WHERE id=? AND study_id=?",
                String.class, formId, studyId));
        validateSubmission(schema, proposed);

        int nextVersion = ((Number) original.get("version")).intValue() + 1;
        UUID replacementId = jdbc.queryForObject("""
            INSERT INTO ecrf_submissions(study_id,participant_id,visit_id,form_definition_id,
                submitted_by,submitted_at,data_json,version)
            VALUES (?,?,?,?,?,now(),?::jsonb,?) RETURNING id
            """, UUID.class, studyId, original.get("participant_id"), original.get("visit_id"),
                formId, amendment.get("requested_by"), writeJson(proposed), nextVersion);

        verifyVisit(studyId, (UUID) original.get("participant_id"), (UUID) original.get("visit_id"));
        supersedePriorObservations(studyId, originalId, replacementId);
        persistObservations(studyId, (UUID) original.get("participant_id"),
                (UUID) original.get("visit_id"), replacementId, schema, proposed);
        return replacementId;
    }

    private void supersedePriorObservations(UUID studyId, UUID originalId, UUID replacementId) {
        jdbc.update("""
            UPDATE clinical_observations SET superseded_at=now(),
                superseded_by_submission_id=?
            WHERE study_id=? AND source_submission_id=? AND superseded_at IS NULL
            """, replacementId, studyId, originalId);
    }

    private void persistObservations(UUID studyId, UUID participantId, UUID visitId,
                                     UUID submissionId, JsonNode schema, JsonNode data) {
        for (JsonNode field : schema.path("fields")) {
            String code = field.path("observationCode").asText(null);
            if (code == null || code.isBlank()) continue;
            JsonNode value = data.get(field.path("key").asText());
            if (value == null || value.isNull()) continue;
            boolean numericType = "NUMBER".equals(field.path("type").asText());
            jdbc.update("""
                INSERT INTO clinical_observations(study_id,participant_id,visit_id,source_submission_id,
                    observation_code,observation_name,value_numeric,value_text,unit,observed_at,
                    reference_range_low,reference_range_high)
                VALUES (?,?,?,?,?,?,?, ?,?,now(),?,?)
                """, studyId, participantId, visitId, submissionId, code,
                field.path("label").asText(code),
                numericType ? value.decimalValue() : null,
                numericType ? null : value.asText(), field.path("unit").asText(null),
                decimalOrNull(field.get("referenceRangeLow")),
                decimalOrNull(field.get("referenceRangeHigh")));
        }
    }

    private void validateSubmission(JsonNode schema, JsonNode data) {
        if (data == null || !data.isObject())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "proposedData must be an object");
        Set<String> allowed = new HashSet<>();
        for (JsonNode field : schema.path("fields")) {
            String key = field.path("key").asText();
            allowed.add(key);
            JsonNode value = data.get(key);
            if (field.path("required").asBoolean(false)
                    && (value == null || value.isNull()
                    || (value.isTextual() && value.asText().isBlank())))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Required field is missing: " + key);
            if (value == null || value.isNull()) continue;
            String type = field.path("type").asText();
            if ("TEXT".equals(type) && !value.isTextual()
                    || "NUMBER".equals(type) && !value.isNumber())
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid type for field: " + key);
            if ("NUMBER".equals(type)) {
                BigDecimal number = value.decimalValue();
                BigDecimal low = decimalOrNull(field.get("referenceRangeLow"));
                BigDecimal high = decimalOrNull(field.get("referenceRangeHigh"));
                if (low != null && number.compareTo(low) < 0
                        || high != null && number.compareTo(high) > 0)
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            key + " is outside the configured form range");
            }
        }
        data.fieldNames().forEachRemaining(key -> {
            if (!allowed.contains(key))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown form field: " + key);
        });
    }

    private Map<String, Object> findSubmission(UUID studyId, UUID submissionId) {
        try {
            return jdbc.queryForMap("""
                SELECT id,study_id,participant_id,visit_id,form_definition_id,
                    submitted_by,submitted_at,data_json,version,created_at
                FROM ecrf_submissions WHERE id=? AND study_id=?
                """, submissionId, studyId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Submission not found");
        }
    }

    private Map<String, Object> findAmendment(UUID studyId, UUID id) {
        try {
            return jdbc.queryForMap("""
                SELECT id,study_id,original_submission_id,replacement_submission_id,
                    requested_data_json,reason,status,requested_by,requested_at,
                    decided_by,decided_at,decision_reason
                FROM ecrf_amendments WHERE id=? AND study_id=?
                """, id, studyId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Amendment not found");
        }
    }

    private UUID currentUserId(String email) {
        try {
            return jdbc.queryForObject("""
                SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true
                """, UUID.class, email);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Active user not found");
        }
    }

    private void verifyPassword(UUID userId, String password) {
        String hash = jdbc.queryForObject(
                "SELECT password_hash FROM app_users WHERE id=? AND is_active=true",
                String.class, userId);
        if (!passwordEncoder.matches(password, hash))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Password re-authentication failed");
    }

    private void sign(UUID studyId, UUID amendmentId, UUID userId, String meaning,
                      String statement, String password, Object payload) {
        // Re-check at the point of signature creation; never persist the supplied password.
        verifyPassword(userId, password);
        jdbc.update("""
            INSERT INTO electronic_signatures(study_id,amendment_id,signed_by,
                signature_meaning,meaning_statement,signed_at,signed_payload_hash)
            VALUES (?,?,?,?,?,now(),?)
            """, studyId, amendmentId, userId, meaning, statement, sha256(writeJson(payload)));
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to hash signature payload", ex);
        }
    }

    private void verifyVisit(UUID studyId, UUID participantId, UUID visitId) {
        Integer count = jdbc.queryForObject("""
            SELECT count(*) FROM participant_visits
            WHERE id=? AND study_id=? AND participant_id=?
            """, Integer.class, visitId, studyId, participantId);
        if (count == null || count != 1)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Visit does not belong to the participant and study");
    }

    private JsonNode readJson(String json) {
        try { return mapper.readTree(json); }
        catch (Exception ex) { throw new IllegalStateException("Stored JSON is invalid", ex); }
    }

    private BigDecimal decimalOrNull(JsonNode node) {
        return node == null || node.isNull() ? null : node.decimalValue();
    }

    private String writeJson(Object value) {
        try { return mapper.writeValueAsString(value); }
        catch (Exception ex) { throw new IllegalArgumentException("Could not serialize JSON", ex); }
    }

    private void audit(UUID studyId, UUID actorId, String action, UUID amendmentId, Object details) {
        jdbc.update("""
            INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,
                after_json,occurred_at)
            VALUES (?,?,?,'ECRF_AMENDMENT',?,?::jsonb,now())
            """, studyId, actorId, action, amendmentId, writeJson(details));
    }

    public record AmendmentRequest(@NotNull UUID submissionId,
            @NotNull JsonNode proposedData, @NotBlank @Size(max=2000) String reason,
            @NotBlank String password) {}
    public record DecisionRequest(@NotBlank String decision,
            @NotBlank @Size(max=2000) String reason, @NotBlank String password) {}
}
