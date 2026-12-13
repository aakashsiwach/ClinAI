package com.clinai.ai;

import com.clinai.security.StudyAccessService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

@RestController
@RequestMapping("/api/v1/studies/{studyId}/ai-review")
public class AiReviewController {
    private final JdbcTemplate jdbc;
    private final StudyAccessService access;
    private final ProtocolRetrievalService retrieval;
    private final AiSuggestionService ai;
    private final ObjectMapper mapper;

    public AiReviewController(JdbcTemplate jdbc, StudyAccessService access,
            ProtocolRetrievalService retrieval, AiSuggestionService ai, ObjectMapper mapper) {
        this.jdbc=jdbc; this.access=access; this.retrieval=retrieval; this.ai=ai; this.mapper=mapper;
    }

    @PostMapping("/protocol-references")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String,Object> addReference(@PathVariable UUID studyId,
            @Valid @RequestBody ProtocolReferenceRequest request, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), request.approvedForAi() ? "REVIEW" : "EDIT");
        return jdbc.queryForMap("""
            INSERT INTO protocol_reference_chunks
              (study_id, document_code, document_title, section_reference, chunk_text, approved_for_ai, created_by)
            VALUES (?, ?, ?, ?, ?, ?, (SELECT id FROM app_users WHERE lower(email)=lower(?)))
            RETURNING id, study_id, document_code, document_title, section_reference, approved_for_ai, created_at
            """, studyId, request.documentCode(), request.documentTitle(), request.sectionReference(),
                request.text(), request.approvedForAi(), auth.getName());
    }

    @GetMapping("/protocol-references/search")
    public List<ProtocolRetrievalService.ProtocolReference> searchReferences(
            @PathVariable UUID studyId, @RequestParam String q, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "READ");
        return retrieval.retrieve(studyId, q, 5);
    }

    @PostMapping("/query-draft/{validationResultId}")
    public AiDraftResponse draftQuery(@PathVariable UUID studyId, @PathVariable UUID validationResultId,
                                      Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "REVIEW");
        Map<String,Object> finding = validationFinding(studyId, validationResultId);
        String searchText = String.valueOf(finding.get("finding"));
        var refs = retrieval.retrieve(studyId, searchText, 5);
        var suggestion = ai.suggest("Draft a neutral data clarification query. Ask the site to verify source data; do not assert a diagnosis.", finding, refs);
        return persist(studyId, auth.getName(), "VALIDATION_RESULT", validationResultId,
                "QUERY_DRAFT", finding, refs, suggestion);
    }

    @PostMapping("/participant-summary/{participantId}")
    public AiDraftResponse summarizeParticipant(@PathVariable UUID studyId, @PathVariable UUID participantId,
                                                 Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "REVIEW");
        List<Map<String,Object>> observations = jdbc.queryForList("""
            SELECT observation_code, observation_name, value_numeric, value_text, unit, observed_at
            FROM clinical_observations WHERE study_id=? AND participant_id=?
            ORDER BY observed_at DESC NULLS LAST, created_at DESC LIMIT 100
            """, studyId, participantId);
        if (observations.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No observations found for participant");
        String searchText = observations.stream().map(o -> String.valueOf(o.get("observation_name"))+" "+o.get("observation_code")).reduce("",(a,b)->a+" "+b);
        var refs = retrieval.retrieve(studyId, searchText, 5);
        Map<String,Object> source = Map.of("participantId", participantId, "observations", observations);
        var suggestion = ai.suggest("Summarize the supplied recorded observations neutrally. Report only recorded values and dates. Do not diagnose or infer trends beyond the data.", source, refs);
        return persist(studyId, auth.getName(), "PARTICIPANT", participantId,
                "PARTICIPANT_DATA_SUMMARY", source, refs, suggestion);
    }

    @PostMapping("/decisions/{logId}")
    public Map<String,Object> decide(@PathVariable UUID studyId, @PathVariable UUID logId,
            @Valid @RequestBody AiDecisionRequest request, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "REVIEW");
        if (!Set.of("APPROVED","REJECTED","MODIFIED").contains(request.decision()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Decision must be APPROVED, REJECTED or MODIFIED");
        if ("MODIFIED".equals(request.decision()) && (request.editedText()==null || request.editedText().isBlank()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "editedText is required for MODIFIED");
        int updated = jdbc.update("""
            UPDATE ai_review_logs SET human_decision=?, decided_by=(SELECT id FROM app_users WHERE lower(email)=lower(?)),
              decided_at=now(), output_json=CASE WHEN ?='MODIFIED' THEN jsonb_set(output_json,'{humanEditedText}',to_jsonb(?::text),true) ELSE output_json END
            WHERE id=? AND study_id=? AND human_decision='PENDING'
            """, request.decision(), auth.getName(), request.decision(),
                request.editedText()==null?"":request.editedText(), logId, studyId);
        if(updated==0) throw new ResponseStatusException(HttpStatus.CONFLICT,"AI review not found or already decided");
        return jdbc.queryForMap("SELECT id, entity_type, entity_id, task_type, output_json, human_decision, decided_by, decided_at FROM ai_review_logs WHERE id=? AND study_id=?",logId,studyId);
    }

    private Map<String,Object> validationFinding(UUID studyId, UUID resultId) {
        try { return jdbc.queryForMap("""
            SELECT vr.id, vr.participant_id, vr.visit_id, vr.status, vr.finding, r.rule_code, r.severity
            FROM validation_results vr JOIN validation_rules r ON r.id=vr.rule_id AND r.study_id=vr.study_id
            WHERE vr.id=? AND vr.study_id=?
            """, resultId, studyId); }
        catch(org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Validation result not found");
        }
    }

    private AiDraftResponse persist(UUID studyId, String email, String entityType, UUID entityId,
            String task, Map<String,Object> source, List<ProtocolRetrievalService.ProtocolReference> refs,
            AiSuggestionService.Suggestion suggestion) {
        try {
            Map<String,Object> output = new LinkedHashMap<>();
            output.put("status",suggestion.status()); output.put("suggestion",suggestion.text());
            output.put("note",suggestion.note());
            output.put("protocolReferences",refs.stream().map(r -> {
                Map<String,Object> ref = new LinkedHashMap<>();
                ref.put("documentCode",r.documentCode());
                ref.put("documentTitle",r.documentTitle());
                ref.put("sectionReference",r.sectionReference());
                ref.put("chunkId",r.id());
                return ref;
            }).toList());
            String json=mapper.writeValueAsString(output);
            String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(mapper.writeValueAsBytes(source)));
            UUID logId=jdbc.queryForObject("""
                INSERT INTO ai_review_logs(study_id,actor_user_id,entity_type,entity_id,task_type,
                  provider,model_name,prompt_version,input_hash,output_json,human_decision)
                VALUES (?,(SELECT id FROM app_users WHERE lower(email)=lower(?)),?,?,?,
                  ?,?,?,?,?::jsonb,'PENDING') RETURNING id
                """,UUID.class,studyId,email,entityType,entityId,task,
                    suggestion.status().equals("PENDING_HUMAN_REVIEW")?"OPENAI_COMPATIBLE":"NOT_CONFIGURED",
                    "CONFIGURED_MODEL","clinai-ai-v1",hash,json);
            return new AiDraftResponse(logId,suggestion.status(),suggestion.text(),suggestion.note(),output.get("protocolReferences"));
        } catch(Exception ex) { throw new IllegalStateException("Could not persist AI review log",ex); }
    }

    public record ProtocolReferenceRequest(@NotBlank @Size(max=100) String documentCode,
        @NotBlank @Size(max=300) String documentTitle, @Size(max=100) String sectionReference,
        @NotBlank @Size(max=20000) String text, boolean approvedForAi) {}
    public record AiDecisionRequest(@NotBlank String decision, String editedText) {}
    public record AiDraftResponse(UUID reviewLogId,String status,String suggestion,String note,Object protocolReferences) {}
}
