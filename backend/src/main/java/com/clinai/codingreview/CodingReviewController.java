package com.clinai.codingreview;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/coding-reviews")
public class CodingReviewController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public CodingReviewController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> create(@PathVariable UUID studyId,@RequestBody Request r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");return jdbc.queryForMap("INSERT INTO medical_coding_reviews(study_id,source_entity_type,source_entity_id,terminology,dictionary_version,source_term,selected_code,selected_term,decision,rationale,reviewed_by) VALUES(?,?,?,?,?,?,?,?,?,?,(SELECT id FROM app_users WHERE lower(email)=lower(?))) RETURNING *",studyId,r.entityType(),r.entityId(),r.terminology(),r.dictionaryVersion(),r.sourceTerm(),r.code(),r.term(),r.decision(),r.rationale(),a.getName());}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam(required=false) UUID sourceEntityId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM medical_coding_reviews WHERE study_id=? AND (?::uuid IS NULL OR source_entity_id=?) ORDER BY reviewed_at DESC",studyId,sourceEntityId,sourceEntityId);}
public record Request(String entityType,UUID entityId,String terminology,String dictionaryVersion,String sourceTerm,String code,String term,String decision,String rationale){}
}
