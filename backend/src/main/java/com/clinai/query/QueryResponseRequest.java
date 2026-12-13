package com.clinai.query;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record QueryResponseRequest(@NotBlank @Size(max = 4000) String responseText) {}
