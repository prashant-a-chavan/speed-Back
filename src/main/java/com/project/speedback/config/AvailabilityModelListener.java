package com.project.speedback.config;

import dev.langchain4j.model.chat.listener.ChatModelErrorContext;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.listener.ChatModelRequestContext;
import dev.langchain4j.model.chat.listener.ChatModelResponseContext;
import dev.langchain4j.model.output.TokenUsage;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;

@Slf4j
class AvailabilityModelListener implements ChatModelListener {

  @Override
  public void onRequest(ChatModelRequestContext context) {
    context.attributes().put("startedAt", System.nanoTime());
    String requestId = MDC.get("agentRequestId");
    if (requestId != null) {
      context.attributes().put("agentRequestId", requestId);
    }
    log.info("Availability model call started: callId={}", context.invocationId());
  }

  @Override
  public void onResponse(ChatModelResponseContext context) {
    TokenUsage usage = context.chatResponse().tokenUsage();
    log.info(
        "Availability model call completed: callId={}, model={},"
            + " elapsedMs={}, finishReason={}, toolCalls={}, inputTokens={},"
            + " outputTokens={}, totalTokens={}",
        context.invocationId(),
        context.chatResponse().modelName(),
        (System.nanoTime() - (long) context.attributes().get("startedAt")) / 1_000_000,
        context.chatResponse().finishReason(),
        context.chatResponse().aiMessage().toolExecutionRequests().size(),
        usage == null ? null : usage.inputTokenCount(),
        usage == null ? null : usage.outputTokenCount(),
        usage == null ? null : usage.totalTokenCount());
  }

  @Override
  public void onError(ChatModelErrorContext context) {
    log.warn(
        "Availability model call failed: requestId={}, callId={}, elapsedMs={},"
            + " errorType={}, tokenUsage=unavailable",
        context.attributes().get("agentRequestId"),
        context.invocationId(),
        (System.nanoTime() - (long) context.attributes().get("startedAt")) / 1_000_000,
        context.error().getClass().getSimpleName());
  }
}
