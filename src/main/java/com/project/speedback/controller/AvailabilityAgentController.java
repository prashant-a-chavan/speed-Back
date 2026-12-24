package com.project.speedback.controller;

import com.project.speedback.dto.AgentChatRequest;
import com.project.speedback.dto.AgentChatResponse;
import com.project.speedback.service.AvailabilityAgentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/agent")
@Tag(name = "Availability Agent", description = "Read-only assistant for shared feedback slots")
public class AvailabilityAgentController {

  private final AvailabilityAgentService agentService;

  public AvailabilityAgentController(AvailabilityAgentService agentService) {
    this.agentService = agentService;
  }

  @PostMapping("/chat")
  @Operation(summary = "Ask for common free slots with a teammate named in the message")
  public AgentChatResponse chat(@Valid @RequestBody AgentChatRequest request, Principal principal) {
    return agentService.chat(request, principal.getName());
  }
}
