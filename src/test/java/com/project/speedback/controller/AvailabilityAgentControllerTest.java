package com.project.speedback.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.speedback.config.SecurityConfig;
import com.project.speedback.dto.AgentChatRequest;
import com.project.speedback.dto.AgentChatResponse;
import com.project.speedback.repository.TeamMemberRepository;
import com.project.speedback.service.AvailabilityAgentService;
import com.project.speedback.service.JwtService;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

@WebMvcTest(AvailabilityAgentController.class)
@Import(SecurityConfig.class)
class AvailabilityAgentControllerTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper objectMapper;
  @MockitoBean private AvailabilityAgentService agentService;
  @MockitoBean private JwtService jwtService;
  @MockitoBean private TeamMemberRepository teamMemberRepository;

  @Test
  void shouldRequireAuthentication() throws Exception {
    mockMvc
        .perform(
            post("/api/agent/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Find a slot for me and Riju\"}"))
        .andExpect(status().isUnauthorized());
    verifyNoInteractions(agentService);
  }

  @Test
  void shouldUseAuthenticatedIdentityAndReturnReply() throws Exception {
    when(agentService.chat(new AgentChatRequest("Find a slot for me and Riju"), "me"))
        .thenReturn(new AgentChatResponse("You are both available in slot 3."));

    mockMvc
        .perform(
            post("/api/agent/chat")
                .with(user("me"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Find a slot for me and Riju\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.reply").value("You are both available in slot 3."));
  }

  @ParameterizedTest
  @MethodSource("invalidRequests")
  void shouldRejectInvalidInput(AgentChatRequest request) throws Exception {
    mockMvc
        .perform(
            post("/api/agent/chat")
                .with(user("me"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(agentService);
  }

  static Iterable<AgentChatRequest> invalidRequests() {
    return Arrays.asList(
        new AgentChatRequest(null),
        new AgentChatRequest(" "),
        new AgentChatRequest("x".repeat(1001)));
  }

  @Test
  void shouldReturnServiceUnavailableWhenDisabled() throws Exception {
    when(agentService.chat(any(), eq("me")))
        .thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Agent disabled"));

    mockMvc
        .perform(
            post("/api/agent/chat")
                .with(user("me"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Find a slot for me and Riju\"}"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.error").value("Agent disabled"));
  }

  @Test
  void shouldReturnProviderFailureAs502WithoutAnErrorDispatch() throws Exception {
    when(agentService.chat(any(), eq("me")))
        .thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI provider failed"));

    mockMvc
        .perform(
            post("/api/agent/chat")
                .with(user("me"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Find a slot for me and Riju\"}"))
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.error").value("AI provider failed"))
        .andExpect(
            result ->
                org.junit.jupiter.api.Assertions.assertNull(
                    result.getResponse().getErrorMessage()));
  }
}
