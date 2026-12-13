package com.clinai.coding;

import com.clinai.security.StudyAccessService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.regex.Pattern;

@RestController
@Transactional
@RequestMapping("/api/v1/studies/{studyId}/medical-coding")
public class MedicalCodingController {
    private static final Set<String> SYSTEMS = Set.of("MEDDRA", "WHO_DRUG");
    private static final Set<String> SOURCE_TYPES = Set.of("ADVERSE_EVENT", "MEDICATION");
    private final JdbcTemplate jdbc;
    private final StudyAccessService access;

    public MedicalCodingController(JdbcTemplate jdbc, StudyAccessService access) {
        this.jdbc = jdbc;
        this.access = access;
    }

    @PostMapping("/dictionaries")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String,Object> createDictionary(@PathVariable UUID studyId,
            @Valid @RequestBody DictionaryRequest request, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "EDIT");
        requireSystem(request.codeSystem());
        return jdbc.queryForMap("""
            INSERT INTO coding_dictionaries(study_id,code_system,dictionary_version,source_description,imported_by)
            VALUES (?,?,?,?,(SELECT id FROM app_users WHERE lower(email)=lower(?)))
            RETURNING id,study_id,code_system,dictionary_version,source_description,is_active,imported_at
            """, studyId, request.codeSystem(), request.dictionaryVersion(),
                request.sourceDescription(), auth.getName());
    }

    @PostMapping("/dictionaries/{dictionaryId}/terms")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String,Object> addTerm(@PathVariable UUID studyId, @PathVariable UUID dictionaryId,
            @Valid @RequestBody TermRequest request, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "EDIT");
        requireDictionary(studyId, dictionaryId);
        return jdbc.queryForMap("""
            INSERT INTO coding_terms(study_id,dictionary_id,term_code,preferred_term,synonyms)
            VALUES (?,?,?,?,?)
            RETURNING id,study_id,dictionary_id,term_code,preferred_term,synonyms,created_at
            """, studyId, dictionaryId, request.termCode(), request.preferredTerm(),
                request.synonyms().toArray(String[]::new));
    }

    @GetMapping("/dictionaries")
    public List<Map<String,Object>> dictionaries(@PathVariable UUID studyId, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "READ");
        return jdbc.queryForList("""
            SELECT id,code_system,dictionary_version,source_description,is_active,imported_at
            FROM coding_dictionaries WHERE study_id=? ORDER BY imported_at DESC
            """, studyId);
    }

    @GetMapping("/dictionaries/{dictionaryId}/terms")
    public List<Map<String,Object>> searchTerms(@PathVariable UUID studyId, @PathVariable UUID dictionaryId,
            @RequestParam @NotBlank @Size(max=200) String q, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "READ");
        requireDictionary(studyId, dictionaryId);
        String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
        return jdbc.queryForList("""
            SELECT id,term_code,preferred_term,synonyms FROM coding_terms
            WHERE study_id=? AND dictionary_id=?
              AND (lower(preferred_term) LIKE ? OR EXISTS
                   (SELECT 1 FROM unnest(synonyms) s WHERE lower(s) LIKE ?))
            ORDER BY preferred_term LIMIT 50
            """, studyId, dictionaryId, pattern, pattern);
    }

    @PostMapping("/suggestions")
    @ResponseStatus(HttpStatus.CREATED)
    public List<Map<String,Object>> suggest(@PathVariable UUID studyId,
            @Valid @RequestBody SuggestionRequest request, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "REVIEW");
        requireSystem(request.codeSystem());
        if (!SOURCE_TYPES.contains(request.sourceType()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "sourceType must be ADVERSE_EVENT or MEDICATION");
        if (request.participantId() != null && !exists(
                "SELECT 1 FROM participants WHERE id=? AND study_id=?", request.participantId(), studyId))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Participant does not belong to this study");
        Map<String,Object> dictionary;
        try {
            dictionary = jdbc.queryForMap("""
                SELECT id FROM coding_dictionaries WHERE id=? AND study_id=?
                  AND code_system=? AND is_active=true
                """, request.dictionaryId(), studyId, request.codeSystem());
        } catch (EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Active dictionary not found for this study and code system");
        }

        String input = normalize(request.sourceText());
        if (input.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "sourceText must contain searchable letters or digits");
        UUID dictionaryId = (UUID) dictionary.get("id");
        List<Map<String,Object>> terms = jdbc.queryForList("""
            SELECT id,term_code,preferred_term,
              EXISTS (SELECT 1 FROM unnest(synonyms) s
                WHERE regexp_replace(lower(s),'[^a-z0-9]','','g')=?) AS synonym_match
            FROM coding_terms
            WHERE study_id=? AND dictionary_id=? ORDER BY preferred_term LIMIT 10000
            """, input, studyId, dictionaryId);
        List<Candidate> candidates = new ArrayList<>();
        for (Map<String,Object> term : terms) {
            String preferred = normalize((String) term.get("preferred_term"));
            if (input.equals(preferred)) candidates.add(new Candidate(term, "EXACT", 1.0));
            else {
                boolean synonym = Boolean.TRUE.equals(term.get("synonym_match"));
                if (synonym) candidates.add(new Candidate(term, "SYNONYM", 0.95));
                else if (preferred.startsWith(input) || input.startsWith(preferred))
                    candidates.add(new Candidate(term, "PREFIX", 0.80));
                else if (preferred.contains(input) || input.contains(preferred))
                    candidates.add(new Candidate(term, "CONTAINS", 0.65));
            }
        }
        candidates.sort(Comparator.comparingDouble(Candidate::score).reversed()
            .thenComparing(c -> String.valueOf(c.term().get("preferred_term"))));
        List<Map<String,Object>> result = new ArrayList<>();
        for (Candidate candidate : candidates.stream().limit(5).toList()) {
            UUID suggestionId = jdbc.queryForObject("""
                INSERT INTO coding_suggestions(study_id,participant_id,source_type,source_text,code_system,
                  dictionary_id,candidate_term_id,match_method,match_score,created_by)
                VALUES (?,?,?,?,?,?,?,?,?,(SELECT id FROM app_users WHERE lower(email)=lower(?)))
                RETURNING id
                """, UUID.class, studyId, request.participantId(), request.sourceType(), request.sourceText(),
                request.codeSystem(), dictionaryId, candidate.term().get("id"), candidate.method(),
                candidate.score(), auth.getName());
            Map<String,Object> row = new LinkedHashMap<>();
            row.put("suggestionId", suggestionId);
            row.put("termCode", candidate.term().get("term_code"));
            row.put("preferredTerm", candidate.term().get("preferred_term"));
            row.put("matchMethod", candidate.method());
            row.put("matchScore", candidate.score());
            row.put("decision", "PENDING");
            result.add(row);
        }
        return result;
    }

    @PostMapping("/suggestions/{suggestionId}/decision")
    public Map<String,Object> decide(@PathVariable UUID studyId, @PathVariable UUID suggestionId,
            @Valid @RequestBody DecisionRequest request, Authentication auth) {
        access.requireAccess(studyId, auth.getName(), "REVIEW");
        if (!Set.of("APPROVED", "REJECTED", "MODIFIED").contains(request.decision()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "decision must be APPROVED, REJECTED or MODIFIED");
        if (request.reason().isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A decision reason is required");
        Map<String,Object> before;
        try {
            before = jdbc.queryForMap("SELECT * FROM coding_suggestions WHERE id=? AND study_id=?",
                suggestionId, studyId);
        } catch (EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Coding suggestion not found");
        }
        if (!"PENDING".equals(before.get("decision")))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Coding suggestion has already been decided");
        UUID selectedTerm = null;
        if ("APPROVED".equals(request.decision())) selectedTerm = (UUID) before.get("candidate_term_id");
        if ("MODIFIED".equals(request.decision())) {
            if (request.selectedTermId() == null)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "selectedTermId is required for MODIFIED");
            if (!exists("SELECT 1 FROM coding_terms WHERE id=? AND study_id=? AND dictionary_id=?",
                    request.selectedTermId(), studyId, before.get("dictionary_id")))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selected term must belong to the same study dictionary");
            selectedTerm = request.selectedTermId();
        }
        jdbc.update("""
            UPDATE coding_suggestions SET decision=?,decided_term_id=?,decision_reason=?,
              decided_by=(SELECT id FROM app_users WHERE lower(email)=lower(?)),decided_at=now()
            WHERE id=? AND study_id=? AND decision='PENDING'
            """, request.decision(), selectedTerm, request.reason(), auth.getName(), suggestionId, studyId);
        jdbc.update("""
            INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json,reason)
            VALUES (?,(SELECT id FROM app_users WHERE lower(email)=lower(?)),?,'CODING_SUGGESTION',?,
              jsonb_build_object('decision',?,'selectedTermId',?::text),?)
            """, studyId, auth.getName(), "CODING_" + request.decision(), suggestionId,
                request.decision(), selectedTerm, request.reason());
        return jdbc.queryForMap("""
            SELECT id,source_type,source_text,code_system,candidate_term_id,match_method,match_score,
              decision,decided_term_id,decision_reason,decided_by,decided_at
            FROM coding_suggestions WHERE id=? AND study_id=?
            """, suggestionId, studyId);
    }

    private boolean exists(String sql, Object... args) {
        return Boolean.TRUE.equals(jdbc.query(sql,
                (org.springframework.jdbc.core.ResultSetExtractor<Boolean>) rs -> rs.next(), args));
    }

    private void requireDictionary(UUID studyId, UUID dictionaryId) {
        if (!exists("SELECT 1 FROM coding_dictionaries WHERE id=? AND study_id=?", dictionaryId, studyId))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Dictionary not found");
    }
    private void requireSystem(String system) {
        if (!SYSTEMS.contains(system))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "codeSystem must be MEDDRA or WHO_DRUG");
    }
    private static String normalize(String value) {
        return Pattern.compile("[^\\p{Alnum}]").matcher(value.toLowerCase(Locale.ROOT)).replaceAll("");
    }
    private record Candidate(Map<String,Object> term, String method, double score) {}
    public record DictionaryRequest(@NotBlank @Size(max=30) String codeSystem,
        @NotBlank @Size(max=50) String dictionaryVersion, @NotBlank @Size(max=500) String sourceDescription) {}
    public record TermRequest(@NotBlank @Size(max=100) String termCode,
        @NotBlank @Size(max=500) String preferredTerm,
        @Size(max=30) List<@NotBlank @Size(max=500) String> synonyms) {
        public TermRequest { synonyms = synonyms == null ? List.of() : List.copyOf(synonyms); }
    }
    public record SuggestionRequest(@NotNull UUID dictionaryId, @NotBlank @Size(max=1000) String sourceText,
        @NotBlank String sourceType, @NotBlank String codeSystem, UUID participantId) {}
    public record DecisionRequest(@NotBlank String decision, UUID selectedTermId,
        @NotBlank @Size(max=1000) String reason) {}
}
