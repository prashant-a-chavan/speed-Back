package com.project.speedback.config;

import static org.assertj.core.api.Assertions.assertThat;

import dev.langchain4j.model.chat.ChatModel;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class AgentConfigurationTest {

  private final ApplicationContextRunner contextRunner =
      new ApplicationContextRunner().withUserConfiguration(AgentConfiguration.class);

  @Test
  void shouldNotCreateClientByDefault() {
    contextRunner.run(context -> assertThat(context).doesNotHaveBean(ChatModel.class));
  }

  @Test
  void shouldFailClearlyWhenEnabledWithoutKey() {
    contextRunner
        .withPropertyValues("speedback.agent.enabled=true")
        .run(
            context ->
                assertThat(context.getStartupFailure())
                    .hasRootCauseMessage(
                        "GEMINI_API_KEY is required when the SpeedBack agent is enabled"));
  }

  @Test
  void shouldCreateClientWhenEnabledWithKeyWithoutNetworkCall() {
    contextRunner
        .withPropertyValues(
            "speedback.agent.enabled=true", "speedback.agent.api-key=test-key-not-real")
        .run(context -> assertThat(context).hasSingleBean(ChatModel.class));
  }
}
