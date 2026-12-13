package com.clinai.query;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record DataQueryRequest(
    @NotNull UUID participantId,
    UUID visitId,
    UUID validationResultId,
    @NotBlank @Size(max = 200) String title,
    @NotBlank @Size(max = 4000) String description,
    @NotBlank String severity,
    UUID assignedTo
) {}
