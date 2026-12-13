package com.clinai.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import java.util.UUID;

@Service
public class StudyAccessService {
    private final JdbcTemplate jdbc;

    public StudyAccessService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public void requireAccess(UUID study, String email, String required) {
        Integer admin = jdbc.queryForObject("""
            SELECT count(*) FROM app_users u
            JOIN user_roles ur ON ur.user_id=u.id
            JOIN roles r ON r.id=ur.role_id
            WHERE lower(u.email)=lower(?) AND r.name='ADMIN' AND u.is_active=true
            """, Integer.class, email);
        if (admin != null && admin > 0) return;

        // A site-scoped grant must never be interpreted as permission for the entire study.
        // Controllers that support site-level authorization must validate the requested site
        // explicitly; this method intentionally accepts only study-wide grants (site_id IS NULL).
        Integer granted = jdbc.queryForObject("""
            SELECT count(*) FROM study_user_access a
            JOIN app_users u ON u.id=a.user_id
            WHERE a.study_id=? AND a.site_id IS NULL
              AND lower(u.email)=lower(?) AND u.is_active=true
              AND (a.access_level='ADMIN'
                OR (a.access_level='EDIT' AND ? IN ('READ','EDIT'))
                OR (a.access_level='REVIEW' AND ? IN ('READ','REVIEW'))
                OR (a.access_level='READ' AND ?='READ'))
            """, Integer.class, study, email, required, required, required);
        if (granted == null || granted == 0)
            throw new AccessDeniedException("No study-wide access to this study");
    }
}
