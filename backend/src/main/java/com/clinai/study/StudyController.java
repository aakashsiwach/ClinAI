package com.clinai.study;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/studies")
public class StudyController {
    private final StudyRepository studies;

    public StudyController(StudyRepository studies) {
        this.studies = studies;
    }

    @GetMapping
    public List<StudyResponse> list() {
        return studies.findAll().stream().map(StudyResponse::from).toList();
    }

    @GetMapping("/{id}")
    public StudyResponse get(@PathVariable UUID id) {
        return StudyResponse.from(findStudy(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public StudyResponse create(@Valid @RequestBody CreateStudyRequest request) {
        if (studies.existsByProtocolCode(request.protocolCode())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Protocol code already exists");
        }
        validateDates(request.startDate(), request.endDate());
        Study study = new Study(request.protocolCode(), request.title(), request.protocolVersion(),
                request.status(), request.startDate(), request.endDate());
        return StudyResponse.from(studies.save(study));
    }

    @PutMapping("/{id}")
    public StudyResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateStudyRequest request) {
        Study study = findStudy(id);
        validateDates(request.startDate(), request.endDate());
        study.update(request.title(), request.protocolVersion(), request.status(),
                request.startDate(), request.endDate());
        return StudyResponse.from(studies.save(study));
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
