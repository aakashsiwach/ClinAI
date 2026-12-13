package com.clinai.storageexcursion;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/product-storage-excursions")
public class ProductStorageExcursionController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public ProductStorageExcursionController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 private ResponseStatusException bad(){return new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid status or request");}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> create(@PathVariable UUID studyId,@RequestBody Item r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");return jdbc.queryForMap("INSERT INTO product_storage_excursions(study_id,lot_id,site_id,detected_at,temperature_c,permitted_min_c,permitted_max_c,duration_minutes,recorded_by) SELECT ?,l.id,s.id,?,?,?,?,?,u.id FROM investigational_product_lots l,trial_sites s,app_users u WHERE l.id=? AND l.study_id=? AND s.id=? AND s.study_id=? AND lower(u.email)=lower(?) RETURNING *",studyId,r.detectedAt(),r.temperature(),r.min(),r.max(),r.duration(),r.lotId(),studyId,r.siteId(),studyId,a.getName());}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM product_storage_excursions WHERE study_id=? ORDER BY detected_at DESC",studyId);}
@PatchMapping("/{id}/disposition") public Map<String,Object> disposition(@PathVariable UUID studyId,@PathVariable UUID id,@RequestBody Decision r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");if(!Set.of("QUARANTINED","RELEASED","DESTROYED").contains(r.disposition()))throw bad();jdbc.update("UPDATE product_storage_excursions SET disposition=?,assessment=?,reviewed_by=(SELECT id FROM app_users WHERE lower(email)=lower(?)),reviewed_at=now() WHERE id=? AND study_id=?",r.disposition(),r.assessment(),a.getName(),id,studyId);return jdbc.queryForMap("SELECT * FROM product_storage_excursions WHERE id=? AND study_id=?",id,studyId);}
public record Item(UUID lotId,UUID siteId,java.time.OffsetDateTime detectedAt,java.math.BigDecimal temperature,java.math.BigDecimal min,java.math.BigDecimal max,Integer duration){} public record Decision(String disposition,String assessment){}
}
