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
        if (isPlatformAdmin(email)) return;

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

    /**
     * Authorizes a single site without allowing a site grant to become study-wide access.
     * The site must belong to the supplied study; study-wide grants remain valid.
     */
    public void requireSiteAccess(UUID study, UUID site, String email, String required) {
        Integer belongs = jdbc.queryForObject(
                "SELECT count(*) FROM trial_sites WHERE id=? AND study_id=?",
                Integer.class, site, study);
        if (belongs == null || belongs == 0)
            throw new AccessDeniedException("Site does not belong to this study");
        if (isPlatformAdmin(email)) return;

        Integer granted = jdbc.queryForObject("""
            SELECT count(*) FROM study_user_access a
            JOIN app_users u ON u.id=a.user_id
            WHERE a.study_id=? AND lower(u.email)=lower(?) AND u.is_active=true
              AND (a.site_id IS NULL OR a.site_id=?)
              AND (a.access_level='ADMIN'
                OR (a.access_level='EDIT' AND ? IN ('READ','EDIT'))
                OR (a.access_level='REVIEW' AND ? IN ('READ','REVIEW'))
                OR (a.access_level='READ' AND ?='READ'))
            """, Integer.class, study, email, site, required, required, required);
        if (granted == null || granted == 0)
            throw new AccessDeniedException("No access to this site");
    }

    private boolean isPlatformAdmin(String email) {
        Integer admin = jdbc.queryForObject("""
            SELECT count(*) FROM app_users u
            JOIN user_roles ur ON ur.user_id=u.id
            JOIN roles r ON r.id=ur.role_id
            WHERE lower(u.email)=lower(?) AND r.name='ADMIN' AND u.is_active=true
            """, Integer.class, email);
        return admin != null && admin > 0;
    }
}
