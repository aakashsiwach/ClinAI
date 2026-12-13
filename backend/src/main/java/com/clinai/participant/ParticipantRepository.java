package com.clinai.participant;
import org.springframework.data.jpa.repository.JpaRepository;import java.util.*;
public interface ParticipantRepository extends JpaRepository<Participant,UUID>{List<Participant> findByStudyId(UUID studyId);List<Participant> findByStudyIdAndSiteId(UUID studyId,UUID siteId);boolean existsByStudyIdAndParticipantCode(UUID studyId,String code);}