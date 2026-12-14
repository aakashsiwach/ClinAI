package com.clinai.ecrf;

import com.clinai.security.StudyAccessService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

/**
 * Study-scoped eCRF form definition and immutable submission API.
 * Use synthetic data only; this is not a validated electronic-record system.
 */
@RestController
@RequestMapping("/api/v1/studies/{studyId}/ecrf")
public class EcrfController {
    private final JdbcTemplate jdbc;
    private final StudyAccessService access;
    private final ObjectMapper mapper;

    public EcrfController(JdbcTemplate jdbc, StudyAccessService access, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.access = access;
        this.mapper = mapper;
    }

    @PostMapping("/forms")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> createForm(@PathVariable UUID studyId,
            @Valid @RequestBody FormRequest request, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "EDIT");
        validateFormSchema(request.schema());
        String schemaJson = writeJson(request.schema());
        try {
            Map<String, Object> form = jdbc.queryForMap("""
                INSERT INTO ecrf_definitions(study_id,form_code,name,version,schema_json,is_active)
                VALUES (?,?,?,COALESCE((SELECT MAX(version)+1 FROM ecrf_definitions
                    WHERE study_id=? AND form_code=?),1),?::jsonb,true)
                RETURNING id,study_id,form_code,name,version,schema_json,is_active,created_at
                """, studyId, request.formCode(), request.name(), studyId, request.formCode(), schemaJson);
            audit(studyId, auth.getName(), "ECRF_FORM_CREATED", "ECRF_DEFINITION",
                    (UUID) form.get("id"), null, form);
            return form;
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Form version already exists");
        }
    }

    @GetMapping("/forms")
    public List<Map<String, Object>> listForms(@PathVariable UUID studyId, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "READ");
        return jdbc.queryForList("""
            SELECT id,study_id,form_code,name,version,schema_json,is_active,created_at
            FROM ecrf_definitions WHERE study_id=? ORDER BY form_code,version DESC
            """, studyId);
    }

    @GetMapping("/forms/{formId}")
    public Map<String, Object> getForm(@PathVariable UUID studyId, @PathVariable UUID formId,
                                       Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "READ");
        return findForm(studyId, formId);
    }

    @PatchMapping("/forms/{formId}/activation")
    @Transactional
    public Map<String, Object> setFormActivation(@PathVariable UUID studyId,
            @PathVariable UUID formId, @Valid @RequestBody ActivationRequest request,
            Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "EDIT");
        Map<String, Object> before = findForm(studyId, formId);
        Map<String, Object> after = jdbc.queryForMap("""
            UPDATE ecrf_definitions SET is_active=?
            WHERE id=? AND study_id=?
            RETURNING id,study_id,form_code,name,version,schema_json,is_active,created_at
            """, request.active(), formId, studyId);
        audit(studyId, auth.getName(), "ECRF_FORM_ACTIVATION_CHANGED", "ECRF_DEFINITION",
                formId, before, after);
        return after;
    }

    @PostMapping("/submissions")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> submit(@PathVariable UUID studyId,
            @Valid @RequestBody SubmissionRequest request, Authentication auth) {
        requireParticipantSiteAccess(studyId, request.participantId(), auth.getName(), "EDIT");
        Map<String, Object> form = findForm(studyId, request.formDefinitionId());
        if (!Boolean.TRUE.equals(form.get("is_active"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Form is inactive");
        }
        verifyVisit(studyId, request.participantId(), request.visitId());
        JsonNode data = request.data();
        JsonNode schema = toJsonNode(form.get("schema_json"));
        validateSubmission(schema, data);

        UUID userId = jdbc.queryForObject(
                "SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",
                UUID.class, auth.getName());
        UUID submissionId = jdbc.queryForObject("""
            INSERT INTO ecrf_submissions(study_id,participant_id,visit_id,form_definition_id,
                submitted_by,submitted_at,data_json,version)
            VALUES (?,?,?,?,?,now(),?::jsonb,1) RETURNING id
            """, UUID.class, studyId, request.participantId(), request.visitId(),
                request.formDefinitionId(), userId, writeJson(data));

        int observations = persistObservations(studyId, request, submissionId, schema, data);
        Map<String, Object> result = jdbc.queryForMap("""
            SELECT id,study_id,participant_id,visit_id,form_definition_id,submitted_by,
                submitted_at,data_json,version,created_at
            FROM ecrf_submissions WHERE id=? AND study_id=?
            """, submissionId, studyId);
        audit(studyId, auth.getName(), "ECRF_SUBMITTED", "ECRF_SUBMISSION",
                submissionId, null, Map.of("participantId", request.participantId(),
                        "visitId", request.visitId(), "formDefinitionId", request.formDefinitionId(),
                        "observationCount", observations));
        result.put("createdObservationCount", observations);
        return result;
    }

    @GetMapping("/submissions")
    public List<Map<String, Object>> listSubmissions(@PathVariable UUID studyId,
            @RequestParam(required = false) UUID participantId,
            @RequestParam(required = false) UUID visitId, Authentication auth) {
        if(participantId!=null){requireParticipantSiteAccess(studyId,participantId,auth.getName(),"READ");}else if(visitId!=null){UUID participantIdForVisit=jdbc.query("SELECT participant_id FROM participant_visits WHERE id=? AND study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,visitId,studyId);if(participantIdForVisit==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Visit not found");requireParticipantSiteAccess(studyId,participantIdForVisit,auth.getName(),"READ");}else{access.requireAccess(studyId,auth.getName(),"READ");}
        return jdbc.queryForList("""
            SELECT id,study_id,participant_id,visit_id,form_definition_id,submitted_by,
                submitted_at,version,created_at
            FROM ecrf_submissions
            WHERE study_id=? AND (?::uuid IS NULL OR participant_id=?)
              AND (?::uuid IS NULL OR visit_id=?)
            ORDER BY submitted_at DESC NULLS LAST,created_at DESC
            """, studyId, participantId, participantId, visitId, visitId);
    }

    @GetMapping("/submissions/{submissionId}")
    public Map<String, Object> getSubmission(@PathVariable UUID studyId,
            @PathVariable UUID submissionId, Authentication auth) {
        Map<String,Object> submission;
        try {
            submission = jdbc.queryForMap("""
                SELECT id,study_id,participant_id,visit_id,form_definition_id,submitted_by,
                    submitted_at,data_json,version,created_at
                FROM ecrf_submissions WHERE id=? AND study_id=?
                """, submissionId, studyId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Submission not found");
        }
        requireParticipantSiteAccess(studyId, (UUID) submission.get("participant_id"), auth.getName(), "READ");
        return submission;
    }

    private void requireParticipantSiteAccess(UUID studyId, UUID participantId, String email, String level) {
        UUID siteId = jdbc.query("SELECT site_id FROM participants WHERE id=? AND study_id=?",
                rs -> rs.next() ? rs.getObject(1, UUID.class) : null, participantId, studyId);
        if (siteId == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Participant not found");
        access.requireSiteAccess(studyId, siteId, email, level);
    }

    private int persistObservations(UUID studyId, SubmissionRequest request, UUID submissionId,
                                    JsonNode schema, JsonNode data) {
        int count = 0;
        for (JsonNode field : schema.path("fields")) {
            String code = field.path("observationCode").asText(null);
            if (code == null || code.isBlank()) continue;
            JsonNode value = data.get(field.path("key").asText());
            if (value == null || value.isNull()) continue;
            String type = field.path("type").asText();
            BigDecimal numeric = "NUMBER".equals(type) ? value.decimalValue() : null;
            String text = "TEXT".equals(type) ? value.asText() : null;
            BigDecimal low = decimalOrNull(field.get("referenceRangeLow"));
            BigDecimal high = decimalOrNull(field.get("referenceRangeHigh"));
            jdbc.update("""
                INSERT INTO clinical_observations(study_id,participant_id,visit_id,source_submission_id,
                    observation_code,observation_name,value_numeric,value_text,unit,observed_at,
                    reference_range_low,reference_range_high)
                VALUES (?,?,?,?,?,?,?,?,?,now(),?,?)
                """, studyId, request.participantId(), request.visitId(), submissionId,
                    code, field.path("label").asText(code), numeric, text,
                    field.path("unit").asText(null), low, high);
            count++;
        }
        return count;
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

    private Map<String, Object> findForm(UUID studyId, UUID formId) {
        try {
            return jdbc.queryForMap("""
                SELECT id,study_id,form_code,name,version,schema_json,is_active,created_at
                FROM ecrf_definitions WHERE id=? AND study_id=?
                """, formId, studyId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Form not found");
        }
    }

    private void validateFormSchema(JsonNode schema) {
        if (schema == null || !schema.isObject() || !schema.path("fields").isArray()
                || schema.path("fields").isEmpty() || schema.path("fields").size() > 200)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "schema.fields must contain between 1 and 200 fields");
        Set<String> keys = new HashSet<>();
        Set<String> codes = new HashSet<>();
        for (JsonNode field : schema.path("fields")) {
            String key = field.path("key").asText("");
            String type = field.path("type").asText("");
            String label = field.path("label").asText("");
            if (!key.matches("[A-Za-z][A-Za-z0-9_]{0,63}") || label.isBlank()
                    || !Set.of("TEXT", "NUMBER").contains(type) || !keys.add(key))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Each field needs a unique key, label and supported TEXT/NUMBER type");
            if (field.hasNonNull("observationCode")) {
                String code = field.path("observationCode").asText();
                if (code.isBlank() || !codes.add(code))
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Observation codes must be non-empty and unique within a form");
            }
            BigDecimal low = decimalOrNull(field.get("referenceRangeLow"));
            BigDecimal high = decimalOrNull(field.get("referenceRangeHigh"));
            if (low != null && high != null && low.compareTo(high) > 0)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "referenceRangeLow must not exceed referenceRangeHigh");
        }
    }

    private void validateSubmission(JsonNode schema, JsonNode data) {
        if (data == null || !data.isObject())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "data must be a JSON object");
        Set<String> allowed = new HashSet<>();
        for (JsonNode field : schema.path("fields")) {
            String key = field.path("key").asText();
            allowed.add(key);
            JsonNode value = data.get(key);
            if (field.path("required").asBoolean(false)
                    && (value == null || value.isNull()
                    || (value.isTextual() && value.asText().isBlank())))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Required field is missing: " + key);
            if (value == null || value.isNull()) continue;
            String type = field.path("type").asText();
            if ("TEXT".equals(type) && !value.isTextual())
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, key + " must be text");
            if ("NUMBER".equals(type) && !value.isNumber())
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, key + " must be numeric");
            if ("NUMBER".equals(type)) {
                BigDecimal number = value.decimalValue();
                BigDecimal low = decimalOrNull(field.get("referenceRangeLow"));
                BigDecimal high = decimalOrNull(field.get("referenceRangeHigh"));
                if (low != null && number.compareTo(low) < 0
                        || high != null && number.compareTo(high) > 0)
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            key + " is outside the form's configured reference range");
            }
        }
        data.fieldNames().forEachRemaining(key -> {
            if (!allowed.contains(key))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Unknown form field: " + key);
        });
    }

    private JsonNode toJsonNode(Object value) {
        if (value instanceof JsonNode node) return node;
        try { return mapper.readTree(value.toString()); }
        catch (Exception ex) { throw new IllegalStateException("Stored form schema is invalid JSON", ex); }
    }

    private BigDecimal decimalOrNull(JsonNode node) {
        return node == null || node.isNull() ? null : node.decimalValue();
    }

    private String writeJson(Object value) {
        try { return mapper.writeValueAsString(value); }
        catch (Exception ex) { throw new IllegalArgumentException("Invalid JSON payload", ex); }
    }

    private void audit(UUID studyId, String email, String action, String entityType,
                       UUID entityId, Object before, Object after) {
        jdbc.update("""
            INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,
                before_json,after_json,occurred_at)
            VALUES (?,(SELECT id FROM app_users WHERE lower(email)=lower(?)),?,?,?,
                ?::jsonb,?::jsonb,now())
            """, studyId, email, action, entityType, entityId,
                before == null ? null : writeJson(before),
                after == null ? null : writeJson(after));
    }

    public record FormRequest(@NotBlank @Size(max = 80) String formCode,
                              @NotBlank @Size(max = 160) String name,
                              @NotNull JsonNode schema) {}
    public record ActivationRequest(boolean active) {}
    public record SubmissionRequest(@NotNull UUID participantId, @NotNull UUID visitId,
                                    @NotNull UUID formDefinitionId, @NotNull JsonNode data) {}
}
