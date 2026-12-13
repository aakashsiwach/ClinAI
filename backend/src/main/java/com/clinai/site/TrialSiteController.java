package com.clinai.site;
import com.clinai.security.StudyAccessService;import jakarta.validation.Valid;import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;import org.springframework.security.core.Authentication;import org.springframework.web.bind.annotation.*;import org.springframework.web.server.ResponseStatusException;import java.util.*;
@RestController @RequestMapping("/api/v1/studies/{studyId}/sites") public class TrialSiteController {
private final TrialSiteRepository sites;private final StudyAccessService access;public TrialSiteController(TrialSiteRepository s,StudyAccessService a){sites=s;access=a;}
@GetMapping public List<SiteResponse> list(@PathVariable UUID studyId,Authentication auth){access.requireAccess(studyId,auth.getName(),"READ");return sites.findByStudyId(studyId).stream().map(SiteResponse::from).toList();}
@PostMapping @ResponseStatus(HttpStatus.CREATED) public SiteResponse create(@PathVariable UUID studyId,@Valid @RequestBody SiteRequest q,Authentication auth){
access.requireAccess(studyId,auth.getName(),"EDIT");if(sites.existsByStudyIdAndSiteCode(studyId,q.siteCode()))throw new ResponseStatusException(HttpStatus.CONFLICT,"Site code already exists");
return SiteResponse.from(sites.save(new TrialSite(studyId,q.siteCode(),q.name(),q.countryCode(),q.timezone())));}
public record SiteRequest(@NotBlank @Size(max=50)String siteCode,@NotBlank @Size(max=200)String name,@Size(min=2,max=2)String countryCode,String timezone){}
public record SiteResponse(UUID id,UUID studyId,String siteCode,String name,String countryCode,String timezone){static SiteResponse from(TrialSite s){return new SiteResponse(s.getId(),s.getStudyId(),s.getSiteCode(),s.getName(),s.getCountryCode(),s.getTimezone());}}
}