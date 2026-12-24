package com.project.speedback.config;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.googleai.GeminiThinkingConfig;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.Assert;

@Configuration
@ConditionalOnProperty(name = "speedback.agent.enabled", havingValue = "true")
public class AgentConfiguration {

  static final String GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta";

  @Bean
  public ChatModel availabilityChatModel(
      @Value("${speedback.agent.api-key:}") String apiKey,
      @Value("${speedback.agent.model:gemini-3.5-flash-lite}") String model) {
    return geminiChatModel(apiKey, model, GEMINI_BASE_URL);
  }

  public static ChatModel geminiChatModel(String apiKey, String model, String baseUrl) {
    Assert.hasText(apiKey, "GEMINI_API_KEY is required when the SpeedBack agent is enabled");
    return GoogleAiGeminiChatModel.builder()
        .apiKey(apiKey)
        .modelName(model)
        .baseUrl(baseUrl)
        .listeners(List.of(new AvailabilityModelListener()))
        // Gemini 3 requires each tool call's thought signature to be sent back with its result.
        .thinkingConfig(GeminiThinkingConfig.builder().includeThoughts(true).build())
        .returnThinking(true)
        .sendThinking(true)
        .build();
  }
}
