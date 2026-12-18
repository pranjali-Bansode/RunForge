package com.runforge.backend.jobs;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RefinementRequest(@NotBlank @Size(max = 2000) String instructions) { }
