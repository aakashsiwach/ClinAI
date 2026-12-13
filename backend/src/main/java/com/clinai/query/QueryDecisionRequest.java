package com.clinai.query;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record QueryDecisionRequest(@NotBlank @Size(max = 2000) String reason) {}
