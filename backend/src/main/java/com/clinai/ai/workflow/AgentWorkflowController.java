package com.clinai.ai.workflow;

import com.clinai.ai.AiSuggestionService;
import com.clinai.ai.ProtocolRetrievalService;
import com.clinai.security.StudyAccessService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import com.fasterxml.jackson.core.JsonProcessingException;
import java.util.*;

@RestController
@Transactional
@RequestMapping("/api/v1/studies/{studyId}/agent-workflows")
public class AgentWorkflowController {
    private final JdbcTemplate jdbc;
    private final StudyAccessService access;
    private final ProtocolRetrievalService retrieval;
    private final AiSuggestionService ai;
    private final ObjectMapper mapper;

    public AgentWorkflowController(JdbcTemplate jdbc, StudyAccessService access,
            ProtocolRetrievalService retrieval, AiSuggestionService ai, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.access = access;
        this.retrieval = retrieval;
        this.ai = ai;
        this.mapper = mapper;
    }

    @PostMapping("/validation-review/{validationResultId}")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String,Object> startValidationReview(@PathVariable UUID studyId,
            @PathVariable UUID validationResultId, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "REVIEW");
        Map<String,Object> finding;
        try {
            finding = jdbc.queryForMap("""
                SELECT vr.id,vr.participant_id,vr.visit_id,vr.status,vr.finding,
                  r.rule_code,r.severity
                FROM validation_results vr
                JOIN validation_rules r ON r.id=vr.rule_id AND r.study_id=vr.study_id
                WHERE vr.id=? AND vr.study_id=?
                """, validationResultId, studyId);
        } catch (EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Validation result not found");
        }
        if (!"FLAGGED".equals(String.valueOf(finding.get("status"))))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Workflow can only start for a FLAGGED validation result");

        UUID runId = jdbc.queryForObject("""
            INSERT INTO agent_workflow_runs(study_id,workflow_type,entity_type,entity_id,status,started_by,summary_json)
            VALUES (?,'VALIDATION_REVIEW','VALIDATION_RESULT',?,'RUNNING',
              (SELECT id FROM app_users WHERE lower(email)=lower(?)), '{}'::jsonb)
            RETURNING id
            """, UUID.class, studyId, validationResultId, auth.getName());
        step(runId,1,"LOAD_FINDING","COMPLETED",Map.of("validationResultId",validationResultId,"ruleCode",finding.get("rule_code")));
        String searchText = String.valueOf(finding.get("finding"));
        List<ProtocolRetrievalService.ProtocolReference> refs = retrieval.retrieve(studyId, searchText, 5);
        step(runId,2,"RETRIEVE_PROTOCOL","COMPLETED",Map.of("referenceCount",refs.size()));
        AiSuggestionService.Suggestion suggestion = ai.suggest(
            "Draft a neutral clinical data clarification for this flagged data-quality finding. Do not diagnose, recommend treatment, or change source records.",
            finding, refs);
        String decisionState = "PENDING";
        String output = json(Map.of(
            "status",suggestion.status(),
            "suggestion",suggestion.text()==null?"":suggestion.text(),
            "note",suggestion.note(),
            "protocolReferences",refs.stream().map(r -> Map.of(
                "documentCode",r.documentCode(),"documentTitle",r.documentTitle(),
                "sectionReference",r.sectionReference()==null?"":r.sectionReference(),"chunkId",r.id())).toList()
        ));
        String hash = HexFormat.of().formatHex(sha256(jsonBytes(finding)));
        UUID logId = jdbc.queryForObject("""
            INSERT INTO ai_review_logs(study_id,actor_user_id,entity_type,entity_id,task_type,
              provider,model_name,prompt_version,input_hash,output_json,human_decision)
            VALUES (?,(SELECT id FROM app_users WHERE lower(email)=lower(?)),
              'VALIDATION_RESULT',?,'AGENT_VALIDATION_REVIEW',?,?, 'clinai-agent-v1',?,?::jsonb,?)
            RETURNING id
            """, UUID.class, studyId, auth.getName(), validationResultId,
                suggestion.status().equals("PENDING_HUMAN_REVIEW")?"OPENAI_COMPATIBLE":"NOT_CONFIGURED",
                "CONFIGURED_MODEL",hash,output,decisionState);
        String runStatus = suggestion.status().equals("NOT_CONFIGURED") ? "NOT_CONFIGURED"
            : suggestion.status().equals("PROVIDER_ERROR") ? "FAILED" : "WAITING_HUMAN";
        step(runId,3,"GENERATE_DRAFT",runStatus.equals("WAITING_HUMAN")?"WAITING":
            runStatus.equals("NOT_CONFIGURED")?"SKIPPED":"FAILED",
            Map.of("aiReviewLogId",logId,"suggestionStatus",suggestion.status()));
        jdbc.update("""
            UPDATE agent_workflow_runs SET status=?,ai_review_log_id=?,completed_at=now(),
              summary_json=?::jsonb WHERE id=?
            """,runStatus,logId,mapper.writeValueAsString(Map.of(
                "suggestionStatus",suggestion.status(),"note",suggestion.note(),"protocolReferenceCount",refs.size())),runId);
        return getRun(studyId,runId);
    }

    @PostMapping("/{runId}/decision")
    public Map<String,Object> decide(@PathVariable UUID studyId,@PathVariable UUID runId,
            @Valid @RequestBody WorkflowDecision request,Authentication auth) {
        access.requireAccess(studyId,auth.getName(),"REVIEW");
        Map<String,Object> run = getRun(studyId,runId);
        if (!"WAITING_HUMAN".equals(run.get("status")))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Workflow is not waiting for human review");
        if (!Set.of("APPROVED","REJECTED","MODIFIED").contains(request.decision()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Decision must be APPROVED, REJECTED or MODIFIED");
        if ("MODIFIED".equals(request.decision()) && (request.editedText()==null || request.editedText().isBlank()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"editedText is required for MODIFIED");
        UUID logId = (UUID)run.get("ai_review_log_id");
        int changed = jdbc.update("""
            UPDATE ai_review_logs SET human_decision=?,decided_by=(SELECT id FROM app_users WHERE lower(email)=lower(?)),
              decided_at=now(),output_json=CASE WHEN ?='MODIFIED'
                THEN jsonb_set(output_json,'{humanEditedText}',to_jsonb(?::text),true)
                ELSE output_json END
            WHERE id=? AND study_id=? AND human_decision='PENDING'
            """,request.decision(),auth.getName(),request.decision(),
                request.editedText()==null?"":request.editedText(),logId,studyId);
        if(changed==0) throw new ResponseStatusException(HttpStatus.CONFLICT,"AI review was already decided");
        jdbc.update("""
            INSERT INTO agent_workflow_steps(workflow_run_id,step_number,step_type,status,detail_json,completed_at)
            VALUES (?,4,'HUMAN_DECISION','COMPLETED',?::jsonb,now())
            """,runId,json(Map.of("decision",request.decision(),"reason",request.reason())));
        jdbc.update("UPDATE agent_workflow_runs SET status=?,completed_at=now() WHERE id=?",
            request.decision(),runId);
        jdbc.update("""
            INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json,reason)
            VALUES (?,(SELECT id FROM app_users WHERE lower(email)=lower(?)),?,'AGENT_WORKFLOW',?,
              jsonb_build_object('decision',?),?)
            """,studyId,auth.getName(),"WORKFLOW_"+request.decision(),runId,request.decision(),request.reason());
        return getRun(studyId,runId);
    }

    @GetMapping("/{runId}")
    public Map<String,Object> get(@PathVariable UUID studyId,@PathVariable UUID runId,Authentication auth) {
        access.requireAccess(studyId,auth.getName(),"READ");
        return getRun(studyId,runId);
    }

    @GetMapping
    public List<Map<String,Object>> list(@PathVariable UUID studyId,Authentication auth) {
        access.requireAccess(studyId,auth.getName(),"READ");
        return jdbc.queryForList("""
            SELECT id,workflow_type,entity_type,entity_id,status,ai_review_log_id,started_at,completed_at,summary_json
            FROM agent_workflow_runs WHERE study_id=? ORDER BY started_at DESC LIMIT 100
            """,studyId);
    }

    private String json(Object value) {
        try { return mapper.writeValueAsString(value); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("Could not serialize workflow data", ex); }
    }
    private byte[] jsonBytes(Object value) {
        try { return mapper.writeValueAsBytes(value); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("Could not serialize workflow input", ex); }
    }
    private byte[] sha256(byte[] value) {
        try { return MessageDigest.getInstance("SHA-256").digest(value); }
        catch (NoSuchAlgorithmException ex) { throw new IllegalStateException("SHA-256 is unavailable", ex); }
    }

    private void step(UUID runId,int number,String type,String status,Map<String,Object> detail) {
        try {
            jdbc.update("""
                INSERT INTO agent_workflow_steps(workflow_run_id,step_number,step_type,status,detail_json,completed_at)
                VALUES (?,?,?, ?,?::jsonb,now())
                """,runId,number,type,status,json(detail));
        } catch(Exception ex) { throw new IllegalStateException("Could not persist workflow step",ex); }
    }
    private Map<String,Object> getRun(UUID studyId,UUID runId) {
        try {
            Map<String,Object> result = jdbc.queryForMap("""
                SELECT id,study_id,workflow_type,entity_type,entity_id,status,ai_review_log_id,
                  started_at,completed_at,summary_json
                FROM agent_workflow_runs WHERE id=? AND study_id=?
                """,runId,studyId);
            result.put("steps",jdbc.queryForList("""
                SELECT step_number,step_type,status,detail_json,started_at,completed_at
                FROM agent_workflow_steps WHERE workflow_run_id=? ORDER BY step_number
                """,runId));
            return result;
        } catch(EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Workflow run not found");
        }
    }

    public record WorkflowDecision(@NotBlank String decision,@Size(max=4000) String editedText,
        @NotBlank @Size(max=1000) String reason) {}
}
