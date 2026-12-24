package com.project.speedback.service;

import com.project.speedback.config.SlotConfiguration;
import com.project.speedback.dto.AgentChatRequest;
import com.project.speedback.dto.AgentChatResponse;
import com.project.speedback.entity.TeamMember;
import com.project.speedback.repository.BookingRepository;
import com.project.speedback.repository.TeamMemberRepository;
import dev.langchain4j.exception.LangChain4jException;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.output.TokenUsage;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.Result;
import dev.langchain4j.service.tool.ToolArgumentsErrorHandler;
import dev.langchain4j.service.tool.ToolExecutionErrorHandler;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

@Slf4j
@Service
public class AvailabilityAgentService {

  private final ObjectProvider<ChatModel> chatModelProvider;
  private final TeamMemberRepository teamMemberRepository;
  private final BookingRepository bookingRepository;
  private final SlotConfiguration slotConfiguration;

  public AvailabilityAgentService(
      ObjectProvider<ChatModel> chatModelProvider,
      TeamMemberRepository teamMemberRepository,
      BookingRepository bookingRepository,
      SlotConfiguration slotConfiguration) {
    this.chatModelProvider = chatModelProvider;
    this.teamMemberRepository = teamMemberRepository;
    this.bookingRepository = bookingRepository;
    this.slotConfiguration = slotConfiguration;
  }

  public AgentChatResponse chat(AgentChatRequest request, String username) {
    String requestId = UUID.randomUUID().toString();
    String previousRequestId = MDC.get("agentRequestId");
    MDC.put("agentRequestId", requestId);
    long startedAt = System.nanoTime();
    boolean completed = false;
    log.info(
        "Availability chat started: requestId={}, messageLength={}",
        requestId,
        request.message().length());
    try {
      AgentChatResponse response = executeChat(request, username, requestId);
      completed = true;
      return response;
    } finally {
      log.info(
          "Availability chat finished: requestId={}, outcome={}, elapsedMs={}",
          requestId,
          completed ? "success" : "failed",
          (System.nanoTime() - startedAt) / 1_000_000);
      if (previousRequestId == null) {
        MDC.remove("agentRequestId");
      } else {
        MDC.put("agentRequestId", previousRequestId);
      }
    }
  }

  private AgentChatResponse executeChat(
      AgentChatRequest request, String username, String requestId) {
    ChatModel chatModel = chatModelProvider.getIfAvailable();
    if (chatModel == null) {
      log.warn("Availability chat rejected: requestId={}, reason=agent_disabled", requestId);
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "The availability agent is not enabled.");
    }

    TeamMember member =
        teamMemberRepository
            .findByUsernameIgnoreCase(username)
            .orElseThrow(
                () -> {
                  log.warn("Availability identity lookup failed: requestId={}", requestId);
                  return new AccessDeniedException("Authenticated team member not found.");
                });

    // Bind the logged-in identity in Java; resolve the mentioned teammate inside the tool.
    AvailabilityTools tools =
        new AvailabilityTools(
            bookingRepository,
            slotConfiguration,
            teamMemberRepository,
            member.getId(),
            request.message());

    String reply;
    try {
      // Tools are created per request because they hold the logged-in user's identity.
      AvailabilityAssistant assistant =
          AiServices.builder(AvailabilityAssistant.class)
              .chatModel(chatModel)
              .tools(tools)
              // Bound the model/tool loop so a confused model cannot keep calling tools (cost).
              .maxToolCallingRoundTrips(3)
              .toolArgumentsErrorHandler(ToolArgumentsErrorHandler.failInvocation())
              // Stop the request on tool validation errors instead of sending them to the model.
              .toolExecutionErrorHandler(ToolExecutionErrorHandler.failInvocation())
              .build();
      log.info("Availability assistant invocation started");
      Result<String> result = assistant.chat(request.message());
      TokenUsage usage = result.tokenUsage();
      log.info(
          "Availability assistant invocation completed:toolExecutions={},"
              + " inputTokens={}, outputTokens={}, totalTokens={}",
          result.toolExecutions().size(),
          usage == null ? null : usage.inputTokenCount(),
          usage == null ? null : usage.outputTokenCount(),
          usage == null ? null : usage.totalTokenCount());
      reply = result.content();
      log.info("Availability assistant response: {}", reply);
    } catch (LangChain4jException ex) {
      log.warn(
          "Availability agent provider request failed: requestId={}, errorType={}",
          requestId,
          ex.getClass().getSimpleName());
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY,
          "The AI provider could not complete the request. Try again later.");
    }

    if (!StringUtils.hasText(reply)) {
      log.warn("Availability agent provider returned an empty reply: requestId={}", requestId);
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY, "The AI provider returned no reply.");
    }
    return new AgentChatResponse(reply);
  }
}
