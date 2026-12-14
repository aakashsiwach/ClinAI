package com.clinai.query;

import com.clinai.security.StudyAccessService;
import jakarta.validation.Valid;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@RestController
@Transactional
@RequestMapping("/api/v1/studies/{studyId}/queries")
public class DataQueryController {
    private static final Set<String> SEVERITIES = Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL");
    private final JdbcTemplate jdbc;
    private final StudyAccessService access;

    public DataQueryController(JdbcTemplate jdbc, StudyAccessService access) {
        this.jdbc = jdbc;
        this.access = access;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@PathVariable UUID studyId,
            @Valid @RequestBody DataQueryRequest request, Authentication auth) {
        requireParticipantSiteAccess(studyId, request.participantId(), auth.getName(), "EDIT");
        validateSeverity(request.severity());
        requireParticipant(studyId, request.participantId());
        if (request.visitId() != null) requireVisit(studyId, request.participantId(), request.visitId());
        if (request.validationResultId() != null) requireValidationResult(studyId, request.participantId(), request.validationResultId());
        if (request.assignedTo() != null) requireActiveUser(request.assignedTo());

        Map<String,Object> created = jdbc.queryForMap("""
            INSERT INTO data_queries
              (study_id, participant_id, visit_id, validation_result_id, title, description,
               severity, status, raised_by, assigned_to)
            VALUES (?, ?, ?, ?, ?, ?, CAST(? AS query_severity), 'OPEN',
              (SELECT id FROM app_users WHERE lower(email)=lower(?)), ?)
            RETURNING id, study_id, participant_id, visit_id, validation_result_id, title,
              description, severity, status, raised_by, assigned_to, response_text,
              resolved_by, resolved_at, created_at, updated_at
            """, studyId, request.participantId(), request.visitId(), request.validationResultId(),
                request.title(), request.description(), request.severity(), auth.getName(), request.assignedTo());
        audit(studyId, auth.getName(), "QUERY_CREATED", (UUID) created.get("id"), Map.of(), created, "Data query created");
        return created;
    }

    @PostMapping("/from-validation/{validationResultId}")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createFromValidation(@PathVariable UUID studyId,
            @PathVariable UUID validationResultId, Authentication auth) {
        Map<String, Object> result = requireValidationResult(studyId, null, validationResultId);
        requireParticipantSiteAccess(studyId, (UUID) result.get("participant_id"), auth.getName(), "EDIT");
        if (!"FLAGGED".equals(String.valueOf(result.get("status")))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only FLAGGED validation results can create a data query");
        }
        List<Map<String,Object>> existing = jdbc.queryForList(
            "SELECT id, study_id, participant_id, visit_id, validation_result_id, title, description, severity, status, raised_by, assigned_to, response_text, resolved_by, resolved_at, created_at, updated_at FROM data_queries WHERE validation_result_id=? AND study_id=? AND status IN ('OPEN','ANSWERED') ORDER BY created_at DESC LIMIT 1",
            validationResultId, studyId);
        if (!existing.isEmpty()) return existing.get(0);

        String title = "Validation finding: " + validationResultId;
        String description = String.valueOf(result.get("finding"));
        String severity = String.valueOf(result.get("severity"));
        if (!SEVERITIES.contains(severity)) severity = "MEDIUM";
        Map<String,Object> created = jdbc.queryForMap("""
            INSERT INTO data_queries(study_id, participant_id, visit_id, validation_result_id,
              title, description, severity, status, raised_by)
            VALUES (?, ?, ?, ?, ?, ?, CAST(? AS query_severity), 'OPEN',
              (SELECT id FROM app_users WHERE lower(email)=lower(?)))
            RETURNING id, study_id, participant_id, visit_id, validation_result_id, title,
              description, severity, status, raised_by, assigned_to, response_text,
              resolved_by, resolved_at, created_at, updated_at
            """, studyId, result.get("participant_id"), result.get("visit_id"), validationResultId,
                title, description, severity, auth.getName());
        audit(studyId, auth.getName(), "QUERY_CREATED_FROM_VALIDATION", (UUID) created.get("id"), Map.of(), created, "Created from flagged validation result");
        return created;
    }

    @GetMapping
    public List<Map<String,Object>> list(@PathVariable UUID studyId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String severity,
            @RequestParam(required = false) UUID siteId,
            Authentication auth) {
        if(siteId==null){access.requireAccess(studyId,auth.getName(),"READ");}else{access.requireSiteAccess(studyId,siteId,auth.getName(),"READ");}
        if (status != null && !Set.of("OPEN","ANSWERED","RESOLVED","CLOSED").contains(status))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid query status");
        if (severity != null) validateSeverity(severity);
        StringBuilder sql = new StringBuilder("""
            SELECT q.id, q.study_id, q.participant_id, q.visit_id, q.validation_result_id, q.title,
              q.description, q.severity, q.status, q.raised_by, q.assigned_to, q.response_text,
              q.resolved_by, q.resolved_at, q.created_at, q.updated_at
            FROM data_queries q JOIN participants p ON p.id=q.participant_id AND p.study_id=q.study_id
            WHERE q.study_id=? AND (?::uuid IS NULL OR p.site_id=?)
            """);
        List<Object> args = new ArrayList<>();
        args.add(studyId);
        args.add(siteId); args.add(siteId);
        if (status != null) { sql.append(" AND q.status=CAST(? AS query_status)"); args.add(status); }
        if (severity != null) { sql.append(" AND q.severity=CAST(? AS query_severity)"); args.add(severity); }
        sql.append(" ORDER BY CASE q.severity WHEN 'CRITICAL' THEN 1 WHEN 'HIGH' THEN 2 WHEN 'MEDIUM' THEN 3 ELSE 4 END, q.created_at DESC");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    @GetMapping("/{queryId}")
    public Map<String,Object> get(@PathVariable UUID studyId, @PathVariable UUID queryId, Authentication auth) {
        requireQuerySiteAccess(studyId,queryId,auth.getName(),"READ");
        return findQuery(studyId, queryId);
    }

    @PatchMapping("/{queryId}/assign")
    public Map<String,Object> assign(@PathVariable UUID studyId, @PathVariable UUID queryId,
            @RequestBody Map<String, UUID> body, Authentication auth) {
        requireQuerySiteAccess(studyId,queryId,auth.getName(),"REVIEW");
        UUID assignee = body.get("assignedTo");
        if (assignee == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "assignedTo is required");
        requireActiveUser(assignee);
        Map<String,Object> before = findQuery(studyId, queryId);
        if ("RESOLVED".equals(String.valueOf(before.get("status"))) || "CLOSED".equals(String.valueOf(before.get("status"))))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Resolved or closed queries cannot be reassigned");
        jdbc.update("UPDATE data_queries SET assigned_to=?, updated_at=now() WHERE id=? AND study_id=?", assignee, queryId, studyId);
        audit(studyId, auth.getName(), "QUERY_ASSIGNED", queryId, before, findQuery(studyId, queryId), "Assignee updated");
        return findQuery(studyId, queryId);
    }

    @PostMapping("/{queryId}/respond")
    public Map<String,Object> respond(@PathVariable UUID studyId, @PathVariable UUID queryId,
            @Valid @RequestBody QueryResponseRequest request, Authentication auth) {
        requireQuerySiteAccess(studyId,queryId,auth.getName(),"EDIT");
        Map<String,Object> before = findQuery(studyId, queryId);
        String status = String.valueOf(before.get("status"));
        if (!"OPEN".equals(status) && !"ANSWERED".equals(status))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only open or answered queries can receive an investigator response");
        jdbc.update("""
            UPDATE data_queries SET response_text=?, status='ANSWERED', updated_at=now()
            WHERE id=? AND study_id=?
            """, request.responseText(), queryId, studyId);
        Map<String,Object> after = findQuery(studyId, queryId);
        audit(studyId, auth.getName(), "QUERY_ANSWERED", queryId, before, after, "Investigator response submitted");
        return after;
    }

    @PostMapping("/{queryId}/resolve")
    public Map<String,Object> resolve(@PathVariable UUID studyId, @PathVariable UUID queryId,
            @Valid @RequestBody QueryDecisionRequest request, Authentication auth) {
        requireQuerySiteAccess(studyId,queryId,auth.getName(),"REVIEW");
        Map<String,Object> before = findQuery(studyId, queryId);
        if (!"ANSWERED".equals(String.valueOf(before.get("status"))))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only answered queries can be resolved");
        jdbc.update("""
            UPDATE data_queries SET status='RESOLVED', resolved_by=(SELECT id FROM app_users WHERE lower(email)=lower(?)),
              resolved_at=now(), updated_at=now()
            WHERE id=? AND study_id=?
            """, auth.getName(), queryId, studyId);
        Map<String,Object> after = findQuery(studyId, queryId);
        audit(studyId, auth.getName(), "QUERY_RESOLVED", queryId, before, after, request.reason());
        return after;
    }

    @PostMapping("/{queryId}/reopen")
    public Map<String,Object> reopen(@PathVariable UUID studyId, @PathVariable UUID queryId,
            @Valid @RequestBody QueryDecisionRequest request, Authentication auth) {
        requireQuerySiteAccess(studyId,queryId,auth.getName(),"REVIEW");
        Map<String,Object> before = findQuery(studyId, queryId);
        if (!"RESOLVED".equals(String.valueOf(before.get("status"))))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only resolved queries can be reopened");
        jdbc.update("""
            UPDATE data_queries SET status='OPEN', resolved_by=NULL, resolved_at=NULL,
              response_text=NULL, updated_at=now() WHERE id=? AND study_id=?
            """, queryId, studyId);
        Map<String,Object> after = findQuery(studyId, queryId);
        audit(studyId, auth.getName(), "QUERY_REOPENED", queryId, before, after, request.reason());
        return after;
    }

    private void requireQuerySiteAccess(UUID studyId,UUID queryId,String email,String level) {
        UUID participantId=jdbc.query("SELECT participant_id FROM data_queries WHERE id=? AND study_id=?",
                rs->rs.next()?rs.getObject(1,UUID.class):null,queryId,studyId);
        if(participantId==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Data query not found");
        requireParticipantSiteAccess(studyId,participantId,email,level);
    }

    private void requireParticipantSiteAccess(UUID studyId,UUID participantId,String email,String level) {
        UUID siteId=jdbc.query("SELECT site_id FROM participants WHERE id=? AND study_id=?",
                rs->rs.next()?rs.getObject(1,UUID.class):null,participantId,studyId);
        if(siteId==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Participant not found");
        access.requireSiteAccess(studyId,siteId,email,level);
    }

    private Map<String,Object> findQuery(UUID studyId, UUID queryId) {
        try {
            return jdbc.queryForMap("""
                SELECT id, study_id, participant_id, visit_id, validation_result_id, title,
                  description, severity, status, raised_by, assigned_to, response_text,
                  resolved_by, resolved_at, created_at, updated_at
                FROM data_queries WHERE id=? AND study_id=?
                """, queryId, studyId);
        } catch (EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Data query not found");
        }
    }

    private Map<String,Object> requireValidationResult(UUID studyId, UUID participantId, UUID resultId) {
        try {
            Map<String,Object> row = jdbc.queryForMap("""
                SELECT vr.id, vr.study_id, vr.participant_id, vr.visit_id, vr.status, vr.finding,
                       vr.rule_id, r.severity
                FROM validation_results vr JOIN validation_rules r ON r.id=vr.rule_id AND r.study_id=vr.study_id
                WHERE vr.id=? AND vr.study_id=?
                """, resultId, studyId);
            if (participantId != null && !participantId.equals(row.get("participant_id")))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Validation result belongs to a different participant");
            return row;
        } catch (EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Validation result not found");
        }
    }

    private boolean exists(String sql, Object... args) {
        return Boolean.TRUE.equals(jdbc.query(sql,
                (org.springframework.jdbc.core.ResultSetExtractor<Boolean>) rs -> rs.next(), args));
    }

    private void requireParticipant(UUID studyId, UUID participantId) {
        if (!exists("SELECT 1 FROM participants WHERE id=? AND study_id=?", participantId, studyId))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Participant does not belong to this study");
    }

    private void requireVisit(UUID studyId, UUID participantId, UUID visitId) {
        if (!exists("SELECT 1 FROM participant_visits WHERE id=? AND study_id=? AND participant_id=?",
                visitId, studyId, participantId))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Visit does not belong to this participant and study");
    }

    private void requireActiveUser(UUID userId) {
        if (!exists("SELECT 1 FROM app_users WHERE id=? AND is_active=true", userId))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Assignee does not exist or is inactive");
    }

    private void validateSeverity(String severity) {
        if (!SEVERITIES.contains(severity))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Severity must be LOW, MEDIUM, HIGH or CRITICAL");
    }

    private void audit(UUID studyId, String email, String action, UUID queryId,
                       Map<String,Object> before, Map<String,Object> after, String reason) {
        jdbc.update("""
            INSERT INTO audit_logs(study_id, actor_user_id, action, entity_type, entity_id,
                                   before_json, after_json, reason)
            VALUES (?, (SELECT id FROM app_users WHERE lower(email)=lower(?)), ?,
                    'DATA_QUERY', ?, ?::jsonb, ?::jsonb, ?)
            """, studyId, email, action, queryId, toJson(before), toJson(after), reason);
    }

    private String toJson(Map<String,Object> value) {
        try { return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(value); }
        catch (Exception ex) { throw new IllegalStateException("Could not serialize audit record", ex); }
    }
}
