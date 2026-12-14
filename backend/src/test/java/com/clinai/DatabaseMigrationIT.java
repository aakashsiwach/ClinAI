package com.clinai;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Savepoint;
import java.sql.SQLException;
import com.clinai.security.StudyAccessService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class DatabaseMigrationIT {
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;
    @Autowired StudyAccessService studyAccess;
    @Autowired com.clinai.security.RefreshTokenService refreshTokens;

    @Test
    void allFlywayMigrationsAndStudyIsolationConstraintsAreInstalled() {
        Integer successful = jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE success=true", Integer.class);
        // Current repository has V1-V25 and V31-V72; version numbers need not be contiguous.
        assertThat(successful).isGreaterThanOrEqualTo(67);


        String countryCodeType = jdbc.queryForObject("""
            SELECT data_type FROM information_schema.columns
            WHERE table_name='trial_sites' AND column_name='country_code'
            """, String.class);
        assertThat(countryCodeType).isEqualTo("character varying");

        Integer loginThrottleTable = jdbc.queryForObject("""
            SELECT count(*) FROM information_schema.tables
            WHERE table_schema='public' AND table_name='auth_login_attempt_buckets'
            """, Integer.class);
        assertThat(loginThrottleTable).isEqualTo(1);


        Integer authTables = jdbc.queryForObject("""
            SELECT count(*) FROM information_schema.tables
            WHERE table_schema='public' AND table_name IN
              ('user_mfa_credentials','mfa_login_challenges','password_reset_tokens','refresh_tokens',
               'audit_checkpoint_receipts')
            """, Integer.class);
        assertThat(authTables).isEqualTo(5);

        Integer receiptProofColumn = jdbc.queryForObject("""
            SELECT count(*) FROM information_schema.columns
            WHERE table_name='audit_checkpoint_receipts' AND column_name='receipt_signature'
            """, Integer.class);
        assertThat(receiptProofColumn).isEqualTo(1);

        Integer exportColumns = jdbc.queryForObject("""
            SELECT count(*) FROM information_schema.columns
            WHERE table_name='data_export_jobs' AND column_name IN
              ('artifact_sha256','artifact_size_bytes','encryption_key_id','download_count')
            """, Integer.class);
        assertThat(exportColumns).isEqualTo(4);

        Integer revocationTable = jdbc.queryForObject("""
            SELECT count(*) FROM information_schema.tables
            WHERE table_schema='public' AND table_name='revoked_access_tokens'
            """, Integer.class);
        assertThat(revocationTable).isEqualTo(1);

        Integer scopedConstraints = jdbc.queryForObject("""
            SELECT count(*) FROM pg_constraint
            WHERE conname IN (
              'fk_visit_window_assessment_visit_study',
              'fk_monitoring_escalation_action_study',
              'fk_capa_effectiveness_action_study',
              'fk_site_delegations_site_study',
              'fk_source_verifications_site_study',
              'fk_ecrf_submissions_visit_study',
              'fk_observations_visit_study',
              'fk_observations_submission_study',
              'fk_validation_results_visit_study',
              'fk_validation_results_submission_study',
              'fk_data_queries_visit_study',
              'fk_data_queries_validation_result_study',
              'fk_ecrf_amendments_original_submission_study',
              'fk_ecrf_amendments_replacement_submission_study',
              'fk_electronic_signatures_amendment_study',
              'fk_rbqm_findings_assessment_study',
              'fk_rbqm_reviews_assessment_study',
              'fk_protocol_deviations_visit_study',
              'fk_randomization_audit_slot_study',
              'fk_specimens_visit_study',
              'fk_laboratory_results_visit_study',
              'fk_visit_schedule_changes_visit_study',
              'fk_participant_consents_form_study',
              'fk_integration_messages_endpoint_study',
              'fk_deviation_impact_deviation_study'
            )
            """, Integer.class);
        assertThat(scopedConstraints).isEqualTo(25);

        Integer operationalQueueLocks = jdbc.queryForObject("""
            SELECT count(*) FROM pg_trigger
            WHERE NOT tgisinternal AND tgname IN
              ('trg_prevent_closed_study_mutation','trg_prevent_frozen_study_mutation')
              AND tgrelid IN ('data_export_jobs'::regclass,'integration_messages'::regclass,'study_notifications'::regclass)
            """, Integer.class);
        assertThat(operationalQueueLocks).isEqualTo(0);

        Integer auditTriggers = jdbc.queryForObject("""
            SELECT count(*) FROM pg_trigger
            WHERE tgrelid='audit_logs'::regclass AND NOT tgisinternal
              AND tgname IN ('trg_audit_chain_insert','trg_audit_no_update','trg_audit_no_delete')
            """, Integer.class);
        assertThat(auditTriggers).isEqualTo(3);
    }

    @Test
    @Transactional
    void refreshTokenRotationRejectsReuseAndRevokesTokenFamily() {
        UUID userId = jdbc.queryForObject("""
            INSERT INTO app_users(email,display_name,password_hash)
            VALUES (?, 'Refresh User', 'not-a-real-password-hash') RETURNING id
            """, UUID.class, "refresh-" + UUID.randomUUID() + "@example.test");
        String first = refreshTokens.issue(userId, UUID.randomUUID());
        com.clinai.security.RefreshTokenService.Rotation rotation = refreshTokens.rotate(first);
        assertThat(rotation.userId()).isEqualTo(userId);
        String second = rotation.refreshToken();
        assertThat(refreshTokens.rotate(first)).isNull();
        assertThat(refreshTokens.rotate(second)).isNull();
    }

    @Test
    @Transactional
    void externalAuditCheckpointReceiptsAreAppendOnly() {
        UUID studyId = createStudy("IT-CHECKPOINT-");
        UUID eventId = jdbc.queryForObject("""
            INSERT INTO audit_logs(study_id,action,entity_type,reason)
            VALUES (?, 'CHECKPOINT_TEST', 'INTEGRATION_TEST', 'checkpoint receipt test')
            RETURNING id
            """, UUID.class, studyId);
        Long sequence = jdbc.queryForObject("SELECT chain_sequence FROM audit_logs WHERE id=?",Long.class,eventId);
        String hash = jdbc.queryForObject("SELECT event_hash FROM audit_logs WHERE id=?",String.class,eventId);
        UUID receiptId = jdbc.queryForObject("""
            INSERT INTO audit_checkpoint_receipts(study_id,chain_sequence,event_hash,checkpoint_payload,signature,external_receipt)
            VALUES(?,?,?, '{}'::jsonb,?,?) RETURNING id
            """,UUID.class,studyId,sequence,hash,"test-signature","receipt-"+UUID.randomUUID());
        assertBlocked(() -> jdbc.update("UPDATE audit_checkpoint_receipts SET external_receipt='changed' WHERE id=?",receiptId));
        assertBlocked(() -> jdbc.update("DELETE FROM audit_checkpoint_receipts WHERE id=?",receiptId));
    }

    @Test
    @Transactional
    void siteDelegationsRejectCrossStudySiteReferencesAtDatabaseLevel() {
        UUID studyA = createStudy("IT-SITE-A-");
        UUID studyB = createStudy("IT-SITE-B-");
        UUID siteA = jdbc.queryForObject("""
            INSERT INTO trial_sites(study_id,site_code,name,country_code)
            VALUES (?, 'SITE-A', 'Site A', 'IN')
            RETURNING id
            """, UUID.class, studyA);
        UUID userId = jdbc.queryForObject("""
            INSERT INTO app_users(email,display_name,password_hash)
            VALUES (?, 'Integration User', 'not-a-real-password-hash')
            RETURNING id
            """, UUID.class, "it-" + UUID.randomUUID() + "@example.test");

        int validRows = jdbc.update("""
            INSERT INTO site_delegations(
                study_id,site_id,user_id,task_code,task_description,
                delegated_by,effective_from
            ) VALUES (?, ?, ?, 'SDV', 'Verify source data', ?, CURRENT_DATE)
            """, studyA, siteA, userId, userId);
        assertThat(validRows).isEqualTo(1);

        // A site belonging to study A must never be attachable to a study B delegation.
        assertThatThrownBy(() -> jdbc.update("""
            INSERT INTO site_delegations(
                study_id,site_id,user_id,task_code,task_description,
                delegated_by,effective_from
            ) VALUES (?, ?, ?, 'SDV', 'Cross-study attempt', ?, CURRENT_DATE)
            """, studyB, siteA, userId, userId))
            .isInstanceOf(DataAccessException.class);
    }

    private void assertBlocked(Runnable operation) {
        Connection connection = DataSourceUtils.getConnection(dataSource);
        try {
            Savepoint savepoint = connection.setSavepoint();
            try {
                assertThatThrownBy(operation::run).isInstanceOf(DataAccessException.class);
            } finally {
                connection.rollback(savepoint);
                connection.releaseSavepoint(savepoint);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not restore integration-test savepoint", e);
        } finally {
            DataSourceUtils.releaseConnection(connection, dataSource);
        }
    }

    private UUID createStudy(String prefix) {
        return jdbc.queryForObject("""
            INSERT INTO studies(protocol_code,title,protocol_version,status)
            VALUES (?, 'Study isolation integration test', '1.0', 'DRAFT')
            RETURNING id
            """, UUID.class, prefix + UUID.randomUUID());
    }

    @Test
    @Transactional
    void studyWideGrantCanBeStoredAndAuthorizesStudyAndSiteAccess() {
        UUID studyId = createStudy("IT-STUDY-GRANT-");
        UUID siteId = jdbc.queryForObject("""
            INSERT INTO trial_sites(study_id,site_code,name,country_code)
            VALUES (?, 'GRANT-SITE', 'Grant Site', 'IN') RETURNING id
            """, UUID.class, studyId);
        String email = "study-user-" + UUID.randomUUID() + "@example.test";
        UUID userId = jdbc.queryForObject("""
            INSERT INTO app_users(email,display_name,password_hash)
            VALUES (?, 'Study User', 'not-a-real-password-hash') RETURNING id
            """, UUID.class, email);

        jdbc.update("""
            INSERT INTO study_user_access(study_id,user_id,site_id,access_level)
            VALUES (?, ?, NULL, 'EDIT')
            """, studyId, userId);

        studyAccess.requireAccess(studyId, email, "EDIT");
        studyAccess.requireSiteAccess(studyId, siteId, email, "EDIT");
        assertThatThrownBy(() -> jdbc.update("""
            INSERT INTO study_user_access(study_id,user_id,site_id,access_level)
            VALUES (?, ?, NULL, 'READ')
            """, studyId, userId))
            .isInstanceOf(DataAccessException.class);
    }

    @Test
    @Transactional
    void siteScopedGrantAllowsOnlyItsSiteAndNeverStudyWideAccess() {
        UUID studyId = createStudy("IT-SITE-AUTH-");
        UUID siteA = jdbc.queryForObject("""
            INSERT INTO trial_sites(study_id,site_code,name,country_code)
            VALUES (?, 'AUTH-A', 'Authorized Site', 'IN')
            RETURNING id
            """, UUID.class, studyId);
        UUID siteB = jdbc.queryForObject("""
            INSERT INTO trial_sites(study_id,site_code,name,country_code)
            VALUES (?, 'AUTH-B', 'Other Site', 'IN')
            RETURNING id
            """, UUID.class, studyId);
        String email = "site-user-" + UUID.randomUUID() + "@example.test";
        UUID userId = jdbc.queryForObject("""
            INSERT INTO app_users(email,display_name,password_hash)
            VALUES (?, 'Site User', 'not-a-real-password-hash')
            RETURNING id
            """, UUID.class, email);
        jdbc.update("""
            INSERT INTO study_user_access(study_id,user_id,site_id,access_level)
            VALUES (?, ?, ?, 'EDIT')
            """, studyId, userId, siteA);

        studyAccess.requireSiteAccess(studyId, siteA, email, "EDIT");
        assertThatThrownBy(() -> studyAccess.requireSiteAccess(studyId, siteB, email, "READ"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> studyAccess.requireAccess(studyId, email, "READ"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @Transactional
    void approvedParticipantFreezeBlocksChangesUntilReleased() {
        UUID studyId = createStudy("IT-FREEZE-");
        UUID siteId = jdbc.queryForObject("""
            INSERT INTO trial_sites(study_id,site_code,name,country_code)
            VALUES (?, 'FREEZE-SITE', 'Freeze Site', 'IN') RETURNING id
            """, UUID.class, studyId);
        UUID otherSiteId = jdbc.queryForObject("""
            INSERT INTO trial_sites(study_id,site_code,name,country_code)
            VALUES (?, 'FREEZE-OTHER', 'Other Freeze Site', 'IN') RETURNING id
            """, UUID.class, studyId);
        UUID participantId = jdbc.queryForObject("""
            INSERT INTO participants(study_id,site_id,participant_code,status)
            VALUES (?, ?, 'FREEZE-P-001', 'SCREENING') RETURNING id
            """, UUID.class, studyId, siteId);
        String email = "freeze-user-" + UUID.randomUUID() + "@example.test";
        UUID userId = jdbc.queryForObject("""
            INSERT INTO app_users(email,display_name,password_hash)
            VALUES (?, 'Freeze User', 'not-a-real-password-hash') RETURNING id
            """, UUID.class, email);
        UUID freezeId = jdbc.queryForObject("""
            INSERT INTO study_data_freezes(
                study_id,freeze_scope,scope_id,reason,status,requested_by,reviewed_by,reviewed_at
            ) VALUES (?, 'PARTICIPANT', ?, 'Integration test freeze', 'APPROVED', ?, ?, now())
            RETURNING id
            """, UUID.class, studyId, participantId, userId, userId);

        assertBlocked(() -> jdbc.update("UPDATE participants SET status='WITHDRAWN' WHERE id=?", participantId));
        assertBlocked(() -> jdbc.update("UPDATE participants SET site_id=? WHERE id=?", otherSiteId, participantId));

        jdbc.update("UPDATE study_data_freezes SET status='RELEASED',released_by=?,released_at=now() WHERE id=?",
                userId, freezeId);
        assertThat(jdbc.update(
                "UPDATE participants SET status='WITHDRAWN' WHERE id=?", participantId)).isEqualTo(1);
    }

    @Test
    @Transactional
    void approvedSiteFreezeBlocksChangesToSiteRecord() {
        UUID studyId = createStudy("IT-SITE-FREEZE-");
        UUID siteId = jdbc.queryForObject("""
            INSERT INTO trial_sites(study_id,site_code,name,country_code)
            VALUES (?, 'SITE-FROZEN', 'Frozen Site', 'IN') RETURNING id
            """, UUID.class, studyId);
        UUID userId = jdbc.queryForObject("""
            INSERT INTO app_users(email,display_name,password_hash)
            VALUES (?, 'Site Freeze User', 'not-a-real-password-hash') RETURNING id
            """, UUID.class, "site-freeze-" + UUID.randomUUID() + "@example.test");
        UUID freezeId = jdbc.queryForObject("""
            INSERT INTO study_data_freezes(
                study_id,freeze_scope,scope_id,reason,status,requested_by,reviewed_by,reviewed_at
            ) VALUES (?, 'SITE', ?, 'Integration test site freeze', 'APPROVED', ?, ?, now())
            RETURNING id
            """, UUID.class, studyId, siteId, userId, userId);

        assertBlocked(() -> jdbc.update("UPDATE trial_sites SET name='Changed while frozen' WHERE id=?", siteId));

        jdbc.update("UPDATE study_data_freezes SET status='RELEASED',released_by=?,released_at=now() WHERE id=?",
                userId, freezeId);
        assertThat(jdbc.update("UPDATE trial_sites SET name='Released Site' WHERE id=?", siteId)).isEqualTo(1);
    }

    @Test
    @Transactional
    void closedStudyRejectsNewStudyOwnedRecords() {
        UUID studyId = jdbc.queryForObject("""
            INSERT INTO studies(protocol_code,title,protocol_version,status)
            VALUES ('IT-CLOSED-' || gen_random_uuid()::text,'Closed study','1.0','COMPLETED')
            RETURNING id
            """, UUID.class);

        assertBlocked(() -> jdbc.update("""
            INSERT INTO trial_sites(study_id,site_code,name,country_code)
            VALUES (?, 'AFTER-CLOSE', 'Must be rejected', 'IN')
            """, studyId));
        assertBlocked(() -> jdbc.update("UPDATE studies SET status='ACTIVE' WHERE id=?", studyId));
    }

    @Test
    @Transactional
    void auditRowsAreChainedAndCannotBeUpdatedOrDeleted() {
        UUID studyId = jdbc.queryForObject("""
            INSERT INTO studies(protocol_code,title,protocol_version,status)
            VALUES ('IT-AUDIT-' || gen_random_uuid()::text,'Integration test','1.0','DRAFT')
            RETURNING id
            """, UUID.class);
        UUID eventId = jdbc.queryForObject("""
            INSERT INTO audit_logs(study_id,action,entity_type,reason)
            VALUES (?, 'TEST_INSERT', 'INTEGRATION_TEST', 'verify append-only trigger')
            RETURNING id
            """, UUID.class, studyId);

        Long sequence = jdbc.queryForObject(
                "SELECT chain_sequence FROM audit_logs WHERE id=?", Long.class, eventId);
        String hash = jdbc.queryForObject(
                "SELECT event_hash FROM audit_logs WHERE id=?", String.class, eventId);
        assertThat(sequence).isEqualTo(1L);
        assertThat(hash).hasSize(64);

        assertBlocked(() -> jdbc.update("UPDATE audit_logs SET reason='tampered' WHERE id=?", eventId));
        assertBlocked(() -> jdbc.update("DELETE FROM audit_logs WHERE id=?", eventId));
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE id=?", Integer.class, eventId)).isEqualTo(1);
    }
}
