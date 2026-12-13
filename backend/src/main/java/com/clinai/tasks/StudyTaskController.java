package com.clinai.tasks;
import com.clinai.security.StudyAccessService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/tasks")
public class StudyTaskController {
 private final JdbcTemplate jdbc; private final StudyAccessService access; private final ObjectMapper mapper;
 public StudyTaskController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 private void audit(UUID study,UUID actor,String action,String entity,UUID id,Object payload){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,?,?,?::jsonb)",study,actor,action,entity,id,mapper.writeValueAsString(payload));}catch(Exception e){throw new IllegalStateException("Audit write failed",e);}}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) @Transactional public Map<String,Object> create(@PathVariable UUID studyId,@Valid @RequestBody TaskRequest r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");UUID actor=actor(a.getName());UUID id=jdbc.queryForObject("INSERT INTO study_tasks(study_id,title,description,assigned_to,due_date,priority,created_by) VALUES(?,?,?,?,?,?,?) RETURNING id",UUID.class,studyId,r.title(),r.description(),r.assignedTo(),r.dueDate(),r.priority()==null?"MEDIUM":r.priority(),actor);if(r.assignedTo()!=null)jdbc.update("INSERT INTO study_notifications(study_id,recipient_id,notification_type,message,related_entity_type,related_entity_id) VALUES(?,?,'TASK_ASSIGNED',?,'STUDY_TASK',?)",studyId,r.assignedTo(),"Task assigned: "+r.title(),id);audit(studyId,actor,"STUDY_TASK_CREATED","STUDY_TASK",id,Map.of("title",r.title()));return jdbc.queryForMap("SELECT * FROM study_tasks WHERE id=?",id);}
 @GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam(required=false) UUID assignedTo,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM study_tasks WHERE study_id=? AND (?::uuid IS NULL OR assigned_to=?) ORDER BY due_date NULLS LAST,created_at DESC",studyId,assignedTo,assignedTo);}
 @PatchMapping("/{id}/status") @Transactional public Map<String,Object> status(@PathVariable UUID studyId,@PathVariable UUID id,@RequestBody Status r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");if(!Set.of("OPEN","IN_PROGRESS","COMPLETED","CANCELLED").contains(r.status()))throw bad("Invalid task status");jdbc.update("UPDATE study_tasks SET status=?,updated_at=now() WHERE id=? AND study_id=?",r.status(),id,studyId);audit(studyId,actor(a.getName()),"STUDY_TASK_STATUS_CHANGED","STUDY_TASK",id,Map.of("status",r.status()));return jdbc.queryForMap("SELECT * FROM study_tasks WHERE id=? AND study_id=?",id,studyId);}
 @GetMapping("/notifications") public List<Map<String,Object>> notifications(@PathVariable UUID studyId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM study_notifications WHERE study_id=? AND recipient_id=(SELECT id FROM app_users WHERE lower(email)=lower(?)) ORDER BY created_at DESC",studyId,a.getName());}
 @PatchMapping("/notifications/{id}/read") @Transactional public void read(@PathVariable UUID studyId,@PathVariable UUID id,Authentication a){access.requireAccess(studyId,a.getName(),"READ");jdbc.update("UPDATE study_notifications SET read_at=now() WHERE id=? AND study_id=? AND recipient_id=(SELECT id FROM app_users WHERE lower(email)=lower(?))",id,studyId,a.getName());}
 public record TaskRequest(@NotBlank String title,String description,UUID assignedTo,java.time.LocalDate dueDate,String priority){} public record Status(String status){}

}
