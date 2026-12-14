package com.clinai.participant;
import com.clinai.security.StudyAccessService;import com.clinai.site.TrialSiteRepository;import jakarta.validation.Valid;import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;import org.springframework.security.core.Authentication;import org.springframework.web.bind.annotation.*;import org.springframework.web.server.ResponseStatusException;import java.time.LocalDate;import java.util.*;
@RestController @RequestMapping("/api/v1/studies/{studyId}/participants") public class ParticipantController {
private final ParticipantRepository participants;private final TrialSiteRepository sites;private final StudyAccessService access;
public ParticipantController(ParticipantRepository p,TrialSiteRepository s,StudyAccessService a){participants=p;sites=s;access=a;}
@GetMapping public List<ParticipantResponse> list(@PathVariable UUID studyId,@RequestParam(required=false)UUID siteId,Authentication auth){
if(siteId==null){access.requireAccess(studyId,auth.getName(),"READ");}else{access.requireSiteAccess(studyId,siteId,auth.getName(),"READ");}var rows=siteId==null?participants.findByStudyId(studyId):participants.findByStudyIdAndSiteId(studyId,siteId);return rows.stream().map(ParticipantResponse::from).toList();}
@PostMapping @ResponseStatus(HttpStatus.CREATED) public ParticipantResponse create(@PathVariable UUID studyId,@Valid @RequestBody CreateRequest q,Authentication auth){
access.requireSiteAccess(studyId,q.siteId(),auth.getName(),"EDIT");var site=sites.findById(q.siteId()).orElseThrow(()->new ResponseStatusException(HttpStatus.BAD_REQUEST,"Site not found"));
if(!site.getStudyId().equals(studyId))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Site does not belong to this study");
if(participants.existsByStudyIdAndParticipantCode(studyId,q.participantCode()))throw new ResponseStatusException(HttpStatus.CONFLICT,"Participant code already exists");
if(q.consentedOn()!=null&&q.enrolledOn()!=null&&q.enrolledOn().isBefore(q.consentedOn()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Enrollment cannot precede consent");
return ParticipantResponse.from(participants.save(new Participant(studyId,q.siteId(),q.participantCode(),q.status(),q.consentedOn(),q.enrolledOn())));}
public record CreateRequest(@NotNull UUID siteId,@NotBlank @Size(max=80)String participantCode,ParticipantStatus status,LocalDate consentedOn,LocalDate enrolledOn){}
public record ParticipantResponse(UUID id,UUID studyId,UUID siteId,String participantCode,ParticipantStatus status,LocalDate consentedOn,LocalDate enrolledOn){
static ParticipantResponse from(Participant p){return new ParticipantResponse(p.getId(),p.getStudyId(),p.getSiteId(),p.getParticipantCode(),p.getStatus(),p.getConsentedOn(),p.getEnrolledOn());}}
}