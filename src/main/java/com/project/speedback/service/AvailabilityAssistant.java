package com.project.speedback.service;

import dev.langchain4j.service.Result;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

/**
 * LangChain4j AI Service: declare the conversation as a Java interface and LangChain4j implements
 * it, sending the system and user messages to the model and running any requested tools.
 */
public interface AvailabilityAssistant {

  // The system prompt lives in src/main/resources/prompts/availability-system-prompt.md.
  @SystemMessage(fromResource = "/prompts/availability-system-prompt.md")
  Result<String> chat(@UserMessage String message);
}
