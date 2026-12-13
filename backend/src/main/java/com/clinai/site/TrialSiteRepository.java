package com.clinai.site;
import org.springframework.data.jpa.repository.JpaRepository;import java.util.*;
public interface TrialSiteRepository extends JpaRepository<TrialSite,UUID>{List<TrialSite> findByStudyId(UUID studyId);boolean existsByStudyIdAndSiteCode(UUID studyId,String siteCode);}