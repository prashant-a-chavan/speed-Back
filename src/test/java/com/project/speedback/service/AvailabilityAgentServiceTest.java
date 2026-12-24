package com.project.speedback.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.speedback.config.AgentConfiguration;
import com.project.speedback.config.SlotConfiguration;
import com.project.speedback.dto.AgentChatRequest;
import com.project.speedback.entity.TeamMember;
import com.project.speedback.repository.BookingRepository;
import com.project.speedback.repository.TeamMemberRepository;
import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
@ExtendWith(OutputCaptureExtension.class)
class AvailabilityAgentServiceTest {

  private static final AgentChatRequest REQUEST =
      new AgentChatRequest("Find a free slot for me and Riju.");
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final String SIGNATURE = "c2lnbmVkLWdlbWluaS1jb250ZXh0";
  private static final String USAGE =
      "\"usageMetadata\":{\"promptTokenCount\":1,\"candidatesTokenCount\":1,"
          + "\"totalTokenCount\":2}";
  @Mock private ObjectProvider<ChatModel> chatModelProvider;
  @Mock private TeamMemberRepository teamMemberRepository;
  @Mock private BookingRepository bookingRepository;
  private AvailabilityAgentService service;
  private HttpServer server;
  private final LinkedBlockingQueue<StubResponse> responses = new LinkedBlockingQueue<>();
  private final List<JsonNode> requests = new ArrayList<>();
  private final List<String> paths = new ArrayList<>();
  private final List<String> keys = new ArrayList<>();

  @BeforeEach
  void setUp() {
    service =
        new AvailabilityAgentService(
            chatModelProvider, teamMemberRepository, bookingRepository, new SlotConfiguration());
  }

  @AfterEach
  void tearDown() {
    if (server != null) {
      server.stop(0);
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void shouldPreserveGeminiThoughtSignatureAcrossToolRoundTrip(
      boolean fullyBooked, CapturedOutput output) throws IOException {
    enableAgent();
    knownMember();
    knownTeammate();
    when(bookingRepository.findBusySlotsForMembers(List.of(1L, 2L)))
        .thenReturn(fullyBooked ? Set.of(1, 2, 3) : Set.of(1, 2));
    responses.add(
        new StubResponse(
            200,
            """
            {"candidates":[{"content":{"role":"model","parts":[{
              "functionCall":{"name":"findCommonFreeSlots","args":{"teammateName":"Riju"}},
              "thoughtSignature":"%s"
            }]},"finishReason":"STOP"}],"modelVersion":"gemini-3.5-flash-lite",%s}
            """
                .formatted(SIGNATURE, USAGE)));
    String reply =
        fullyBooked ? "There are no common free slots." : "You are both available in slot 3.";
    responses.add(new StubResponse(200, answer(reply)));

    assertEquals(reply, service.chat(REQUEST, "me").reply());
    assertTrue(output.getOut().contains("inputTokens=2, outputTokens=2, totalTokens=4"));
    assertTrue(output.getOut().contains("inputTokens=1, outputTokens=1, totalTokens=2"));
    assertTrue(output.getOut().contains("toolExecutions=1"));
    assertTrue(output.getOut().contains("outcome=success"));
    assertFalse(output.getAll().contains(REQUEST.message()));
    assertFalse(output.getAll().contains(SIGNATURE));
    assertNull(MDC.get("agentRequestId"));
    assertEquals(2, requests.size());
    assertEquals(
        List.of(
            "/v1beta/models/gemini-3.5-flash-lite:generateContent",
            "/v1beta/models/gemini-3.5-flash-lite:generateContent"),
        paths);
    assertEquals(List.of("test-key-not-real", "test-key-not-real"), keys);
    JsonNode first = requests.getFirst();
    assertTrue(first.at("/generationConfig/thinkingConfig/includeThoughts").asBoolean());
    assertEquals(REQUEST.message(), first.at("/contents/0/parts/0/text").asText());
    assertTrue(
        first.at("/tools/0/functionDeclarations").toString().contains("findCommonFreeSlots"));
    JsonNode second = requests.get(1);
    assertEquals(SIGNATURE, second.at("/contents/1/parts/0/thoughtSignature").asText());
    assertEquals(
        "findCommonFreeSlots", second.at("/contents/1/parts/0/functionCall/name").asText());
    // LangChain4j sends the tool's JSON result as text under "response".
    JsonNode result =
        JSON.readTree(second.at("/contents/2/parts/0/functionResponse/response/response").asText());
    assertEquals(JSON.valueToTree(fullyBooked ? List.of() : List.of(3)), result.get("slotNumbers"));
    assertEquals(15, result.get("durationMinutes").asInt());
    verify(bookingRepository).findBusySlotsForMembers(List.of(1L, 2L));
    assertTrue(responses.isEmpty());
  }

  @Test
  void shouldExposeOnlyReadOnlyToolAndMarkdownSystemPrompt() throws IOException {
    enableAgent();
    knownMember();
    responses.add(new StubResponse(200, answer("I cannot change participants or book slots.")));
    AgentChatRequest request = new AgentChatRequest("Book a slot for me and Riju.");

    assertEquals(
        "I cannot change participants or book slots.", service.chat(request, "me").reply());
    JsonNode sent = requests.getFirst();
    assertTrue(
        sent.at("/systemInstruction").toString().contains("read-only** availability assistant"));
    JsonNode functions = sent.at("/tools/0/functionDeclarations");
    assertEquals(1, functions.size());
    assertEquals("findCommonFreeSlots", functions.get(0).get("name").asText());
    verifyNoInteractions(bookingRepository);
  }

  @Test
  void shouldReportDisabledAgentWithoutDatabaseOrProviderCalls() {
    ResponseStatusException exception =
        assertThrows(ResponseStatusException.class, () -> service.chat(REQUEST, "me"));
    assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
    verifyNoInteractions(teamMemberRepository, bookingRepository);
  }

  @Test
  void shouldNotDisguiseApplicationErrorsAsProviderFailures() {
    IllegalStateException failure = new IllegalStateException("Application failure");
    ChatModel brokenModel =
        new ChatModel() {
          @Override
          public ChatResponse doChat(ChatRequest chatRequest) {
            throw failure;
          }
        };
    when(chatModelProvider.getIfAvailable()).thenReturn(brokenModel);
    knownMember();

    assertSame(
        failure, assertThrows(IllegalStateException.class, () -> service.chat(REQUEST, "me")));
  }

  @Test
  void shouldRejectUnknownAuthenticatedMember() throws IOException {
    enableAgent();
    when(teamMemberRepository.findByUsernameIgnoreCase("me")).thenReturn(Optional.empty());
    assertThrows(AccessDeniedException.class, () -> service.chat(REQUEST, "me"));
    verifyNoInteractions(bookingRepository);
    assertTrue(requests.isEmpty());
  }

  @Test
  void shouldRejectSelfSelection() throws IOException {
    enableAgent();
    knownMember();
    when(teamMemberRepository.findByName("Riju"))
        .thenReturn(List.of(TeamMember.builder().id(1L).name("Riju").build()));
    responses.add(new StubResponse(200, toolCall("Riju")));
    ResponseStatusException exception =
        assertThrows(ResponseStatusException.class, () -> service.chat(REQUEST, "me"));
    assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    verifyNoInteractions(bookingRepository);
    assertEquals(1, requests.size());
  }

  @Test
  void shouldRejectMissingTeammateDuringToolExecution() throws IOException {
    enableAgent();
    knownMember();
    responses.add(new StubResponse(200, toolCall("Riju")));
    assertEquals(
        HttpStatus.NOT_FOUND,
        assertThrows(ResponseStatusException.class, () -> service.chat(REQUEST, "me"))
            .getStatusCode());
    verifyNoInteractions(bookingRepository);
    assertEquals(1, requests.size());
  }

  @Test
  void shouldReportGeminiFailureWithoutReturningProviderDetails(CapturedOutput output)
      throws IOException {
    enableAgent();
    knownMember();
    responses.add(
        new StubResponse(
            400,
            """
            {"error":{"code":400,"message":"private provider details","status":"INVALID_ARGUMENT"}}
            """));
    ResponseStatusException exception =
        assertThrows(ResponseStatusException.class, () -> service.chat(REQUEST, "me"));
    assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    assertEquals(
        "The AI provider could not complete the request. Try again later.", exception.getReason());
    assertTrue(output.getOut().contains("Availability model call failed"));
    assertTrue(output.getOut().contains("tokenUsage=unavailable"));
    assertTrue(output.getOut().contains("outcome=failed"));
    assertFalse(output.getAll().contains("private provider details"));
    assertNull(MDC.get("agentRequestId"));
  }

  @Test
  void shouldRestoreExistingRequestContext() {
    MDC.put("agentRequestId", "outer-request");
    try {
      assertThrows(ResponseStatusException.class, () -> service.chat(REQUEST, "me"));
      assertEquals("outer-request", MDC.get("agentRequestId"));
    } finally {
      MDC.remove("agentRequestId");
    }
  }

  @Test
  void shouldStopRunawayToolLoop() throws IOException {
    enableAgent();
    knownMember();
    knownTeammate();
    when(bookingRepository.findBusySlotsForMembers(List.of(1L, 2L))).thenReturn(Set.of());
    for (int i = 0; i < 5; i++) {
      responses.add(new StubResponse(200, toolCall("Riju")));
    }
    RuntimeException exception =
        assertThrows(RuntimeException.class, () -> service.chat(REQUEST, "me"));
    assertTrue(exception.getMessage().contains("maxToolCallingRoundTrips"));
    assertEquals(4, requests.size());
  }

  @Test
  void shouldRejectEmptyProviderReply() throws IOException {
    enableAgent();
    knownMember();
    responses.add(new StubResponse(200, answer("")));
    ResponseStatusException exception =
        assertThrows(ResponseStatusException.class, () -> service.chat(REQUEST, "me"));
    assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
  }

  private void enableAgent() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          try (exchange) {
            requests.add(JSON.readTree(exchange.getRequestBody()));
            paths.add(exchange.getRequestURI().getPath());
            keys.add(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
            StubResponse response = responses.poll();
            if (response == null) {
              exchange.sendResponseHeaders(500, -1);
              return;
            }
            byte[] body = response.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(response.status(), body.length);
            exchange.getResponseBody().write(body);
          }
        });
    server.start();
    when(chatModelProvider.getIfAvailable())
        .thenReturn(
            AgentConfiguration.geminiChatModel(
                "test-key-not-real",
                "gemini-3.5-flash-lite",
                "http://127.0.0.1:" + server.getAddress().getPort() + "/v1beta"));
  }

  private void knownMember() {
    when(teamMemberRepository.findByUsernameIgnoreCase("me"))
        .thenReturn(Optional.of(TeamMember.builder().id(1L).username("me").build()));
  }

  private void knownTeammate() {
    when(teamMemberRepository.findByName("Riju"))
        .thenReturn(List.of(TeamMember.builder().id(2L).name("Riju").build()));
  }

  private String toolCall(String name) {
    return """
    {"candidates":[{"content":{"role":"model","parts":[{
      "functionCall":{"name":"findCommonFreeSlots","args":{"teammateName":"%s"}},
      "thoughtSignature":"%s"
    }]},"finishReason":"STOP"}],"modelVersion":"gemini-3.5-flash-lite",%s}
    """
        .formatted(name, SIGNATURE, USAGE);
  }

  private String answer(String text) {
    return """
    {"candidates":[{"content":{"role":"model","parts":[{"text":"%s"}]},
      "finishReason":"STOP"}],"modelVersion":"gemini-3.5-flash-lite",%s}
    """
        .formatted(text, USAGE);
  }

  private record StubResponse(int status, String body) {}
}
