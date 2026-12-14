package com.clinai.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

@RestController
@RequestMapping("/api/v1/studies/{studyId}/access-grants")
public class StudyAccessController {
    private static final Set<String> LEVELS = Set.of("READ", "EDIT", "REVIEW", "ADMIN");
    private final JdbcTemplate jdbc;
    private final StudyAccessService access;

    public StudyAccessController(JdbcTemplate jdbc, StudyAccessService access) {
        this.jdbc = jdbc;
        this.access = access;
    }

    @GetMapping
    public List<Map<String,Object>> list(@PathVariable UUID studyId, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "ADMIN");
        return jdbc.queryForList("""
            SELECT a.study_id,a.user_id,u.email,u.display_name,a.site_id,s.site_code,a.access_level,a.granted_at
            FROM study_user_access a
            JOIN app_users u ON u.id=a.user_id
            LEFT JOIN trial_sites s ON s.id=a.site_id AND s.study_id=a.study_id
            WHERE a.study_id=?
            ORDER BY u.email,a.site_id NULLS FIRST
            """, studyId);
    }

    @PutMapping
    @Transactional
    public Map<String,Object> grant(@PathVariable UUID studyId,
                                   @Valid @RequestBody GrantRequest request,
                                   Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "ADMIN");
        String level = request.accessLevel().toUpperCase(Locale.ROOT);
        if (!LEVELS.contains(level))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid access level");
        Integer userExists = jdbc.queryForObject(
                "SELECT count(*) FROM app_users WHERE id=? AND is_active=true",
                Integer.class, request.userId());
        if (userExists == null || userExists == 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Active user not found");
        if (request.siteId() != null) {
            Integer siteExists = jdbc.queryForObject(
                    "SELECT count(*) FROM trial_sites WHERE id=? AND study_id=?",
                    Integer.class, request.siteId(), studyId);
            if (siteExists == null || siteExists == 0)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Site does not belong to this study");
        }
        jdbc.update("""
            DELETE FROM study_user_access
            WHERE study_id=? AND user_id=? AND site_id IS NOT DISTINCT FROM ?
            """, studyId, request.userId(), request.siteId());
        jdbc.update("""
            INSERT INTO study_user_access(study_id,user_id,site_id,access_level)
            VALUES(?,?,?,?)
            """, studyId, request.userId(), request.siteId(), level);
        audit(studyId, auth.getName(), "STUDY_ACCESS_GRANTED", request.userId(),
                Map.of("siteId", request.siteId() == null ? "STUDY_WIDE" : request.siteId().toString(),
                       "accessLevel", level));
        return jdbc.queryForMap("""
            SELECT a.study_id,a.user_id,u.email,a.site_id,a.access_level,a.granted_at
            FROM study_user_access a JOIN app_users u ON u.id=a.user_id
            WHERE a.study_id=? AND a.user_id=? AND a.site_id IS NOT DISTINCT FROM ?
            """, studyId, request.userId(), request.siteId());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void revoke(@PathVariable UUID studyId, @RequestParam UUID userId,
                       @RequestParam(required = false) UUID siteId, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "ADMIN");
        int removed = jdbc.update("""
            DELETE FROM study_user_access
            WHERE study_id=? AND user_id=? AND site_id IS NOT DISTINCT FROM ?
            """, studyId, userId, siteId);
        if (removed == 0)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Access grant not found");
        audit(studyId, auth.getName(), "STUDY_ACCESS_REVOKED", userId,
                Map.of("siteId", siteId == null ? "STUDY_WIDE" : siteId.toString()));
    }

    private void audit(UUID studyId, String email, String action, UUID userId, Object payload) {
        try {
            String json = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(payload);
            jdbc.update("""
                INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json)
                VALUES(?,(SELECT id FROM app_users WHERE lower(email)=lower(?)),?,'STUDY_ACCESS',?,?::jsonb)
                """, studyId, email, action, userId, json);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not write access audit event", ex);
        }
    }

    public record GrantRequest(@NotNull UUID userId, UUID siteId, @NotBlank String accessLevel) {}
}
