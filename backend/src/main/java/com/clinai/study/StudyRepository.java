package com.clinai.study;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface StudyRepository extends JpaRepository<Study, UUID> {
    boolean existsByProtocolCode(String protocolCode);
}
