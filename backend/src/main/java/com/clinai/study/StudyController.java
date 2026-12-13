package com.clinai.study;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/studies")
public class StudyController {
    private final StudyRepository studies;
    private final JdbcTemplate jdbc;

    public StudyController(StudyRepository studies, JdbcTemplate jdbc) {
        this.studies = studies;
        this.jdbc = jdbc;
    }

    @GetMapping
    public List<StudyResponse> list(Authentication auth) {
        return jdbc.query("""
            SELECT DISTINCT s.id, s.protocol_code, s.title, s.protocol_version,
                   s.status, s.start_date, s.end_date
            FROM studies s
            WHERE EXISTS (
                SELECT 1 FROM app_users u
                JOIN user_roles ur ON ur.user_id=u.id
                JOIN roles r ON r.id=ur.role_id
                WHERE lower(u.email)=lower(?) AND u.is_active=true AND r.name='ADMIN'
            )
            OR EXISTS (
                SELECT 1 FROM study_user_access a
                JOIN app_users u ON u.id=a.user_id
                WHERE a.study_id=s.id AND lower(u.email)=lower(?) AND u.is_active=true
            )
            ORDER BY s.protocol_code
            """, (rs, row) -> new StudyResponse(
                rs.getObject("id", UUID.class),
                rs.getString("protocol_code"),
                rs.getString("title"),
                rs.getString("protocol_version"),
                StudyStatus.valueOf(rs.getString("status")),
                rs.getObject("start_date", LocalDate.class),
                rs.getObject("end_date", LocalDate.class)
            ), auth.getName(), auth.getName());
    }

    @GetMapping("/{id}")
    public StudyResponse get(@PathVariable UUID id, Authentication auth) {
        requireAccess(id, auth, "READ");
        return StudyResponse.from(findStudy(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public StudyResponse create(@Valid @RequestBody CreateStudyRequest request, Authentication auth) {
        requirePlatformAdmin(auth);
        if (studies.existsByProtocolCode(request.protocolCode())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Protocol code already exists");
        }
        validateDates(request.startDate(), request.endDate());
        Study study = new Study(request.protocolCode(), request.title(), request.protocolVersion(),
                request.status(), request.startDate(), request.endDate());
        return StudyResponse.from(studies.save(study));
    }

    @PutMapping("/{id}")
    public StudyResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateStudyRequest request,
                                Authentication auth) {
        requireAccess(id, auth, "EDIT");
        Study study = findStudy(id);
        validateDates(request.startDate(), request.endDate());
        study.update(request.title(), request.protocolVersion(), request.status(),
                request.startDate(), request.endDate());
        return StudyResponse.from(studies.save(study));
    }

    private void requireAccess(UUID studyId, Authentication auth, String level) {
        Integer admin = jdbc.queryForObject("""
            SELECT count(*) FROM app_users u
            JOIN user_roles ur ON ur.user_id=u.id
            JOIN roles r ON r.id=ur.role_id
            WHERE lower(u.email)=lower(?) AND u.is_active=true AND r.name='ADMIN'
            """, Integer.class, auth.getName());
        if (admin != null && admin > 0) return;
        Integer granted = jdbc.queryForObject("""
            SELECT count(*) FROM study_user_access a
            JOIN app_users u ON u.id=a.user_id
            WHERE a.study_id=? AND lower(u.email)=lower(?) AND u.is_active=true
              AND (a.access_level='ADMIN'
                OR (a.access_level='EDIT' AND ? IN ('READ','EDIT'))
                OR (a.access_level='REVIEW' AND ? IN ('READ','REVIEW'))
                OR (a.access_level='READ' AND ?='READ'))
            """, Integer.class, studyId, auth.getName(), level, level, level);
        if (granted == null || granted == 0) {
            throw new org.springframework.security.access.AccessDeniedException("No access to this study");
        }
    }

    private void requirePlatformAdmin(Authentication auth) {
        Integer admin = jdbc.queryForObject("""
            SELECT count(*) FROM app_users u
            JOIN user_roles ur ON ur.user_id=u.id
            JOIN roles r ON r.id=ur.role_id
            WHERE lower(u.email)=lower(?) AND u.is_active=true AND r.name='ADMIN'
            """, Integer.class, auth.getName());
        if (admin == null || admin == 0) {
            throw new org.springframework.security.access.AccessDeniedException("Platform administrator role required");
        }
    }

    private Study findStudy(UUID id) {
        return studies.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Study not found"));
    }

    private void validateDates(LocalDate start, LocalDate end) {
        if (start != null && end != null && end.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "endDate must be on or after startDate");
        }
    }

    public record CreateStudyRequest(
            @NotBlank @Size(max = 100) String protocolCode,
            @NotBlank @Size(max = 255) String title,
            @NotBlank @Size(max = 50) String protocolVersion,
            StudyStatus status,
            LocalDate startDate,
            LocalDate endDate) {}

    public record UpdateStudyRequest(
            @NotBlank @Size(max = 255) String title,
            @NotBlank @Size(max = 50) String protocolVersion,
            @NotNull StudyStatus status,
            LocalDate startDate,
            LocalDate endDate) {}

    public record StudyResponse(UUID id, String protocolCode, String title,
                                String protocolVersion, StudyStatus status,
                                LocalDate startDate, LocalDate endDate) {
        static StudyResponse from(Study s) {
            return new StudyResponse(s.getId(), s.getProtocolCode(), s.getTitle(),
                    s.getProtocolVersion(), s.getStatus(), s.getStartDate(), s.getEndDate());
        }
    }
}
