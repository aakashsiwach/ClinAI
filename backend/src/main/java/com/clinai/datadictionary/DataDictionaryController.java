package com.clinai.datadictionary;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/data-dictionary")
public class DataDictionaryController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public DataDictionaryController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> create(@PathVariable UUID studyId,@RequestBody Request r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");try{return jdbc.queryForMap("INSERT INTO study_data_dictionary(study_id,domain_code,variable_name,label,data_type,unit,controlled_values,definition,version,created_by) VALUES(?,?,?,?,?,?,?::jsonb,?,?,(SELECT id FROM app_users WHERE lower(email)=lower(?))) RETURNING *",studyId,r.domain(),r.variable(),r.label(),r.type(),r.unit(),r.valuesJson()==null?"[]":r.valuesJson(),r.definition(),r.version()==null?1:r.version(),a.getName());}catch(org.springframework.dao.DuplicateKeyException e){throw new ResponseStatusException(HttpStatus.CONFLICT,"Variable version already exists");}}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam(required=false) String domain,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM study_data_dictionary WHERE study_id=? AND (?::text IS NULL OR domain_code=?) ORDER BY domain_code,variable_name,version DESC",studyId,domain,domain);}
@PatchMapping("/{id}/retire") public Map<String,Object> retire(@PathVariable UUID studyId,@PathVariable UUID id,Authentication a){access.requireAccess(studyId,a.getName(),"ADMIN");jdbc.update("UPDATE study_data_dictionary SET status='RETIRED' WHERE id=? AND study_id=?",id,studyId);return jdbc.queryForMap("SELECT * FROM study_data_dictionary WHERE id=? AND study_id=?",id,studyId);}
public record Request(String domain,String variable,String label,String type,String unit,String valuesJson,String definition,Integer version){}
}
