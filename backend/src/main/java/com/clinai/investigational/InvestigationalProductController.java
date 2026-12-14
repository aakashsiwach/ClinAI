package com.clinai.investigational;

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
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api/v1/studies/{studyId}/investigational-products")
public class InvestigationalProductController {
 private final JdbcTemplate jdbc; private final StudyAccessService access; private final ObjectMapper mapper;
 public InvestigationalProductController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}

 @PostMapping @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> createProduct(@PathVariable UUID studyId,@Valid @RequestBody ProductRequest r,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"EDIT"); UUID actor=actor(auth.getName());
  UUID id=jdbc.queryForObject("INSERT INTO investigational_products(study_id,product_code,product_name,dosage_form,strength,unit_of_measure,created_by) VALUES(?,?,?,?,?,?,?) RETURNING id",UUID.class,studyId,r.productCode().trim(),r.productName().trim(),r.dosageForm(),r.strength(),r.unitOfMeasure().trim(),actor);
  audit(studyId,actor,"IP_PRODUCT_CREATED",id,Map.of("productCode",r.productCode()));
  return jdbc.queryForMap("SELECT * FROM investigational_products WHERE id=? AND study_id=?",id,studyId);
 }
 @GetMapping public List<Map<String,Object>> products(@PathVariable UUID studyId,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"READ");
  return jdbc.queryForList("SELECT p.*,count(DISTINCT l.id) lot_count FROM investigational_products p LEFT JOIN investigational_product_lots l ON l.product_id=p.id AND l.study_id=p.study_id WHERE p.study_id=? GROUP BY p.id ORDER BY p.product_code",studyId);
 }
 @PostMapping("/{productId}/lots") @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> createLot(@PathVariable UUID studyId,@PathVariable UUID productId,@Valid @RequestBody LotRequest r,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"EDIT"); product(studyId,productId);
  UUID id=jdbc.queryForObject("INSERT INTO investigational_product_lots(study_id,product_id,lot_number,expiry_date,storage_location) VALUES(?,?,?,?,?) RETURNING id",UUID.class,studyId,productId,r.lotNumber().trim(),r.expiryDate(),r.storageLocation());
  audit(studyId,actor(auth.getName()),"IP_LOT_CREATED",id,Map.of("productId",productId,"lotNumber",r.lotNumber()));
  return jdbc.queryForMap("SELECT * FROM investigational_product_lots WHERE id=? AND study_id=?",id,studyId);
 }
 @PostMapping("/transactions") @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> transact(@PathVariable UUID studyId,@Valid @RequestBody TransactionRequest r,Authentication auth){
  access.requireSiteAccess(studyId,r.siteId(),auth.getName(),"EDIT");
  String type=r.type().toUpperCase(Locale.ROOT);
  if(!Set.of("RECEIPT","DISPENSE","RETURN","DESTROY","ADJUSTMENT").contains(type))throw bad("Invalid transaction type");
  Map<String,Object> lot=lot(studyId,r.lotId()); UUID productId=(UUID)lot.get("product_id");
  if(!productId.equals(r.productId()))throw bad("Lot does not belong to product");
  requireSite(studyId,r.siteId()); if(r.participantId()!=null)requireParticipant(studyId,r.siteId(),r.participantId());
  if(Set.of("DISPENSE","RETURN").contains(type)&&r.participantId()==null)throw bad("Participant is required for dispense and return");
  if(r.transactionDate().isAfter(LocalDate.now()))throw bad("Transaction date cannot be in the future");
  BigDecimal current=balance(studyId,r.lotId(),r.siteId());
  BigDecimal delta=type.equals("RECEIPT")||type.equals("RETURN")?r.quantity():r.quantity().negate();
  if(type.equals("DISPENSE")||type.equals("DESTROY")||type.equals("ADJUSTMENT")){
   if(current.add(delta).compareTo(BigDecimal.ZERO)<0)throw new ResponseStatusException(HttpStatus.CONFLICT,"Transaction would make stock negative");
  }
  if(type.equals("RETURN")){
   BigDecimal dispensed=netParticipantDispensed(studyId,r.lotId(),r.siteId(),r.participantId());
   if(dispensed.compareTo(r.quantity())<0)throw new ResponseStatusException(HttpStatus.CONFLICT,"Return exceeds participant's outstanding dispensed quantity");
  }
  UUID actor=actor(auth.getName());
  UUID id=jdbc.queryForObject("INSERT INTO investigational_product_transactions(study_id,product_id,lot_id,site_id,participant_id,transaction_type,quantity,transaction_date,reference_code,reason,recorded_by) VALUES(?,?,?,?,?,?,?,?,?,?,?) RETURNING id",UUID.class,studyId,r.productId(),r.lotId(),r.siteId(),r.participantId(),type,r.quantity(),r.transactionDate(),r.referenceCode(),r.reason(),actor);
  audit(studyId,actor,"IP_TRANSACTION_RECORDED",id,Map.of("type",type,"quantity",r.quantity(),"lotId",r.lotId(),"siteId",r.siteId()));
  return jdbc.queryForMap("SELECT * FROM investigational_product_transactions WHERE id=? AND study_id=?",id,studyId);
 }
 @GetMapping("/stock") public List<Map<String,Object>> stock(@PathVariable UUID studyId,@RequestParam(required=false) UUID siteId,Authentication auth){
  if(siteId==null){access.requireAccess(studyId,auth.getName(),"READ");}else{access.requireSiteAccess(studyId,siteId,auth.getName(),"READ");}
  return jdbc.queryForList("""
   SELECT p.id product_id,p.product_code,p.product_name,l.id lot_id,l.lot_number,l.expiry_date,t.site_id,s.site_code,
    COALESCE(SUM(CASE WHEN t.transaction_type IN ('RECEIPT','RETURN') THEN t.quantity ELSE -t.quantity END),0) quantity_on_hand,
    p.unit_of_measure
   FROM investigational_products p JOIN investigational_product_lots l ON l.product_id=p.id AND l.study_id=p.study_id
   LEFT JOIN investigational_product_transactions t ON t.lot_id=l.id AND t.study_id=l.study_id
   LEFT JOIN trial_sites s ON s.id=t.site_id AND s.study_id=t.study_id
   WHERE p.study_id=? AND (?::uuid IS NULL OR t.site_id=?)
   GROUP BY p.id,l.id,t.site_id,s.site_code ORDER BY p.product_code,l.lot_number,s.site_code
   """,studyId,siteId,siteId);
 }
 @GetMapping("/transactions") public List<Map<String,Object>> transactions(@PathVariable UUID studyId,@RequestParam(required=false) UUID siteId,@RequestParam(required=false) UUID participantId,Authentication auth){
  if(siteId!=null){access.requireSiteAccess(studyId,siteId,auth.getName(),"READ");}else if(participantId!=null){UUID participantSite=jdbc.query("SELECT site_id FROM participants WHERE id=? AND study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,participantId,studyId);if(participantSite==null)throw bad("Participant not found in study");access.requireSiteAccess(studyId,participantSite,auth.getName(),"READ");}else{access.requireAccess(studyId,auth.getName(),"READ");}
  return jdbc.queryForList("SELECT t.*,p.product_code,p.product_name,l.lot_number,s.site_code FROM investigational_product_transactions t JOIN investigational_products p ON p.id=t.product_id AND p.study_id=t.study_id JOIN investigational_product_lots l ON l.id=t.lot_id AND l.study_id=t.study_id JOIN trial_sites s ON s.id=t.site_id AND s.study_id=t.study_id WHERE t.study_id=? AND (?::uuid IS NULL OR t.site_id=?) AND (?::uuid IS NULL OR t.participant_id=?) ORDER BY t.transaction_date DESC,t.created_at DESC",studyId,siteId,siteId,participantId,participantId);
 }
 private BigDecimal balance(UUID study,UUID lot,UUID site){return jdbc.queryForObject("SELECT COALESCE(SUM(CASE WHEN transaction_type IN ('RECEIPT','RETURN') THEN quantity ELSE -quantity END),0) FROM investigational_product_transactions WHERE study_id=? AND lot_id=? AND site_id=?",BigDecimal.class,study,lot,site);}
 private BigDecimal netParticipantDispensed(UUID study,UUID lot,UUID site,UUID participant){return jdbc.queryForObject("SELECT COALESCE(SUM(CASE WHEN transaction_type='DISPENSE' THEN quantity WHEN transaction_type='RETURN' THEN -quantity ELSE 0 END),0) FROM investigational_product_transactions WHERE study_id=? AND lot_id=? AND site_id=? AND participant_id=?",BigDecimal.class,study,lot,site,participant);}
 private Map<String,Object> product(UUID study,UUID id){try{return jdbc.queryForMap("SELECT * FROM investigational_products WHERE id=? AND study_id=?",id,study);}catch(org.springframework.dao.EmptyResultDataAccessException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Product not found");}}
 private Map<String,Object> lot(UUID study,UUID id){try{return jdbc.queryForMap("SELECT * FROM investigational_product_lots WHERE id=? AND study_id=?",id,study);}catch(org.springframework.dao.EmptyResultDataAccessException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Lot not found");}}
 private void requireSite(UUID study,UUID site){if(jdbc.queryForObject("SELECT count(*) FROM trial_sites WHERE id=? AND study_id=?",Integer.class,site,study)!=1)throw bad("Site not found in study");}
 private void requireParticipant(UUID study,UUID site,UUID participant){if(jdbc.queryForObject("SELECT count(*) FROM participants WHERE id=? AND site_id=? AND study_id=?",Integer.class,participant,site,study)!=1)throw bad("Participant does not belong to site and study");}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 private void audit(UUID study,UUID actor,String event,UUID id,Object data){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,'INVESTIGATIONAL_PRODUCT',?,?::jsonb)",study,actor,event,id,mapper.writeValueAsString(data));}catch(Exception e){throw new IllegalStateException("Audit write failed",e);}}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 public record ProductRequest(@NotBlank @Size(max=100) String productCode,@NotBlank @Size(max=200) String productName,@Size(max=100) String dosageForm,@Size(max=100) String strength,@NotBlank @Size(max=50) String unitOfMeasure){}
 public record LotRequest(@NotBlank @Size(max=100) String lotNumber,LocalDate expiryDate,@Size(max=200) String storageLocation){}
 public record TransactionRequest(@NotNull UUID productId,@NotNull UUID lotId,@NotNull UUID siteId,UUID participantId,@NotBlank String type,@NotNull @DecimalMin(value="0.001") BigDecimal quantity,@NotNull LocalDate transactionDate,@Size(max=100) String referenceCode,@Size(max=1000) String reason){}
}
