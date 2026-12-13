package com.clinai;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class DatabaseMigrationIT {
    @Autowired JdbcTemplate jdbc;

    @Test
    void allFlywayMigrationsAndStudyIsolationConstraintsAreInstalled() {
        Integer successful = jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE success=true", Integer.class);
        assertThat(successful).isGreaterThanOrEqualTo(51);

        Integer scopedConstraints = jdbc.queryForObject("""
            SELECT count(*) FROM pg_constraint
            WHERE conname IN (
              'fk_visit_window_assessment_visit_study',
              'fk_monitoring_escalation_action_study',
              'fk_capa_effectiveness_action_study',
              'fk_site_delegations_site_study',
              'fk_source_verifications_site_study'
            )
            """, Integer.class);
        assertThat(scopedConstraints).isEqualTo(5);

        Integer auditTriggers = jdbc.queryForObject("""
            SELECT count(*) FROM pg_trigger
            WHERE tgrelid='audit_logs'::regclass AND NOT tgisinternal
              AND tgname IN ('trg_audit_chain_insert','trg_audit_no_update','trg_audit_no_delete')
            """, Integer.class);
        assertThat(auditTriggers).isEqualTo(3);
    }
}
