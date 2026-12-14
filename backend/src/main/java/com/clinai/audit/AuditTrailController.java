package com.clinai.audit;

import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/v1/studies/{studyId}/audit-trail")
public class AuditTrailController {
    private final JdbcTemplate jdbc;
    private final StudyAccessService access;
    private final AuditCheckpointVerifier checkpointVerifier;

    public AuditTrailController(JdbcTemplate jdbc, StudyAccessService access, AuditCheckpointVerifier checkpointVerifier) {
        this.jdbc = jdbc;
        this.access = access;
        this.checkpointVerifier = checkpointVerifier;
    }

    @GetMapping
    public Map<String, Object> search(@PathVariable UUID studyId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) UUID entityId,
            @RequestParam(required = false) UUID actorUserId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(defaultValue = "0") int offset,
            Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "READ");
        validateRange(from, to);
        if (limit < 1 || limit > 500 || offset < 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "limit must be 1..500 and offset must be non-negative");

        StringBuilder sql = new StringBuilder("""
            SELECT a.id,a.study_id,a.actor_user_id,u.email AS actor_email,
                a.action,a.entity_type,a.entity_id,a.occurred_at,a.correlation_id,
                a.before_json,a.after_json,a.reason,a.chain_sequence,a.previous_hash,a.event_hash
            FROM audit_logs a LEFT JOIN app_users u ON u.id=a.actor_user_id
            WHERE a.study_id=?
            """);
        List<Object> args = new ArrayList<>();
        args.add(studyId);
        if (action != null && !action.isBlank()) { sql.append(" AND a.action=?"); args.add(action); }
        if (entityType != null && !entityType.isBlank()) { sql.append(" AND a.entity_type=?"); args.add(entityType); }
        if (entityId != null) { sql.append(" AND a.entity_id=?"); args.add(entityId); }
        if (actorUserId != null) { sql.append(" AND a.actor_user_id=?"); args.add(actorUserId); }
        if (from != null) { sql.append(" AND a.occurred_at>=?"); args.add(from); }
        if (to != null) { sql.append(" AND a.occurred_at<=?"); args.add(to); }
        sql.append(" ORDER BY a.chain_sequence DESC NULLS LAST,a.occurred_at DESC,a.id DESC LIMIT ? OFFSET ?");
        args.add(limit);
        args.add(offset);
        List<Map<String, Object>> events = jdbc.queryForList(sql.toString(), args.toArray());
        Long total = jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE study_id=?",
                Long.class, studyId);
        return Map.of("studyId", studyId, "totalStudyEvents", total == null ? 0 : total,
                "limit", limit, "offset", offset, "events", events);
    }

    @GetMapping("/verify")
    public Map<String, Object> verify(@PathVariable UUID studyId, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "REVIEW");
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT id,chain_sequence,previous_hash,event_hash,
                encode(digest(concat_ws('|',
                    id::text,study_id::text,COALESCE(actor_user_id::text,''),
                    action,entity_type,COALESCE(entity_id::text,''),
                    occurred_at::text,COALESCE(correlation_id::text,''),
                    COALESCE(before_json::text,''),COALESCE(after_json::text,''),
                    COALESCE(reason,''),chain_sequence::text,previous_hash), 'sha256'),'hex')
                    AS calculated_hash
            FROM audit_logs
            WHERE study_id=? AND chain_sequence IS NOT NULL
            ORDER BY chain_sequence
            """, studyId);

        long expectedSequence = 1;
        String expectedPrevious = "0".repeat(64);
        List<Map<String, Object>> issues = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            long sequence = ((Number) row.get("chain_sequence")).longValue();
            String previous = String.valueOf(row.get("previous_hash")).trim();
            String stored = String.valueOf(row.get("event_hash")).trim();
            String calculated = String.valueOf(row.get("calculated_hash")).trim();
            if (sequence != expectedSequence) {
                issues.add(Map.of("eventId", row.get("id"), "issue", "SEQUENCE_GAP",
                        "expectedSequence", expectedSequence, "actualSequence", sequence));
            }
            if (!expectedPrevious.equals(previous)) {
                issues.add(Map.of("eventId", row.get("id"), "issue", "PREVIOUS_HASH_MISMATCH",
                        "expectedPreviousHash", expectedPrevious, "actualPreviousHash", previous));
            }
            if (!stored.equals(calculated)) {
                issues.add(Map.of("eventId", row.get("id"), "issue", "EVENT_HASH_MISMATCH",
                        "storedHash", stored, "calculatedHash", calculated));
            }
            expectedSequence = sequence + 1;
            expectedPrevious = stored;
        }

        Long legacy = jdbc.queryForObject("""
            SELECT count(*) FROM audit_logs WHERE study_id=? AND chain_sequence IS NULL
            """, Long.class, studyId);
        List<Map<String,Object>> checkpoints=jdbc.queryForList("""
            SELECT c.chain_sequence,c.event_hash,c.external_receipt,c.external_timestamp,
                   c.receipt_signature,(extract(epoch from c.external_timestamp)*1000)::bigint AS external_timestamp_ms,
                   a.event_hash AS current_event_hash
            FROM audit_checkpoint_receipts c
            LEFT JOIN audit_logs a ON a.study_id=c.study_id AND a.chain_sequence=c.chain_sequence
            WHERE c.study_id=? ORDER BY c.chain_sequence
            """,studyId);
        List<Map<String,Object>> checkpointIssues=new ArrayList<>();
        for(Map<String,Object> checkpoint:checkpoints){
            String checkpointHash=String.valueOf(checkpoint.get("event_hash")).trim();
            Object currentHash=checkpoint.get("current_event_hash");
            if(currentHash==null||!checkpointHash.equals(String.valueOf(currentHash).trim()))
                checkpointIssues.add(Map.of("sequence",checkpoint.get("chain_sequence"),"issue","EXTERNAL_CHECKPOINT_MISMATCH"));
            long timestampMillis=checkpoint.get("external_timestamp_ms")==null?0:((Number)checkpoint.get("external_timestamp_ms")).longValue();
            boolean receiptValid=checkpointVerifier.verify((String)checkpoint.get("external_receipt"),studyId,
                    ((Number)checkpoint.get("chain_sequence")).longValue(),checkpointHash,timestampMillis,
                    (String)checkpoint.get("receipt_signature"));
            if(!receiptValid)checkpointIssues.add(Map.of("sequence",checkpoint.get("chain_sequence"),"issue","EXTERNAL_RECEIPT_SIGNATURE_INVALID"));
        }
        return Map.of("studyId", studyId, "verifiedChainedEvents", rows.size(),
                "legacyUnchainedEvents", legacy == null ? 0 : legacy,
                "integrityValid", issues.isEmpty() && checkpointIssues.isEmpty(),
                "issues", issues,"externalCheckpointCount",checkpoints.size(),"externalCheckpointCoverage",!checkpoints.isEmpty(),
                "externalCheckpointIssues",checkpointIssues,
                "verificationNote", "Local chain verification plus comparison with independently signed external checkpoint receipts. Trust depends on the configured sink retaining receipts immutably and protecting its signing key.");
    }

    @GetMapping("/checkpoints")
    public List<Map<String,Object>> checkpoints(@PathVariable UUID studyId,Authentication auth) {
        access.requireAccess(studyId,auth.getName(),"REVIEW");
        return jdbc.queryForList("""
            SELECT chain_sequence,event_hash,external_receipt,external_timestamp,receipt_signature,created_at
            FROM audit_checkpoint_receipts WHERE study_id=? ORDER BY chain_sequence DESC
            """,studyId);
    }

    @GetMapping("/report")
    public Map<String, Object> report(@PathVariable UUID studyId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "REVIEW");
        validateRange(from, to);
        List<Map<String, Object>> byAction = jdbc.queryForList("""
            SELECT action,count(*) AS event_count,min(occurred_at) AS first_event,
                max(occurred_at) AS last_event
            FROM audit_logs WHERE study_id=?
              AND (?::timestamptz IS NULL OR occurred_at>=?)
              AND (?::timestamptz IS NULL OR occurred_at<=?)
            GROUP BY action ORDER BY event_count DESC,action
            """, studyId, from, from, to, to);
        List<Map<String, Object>> byEntity = jdbc.queryForList("""
            SELECT entity_type,count(*) AS event_count
            FROM audit_logs WHERE study_id=?
              AND (?::timestamptz IS NULL OR occurred_at>=?)
              AND (?::timestamptz IS NULL OR occurred_at<=?)
            GROUP BY entity_type ORDER BY event_count DESC,entity_type
            """, studyId, from, from, to, to);
        Long total = jdbc.queryForObject("""
            SELECT count(*) FROM audit_logs WHERE study_id=?
              AND (?::timestamptz IS NULL OR occurred_at>=?)
              AND (?::timestamptz IS NULL OR occurred_at<=?)
            """, Long.class, studyId, from, from, to, to);
        return Map.of("studyId", studyId, "from", from == null ? "" : from.toString(),
                "to", to == null ? "" : to.toString(), "totalEvents", total == null ? 0 : total,
                "eventsByAction", byAction, "eventsByEntityType", byEntity);
    }

    private void validateRange(Instant from, Instant to) {
        if (from != null && to != null && from.isAfter(to))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "'from' must not be after 'to'");
    }
}
