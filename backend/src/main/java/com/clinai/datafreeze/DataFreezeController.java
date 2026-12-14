package com.clinai.datafreeze;

import com.clinai.security.StudyAccessService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

@RestController
@RequestMapping("/api/v1/studies/{studyId}/data-freezes")
public class DataFreezeController {
    private final JdbcTemplate jdbc;
    private final StudyAccessService access;

    public DataFreezeController(JdbcTemplate jdbc, StudyAccessService access) {
        this.jdbc = jdbc;
        this.access = access;
    }

    @GetMapping
    public List<Map<String,Object>> list(@PathVariable UUID studyId, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "READ");
        return jdbc.queryForList(
                "SELECT * FROM study_data_freezes WHERE study_id=? ORDER BY requested_at DESC", studyId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String,Object> request(@PathVariable UUID studyId,
                                      @Valid @RequestBody Request r, Authentication auth) {
        String scope = r.scope().toUpperCase(Locale.ROOT);
        if (!Set.of("STUDY", "SITE", "PARTICIPANT").contains(scope))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid freeze scope");
        if ("STUDY".equals(scope)) {
            if (r.scopeId() != null)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Study-wide freeze must not include scopeId");
            access.requireAccess(studyId, auth.getName(), "EDIT");
        } else {
            if (r.scopeId() == null)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "scopeId is required");
            UUID siteId = "SITE".equals(scope) ? r.scopeId()
                    : jdbc.query("SELECT site_id FROM participants WHERE id=? AND study_id=?",
                        rs -> rs.next() ? rs.getObject(1, UUID.class) : null, r.scopeId(), studyId);
            if (siteId == null)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Scope does not belong to this study");
            if ("PARTICIPANT".equals(scope)) {
                Integer participantExists = jdbc.queryForObject(
                        "SELECT count(*) FROM participants WHERE id=? AND study_id=?",
                        Integer.class, r.scopeId(), studyId);
                if (participantExists == null || participantExists == 0)
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Participant does not belong to this study");
            }
            access.requireSiteAccess(studyId, siteId, auth.getName(), "EDIT");
        }
        return jdbc.queryForMap("""
            INSERT INTO study_data_freezes(study_id,freeze_scope,scope_id,reason,requested_by)
            VALUES(?,?,?,?,(SELECT id FROM app_users WHERE lower(email)=lower(?)))
            RETURNING *
            """, studyId, scope, r.scopeId(), r.reason().trim(), auth.getName());
    }

    @PostMapping("/{id}/decision")
    public Map<String,Object> decide(@PathVariable UUID studyId, @PathVariable UUID id,
                                     @RequestBody Decision r, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "ADMIN");
        if (r.status() == null || !Set.of("APPROVED", "REJECTED").contains(r.status()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid freeze decision");
        int changed = jdbc.update("""
            UPDATE study_data_freezes
            SET status=?, reviewed_by=(SELECT id FROM app_users WHERE lower(email)=lower(?)),
                reviewed_at=now()
            WHERE id=? AND study_id=? AND status='REQUESTED'
            """, r.status(), auth.getName(), id, studyId);
        if (changed != 1)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Freeze request is not pending");
        return jdbc.queryForMap("SELECT * FROM study_data_freezes WHERE id=? AND study_id=?", id, studyId);
    }

    @PostMapping("/{id}/release")
    public Map<String,Object> release(@PathVariable UUID studyId, @PathVariable UUID id, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "ADMIN");
        int changed = jdbc.update("""
            UPDATE study_data_freezes
            SET status='RELEASED', released_by=(SELECT id FROM app_users WHERE lower(email)=lower(?)),
                released_at=now()
            WHERE id=? AND study_id=? AND status='APPROVED'
            """, auth.getName(), id, studyId);
        if (changed != 1)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an approved freeze can be released");
        return jdbc.queryForMap("SELECT * FROM study_data_freezes WHERE id=? AND study_id=?", id, studyId);
    }

    public record Request(@NotBlank String scope, UUID scopeId, @NotBlank String reason) {}
    public record Decision(String status) {}
}
