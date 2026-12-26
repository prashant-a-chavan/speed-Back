package com.project.speedback.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AgentChatRequest(@NotBlank @Size(max = 1000) String message) {}
