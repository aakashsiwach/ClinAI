package com.clinai.analytics;

import com.clinai.security.StudyAccessService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api/v1/studies/{studyId}/analytics")
public class ClinicalAnalyticsController {
    private final JdbcTemplate jdbc;
    private final StudyAccessService access;

    public ClinicalAnalyticsController(JdbcTemplate jdbc, StudyAccessService access) {
        this.jdbc = jdbc;
        this.access = access;
    }

    @GetMapping("/dashboard")
    public Map<String,Object> dashboard(@PathVariable UUID studyId, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "READ");
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("generatedAt", java.time.OffsetDateTime.now());
        result.put("study", jdbc.queryForMap("""
            SELECT s.id, s.protocol_code, s.title, s.status,
              (SELECT count(*) FROM trial_sites x WHERE x.study_id=s.id) AS total_sites,
              (SELECT count(*) FROM trial_sites x WHERE x.study_id=s.id
                AND EXISTS (SELECT 1 FROM participants p WHERE p.site_id=x.id)) AS sites_with_participants,
              (SELECT count(*) FROM participants p WHERE p.study_id=s.id) AS total_participants,
              (SELECT count(*) FROM participants p WHERE p.study_id=s.id AND p.status='ENROLLED') AS enrolled_participants,
              (SELECT count(*) FROM clinical_observations o WHERE o.study_id=s.id) AS total_observations
            FROM studies s WHERE s.id=?
            """, studyId));
        result.put("dataQuality", jdbc.queryForMap("""
            SELECT count(*) AS total_checks,
              count(*) FILTER (WHERE status='FLAGGED') AS flagged_checks,
              count(*) FILTER (WHERE status='PASSED') AS passed_checks,
              count(*) FILTER (WHERE status IN ('REVIEWED','OVERRIDDEN')) AS reviewed_checks,
              count(DISTINCT participant_id) FILTER (WHERE status='FLAGGED') AS participants_with_flags
            FROM validation_results WHERE study_id=?
            """, studyId));
        result.put("queries", jdbc.queryForMap("""
            SELECT count(*) AS total_queries,
              count(*) FILTER (WHERE status IN ('OPEN','ANSWERED')) AS unresolved,
              count(*) FILTER (WHERE status='OPEN') AS open,
              count(*) FILTER (WHERE status='ANSWERED') AS answered,
              count(*) FILTER (WHERE status='RESOLVED') AS resolved,
              count(*) FILTER (WHERE status='CLOSED') AS closed,
              round(avg(EXTRACT(EPOCH FROM (now()-created_at))/86400.0)
                FILTER (WHERE status IN ('OPEN','ANSWERED'))::numeric, 2) AS avg_unresolved_age_days
            FROM data_queries WHERE study_id=?
            """, studyId));
        result.put("medicalCoding", jdbc.queryForMap("""
            SELECT count(*) AS total_suggestions,
              count(*) FILTER (WHERE decision='PENDING') AS pending,
              count(*) FILTER (WHERE decision='APPROVED') AS approved,
              count(*) FILTER (WHERE decision='REJECTED') AS rejected,
              count(*) FILTER (WHERE decision='MODIFIED') AS modified
            FROM coding_suggestions WHERE study_id=?
            """, studyId));
        result.put("aiReview", jdbc.queryForMap("""
            SELECT count(*) AS total_reviews,
              count(*) FILTER (WHERE human_decision='PENDING') AS pending,
              count(*) FILTER (WHERE human_decision='APPROVED') AS approved,
              count(*) FILTER (WHERE human_decision='REJECTED') AS rejected,
              count(*) FILTER (WHERE human_decision='MODIFIED') AS modified
            FROM ai_review_logs WHERE study_id=?
            """, studyId));
        return result;
    }

    @GetMapping("/sites")
    public List<Map<String,Object>> siteMetrics(@PathVariable UUID studyId, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "READ");
        return jdbc.queryForList("""
            SELECT ts.id AS site_id, ts.site_code, ts.name AS site_name,
              (SELECT count(*) FROM participants p WHERE p.site_id=ts.id AND p.study_id=ts.study_id) AS participants,
              (SELECT count(*) FROM clinical_observations o WHERE o.study_id=ts.study_id
                AND o.participant_id IN (SELECT p.id FROM participants p WHERE p.site_id=ts.id)) AS observations,
              (SELECT count(*) FROM validation_results v WHERE v.study_id=ts.study_id
                AND v.status='FLAGGED' AND v.participant_id IN (SELECT p.id FROM participants p WHERE p.site_id=ts.id)) AS flagged_checks,
              (SELECT count(*) FROM data_queries q WHERE q.study_id=ts.study_id
                AND q.status IN ('OPEN','ANSWERED') AND q.participant_id IN (SELECT p.id FROM participants p WHERE p.site_id=ts.id)) AS unresolved_queries,
              (SELECT count(*) FROM data_queries q WHERE q.study_id=ts.study_id
                AND q.status IN ('OPEN','ANSWERED') AND q.participant_id IN (SELECT p.id FROM participants p WHERE p.site_id=ts.id)
                AND q.created_at < now()-interval '14 days') AS queries_older_than_14_days
            FROM trial_sites ts WHERE ts.study_id=?
            ORDER BY unresolved_queries DESC, flagged_checks DESC, ts.site_code
            """, studyId);
    }

    @GetMapping("/validation-trends")
    public List<Map<String,Object>> validationTrends(@PathVariable UUID studyId,
            @RequestParam(required=false) LocalDate from,
            @RequestParam(required=false) LocalDate to, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "READ");
        LocalDate end = to == null ? LocalDate.now() : to;
        LocalDate start = from == null ? end.minusDays(29) : from;
        if (start.isAfter(end) || start.isBefore(end.minusYears(2)))
            throw new IllegalArgumentException("Date range must be ordered and no longer than two years");
        return jdbc.queryForList("""
            SELECT evaluated_at::date AS evaluation_date,
              count(*) AS total_checks,
              count(*) FILTER (WHERE status='FLAGGED') AS flagged,
              count(*) FILTER (WHERE status='PASSED') AS passed
            FROM validation_results
            WHERE study_id=? AND evaluated_at >= ? AND evaluated_at < (?::date + interval '1 day')
            GROUP BY evaluated_at::date ORDER BY evaluation_date
            """, studyId, Date.valueOf(start), Date.valueOf(end));
    }

    @GetMapping("/query-aging")
    public Map<String,Object> queryAging(@PathVariable UUID studyId, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "READ");
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("buckets", jdbc.queryForList("""
            SELECT CASE
              WHEN created_at >= now()-interval '7 days' THEN '0-7 days'
              WHEN created_at >= now()-interval '14 days' THEN '8-14 days'
              WHEN created_at >= now()-interval '30 days' THEN '15-30 days'
              ELSE 'Over 30 days' END AS age_bucket,
              count(*) AS query_count
            FROM data_queries WHERE study_id=? AND status IN ('OPEN','ANSWERED')
            GROUP BY age_bucket ORDER BY min(created_at)
            """, studyId));
        result.put("bySeverity", jdbc.queryForList("""
            SELECT severity, count(*) AS unresolved_count
            FROM data_queries WHERE study_id=? AND status IN ('OPEN','ANSWERED')
            GROUP BY severity ORDER BY severity
            """, studyId));
        return result;
    }
}
