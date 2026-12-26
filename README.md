# SpeedBack Application

SpeedBack is a platform designed to simplify the process of scheduling feedback sessions within teams. It provides a clear, real-time overview of team members' availability and allows for quick and conflict-free bookings.

---

## 🌟 Key Features

-   **Real-Time Dashboard**: A live, shared view of all feedback slots that updates instantly for all users using WebSockets.
-   **Conflict-Free Booking**: The system intelligently prevents double-bookings, ensuring a person cannot be a booker and a bookie in the same slot.
-   **Interactive UI**: A modern, professional user interface built with React and TypeScript.
-   **API Documentation**: Comes with a live, interactive Swagger UI for exploring and testing the backend API.
-   **Persistent Data**: Uses a PostgreSQL database with Flyway for version-controlled schema migrations.
-   **Professional Tooling**: Integrated with code formatters (Spotless for Java, Prettier for frontend) and linters (ESLint) to maintain high code quality.

---

## 🛠️ Tech Stack

The project is built with a modern, robust, and scalable technology stack.

| Area         | Technology                                                                                   |
|:-------------|:---------------------------------------------------------------------------------------------|
| **Backend**  | **Spring Boot 3** (Java 25), Spring Data JPA, Spring WebSockets, Flyway, Swagger, PostgreSQL |
| **Frontend** | **React 18** (TypeScript), React Router, Axios, Prettier, ESLint, Yarn/NPM                   |

---

## 🚀 Getting Started

Follow these instructions to get a local copy of the project up and running for development and testing purposes.

### Prerequisites

You will need the following software installed on your machine:
-   **Java 25**
-   **Gradle** (only needed once to generate wrapper if missing)
-   **Node.js 18** or later
-   **Yarn** or **NPM**
-   **PostgreSQL 14** or later

### 1. Backend Setup

First, set up and run the Spring Boot backend server.

1.  **Clone the repository:**
    ```bash
    git clone https://github.com/prashant-a-chavan/speed-Back.git
    
    cd speed-Back
    ```

2.  **Set up the PostgreSQL Database:**
    Connect to PostgreSQL and create a dedicated user and database.
    ```sql
    -- Replace 'your_password', use your database password
    CREATE USER speedback_user WITH PASSWORD 'your_password';
    CREATE DATABASE speedback_db;
    GRANT ALL PRIVILEGES ON DATABASE speedback_db TO speedback_user;
    ```

3.  **Configure the Backend:**
    Navigate to the backend directory and configure your database connection.
    ```bash
    cd speed-Back
    ```
    -   Copy the example properties file: `cp src/main/resources/application.properties.example src/main/resources/application.properties` (if you create an example file)
    -   Open `src/main/resources/application.properties` and update the `spring.datasource` properties with the credentials you created above.
    ```properties
    spring.datasource.url=jdbc:postgresql://localhost:5432/speedback_db
    spring.datasource.username=speedback_user
    spring.datasource.password=your_password
    ```

4.  **Run the Backend:**
    The application uses the Gradle Wrapper, so you do not need a local Gradle installation after wrapper files are generated. Flyway will automatically run database migrations on first startup.
    ```bash
    ./gradlew bootRun
    ```
    The backend server will start on `http://localhost:8080`.
---

## ⚙️ Available Scripts & Commands

### Backend (`/speed-Back` directory)

The backend uses a `Makefile` for convenient shortcuts.

-   **`make format`**: Automatically formats all Java source code using Spotless.
-   **`make format-check`**: Checks if the code is formatted correctly.
-   **`make build`**: Compiles the project, runs tests, and performs a format check.
-   **`make tests`**: Runs backend tests.
-   **`make start`**: Starts the backend.

---

## 📖 API Documentation (Swagger)

Once the backend is running, you can access the live, interactive API documentation provided by Swagger UI.

-   **Swagger UI URL**: [http://localhost:8080/swagger](http://localhost:8080/swagger)

---

##  Feature Toggles

Here you can see the current state of the toggles and you can change the state of the toggles.
-   **Feature Toggles UI URL**: [http://localhost:8080/togglz-console/index](http://localhost:8080/togglz-console/index)


## Beginner Agent: Find a Free Slot

The optional agent uses **LangChain4j 1.25** and Google Gemini with a
**Google AI Studio API key**. It is read-only: it can find shared free slots but
cannot create or cancel bookings. It is disabled by default, so existing
features work without a Gemini key.

The agent uses LangChain4j's `langchain4j-google-ai-gemini` module. Thinking is
returned and sent back (`returnThinking`/`sendThinking`) so Gemini's thought
signatures are preserved when sending tool results back to the model.

Set these environment variables, or add them to your local `.env`, then restart:

```properties
SPEEDBACK_AGENT_ENABLED=true
GEMINI_API_KEY=your-google-ai-studio-key-here
GEMINI_MODEL=gemini-3.5-flash-lite
```

Never commit a real API key. Enabling the agent without a key fails startup with
a configuration error. Get your key from [Google AI Studio](https://aistudio.google.com/apikey).
Google's model access, quotas, and pricing apply. You can override `GEMINI_MODEL`
with another available Gemini model supporting function calling.

Log in through the existing `/api/auth/login` endpoint, then use its JWT:

```bash
curl http://localhost:8080/api/agent/chat \
  -H "Authorization: Bearer YOUR_JWT" \
  -H "Content-Type: application/json" \
  -d '{"message":"Find all common free slots for me and Riju."}'
```

Mention the teammate's full displayed database name exactly, including capitalization
and spaces. For example, `Riju` matches only `Riju`, not `riju` or `Riju Chavan`.
There is no separate `teammateId` field. The logged-in account determines "me".
Ask about one teammate at a time. Duplicate displayed names are rejected rather
than guessed, and you cannot select yourself as the teammate.
Example response (actual slots depend on current bookings):

```json
{"reply":"You are both available in slot 3 (15 minutes each)."}
```

### Following the agent in backend logs

Agent logs are written at INFO (failures and rejected tool inputs at WARN).
Follow the `requestId` across chat start, identity lookup, assistant invocation,
Gemini model calls, teammate lookup, busy-slot queries, and chat completion.
Each model call also has a `callId` and elapsed time; a tool round trip normally
needs two model calls.

`inputTokens`, `outputTokens`, and `totalTokens` on model-call completion are
provider-reported counts for that call. Assistant completion reports their
aggregate across the entire invocation, including tool round trips; do not add
these aggregate counts to the per-call counts. Missing usage is logged as `null`,
not zero, and failed model calls have `tokenUsage=unavailable`. Successful earlier
calls remain visible if a later tool or model call fails.

These counts are not a billing estimate or a separate thinking/cached-token
breakdown. Prompts, replies, names, API keys, and thinking content are not logged.
Final replies are logged only by length.
Chat completion reports success/failure and total elapsed time, and the API
response remains `{ "reply": "..." }`.

### How the agent works

1. `AvailabilityAgentController` takes user input: just a message.
2. `AvailabilityAgentService` validates the logged-in identity, creates the tools for
   that user, and builds a LangChain4j **AI Service** with
   `AiServices.builder(AvailabilityAssistant.class)`. `AvailabilityAssistant` is a
   plain Java interface; LangChain4j implements it, sending the system prompt, message,
   and `@Tool` definitions to the model. The system prompt (scope, tool rules, and
   guardrails) lives in
   [`src/main/resources/prompts/availability-system-prompt.md`](src/main/resources/prompts/availability-system-prompt.md)
   and is loaded with `@SystemMessage(fromResource = ...)`.
3. The model extracts the name from your message and can request
   `AvailabilityTools.findCommonFreeSlots("Riju")`. Java checks that the name
   appears verbatim in the message and exactly matches one database member.
   LangChain4j executes this Java method and sends its result back to the model.
   Tool validation errors stop the request (`ToolExecutionErrorHandler.failInvocation()`)
   instead of being sent to the model.
4. Java excludes slots where either participant is a booker **or** a bookie,
   using slot numbers from 1 through the configured `speedback.slots.count`.
5. Java formats the verified tool result as a plain-text `reply`, not the model's
   final wording. Without a tool result, only the three exact clarification or
   refusal messages listed in the system prompt are accepted.

### Prompt injection and output guardrails

The system prompt treats user text and tool results as untrusted data and addresses
role spoofing, instruction overrides, encoded/translated jailbreaks, fake tool
results, prompt extraction, impersonation, and requests for booking actions.
Prompt instructions are defense in depth, not a guarantee that a model will obey.

Java formats availability replies only from verified tool slot numbers and
duration. Model-supplied text, names, links, HTML, and instructions are not included
in those replies. No-tool replies must exactly match approved clarification/refusal
strings; unexpected or empty output returns 502 and is logged by rejection category,
not content. The tool permits at most one invocation per request, including parallel
calls and retries; further calls return 400 before another teammate lookup.
Authentication, exact-name validation, and read-only access remain enforced in Java.

Clients should render `reply` as plain text. These controls constrain output and
data disclosure; they do not detect every injection or guarantee correct intent
classification by the model.

The tool accepts a model-extracted name, never a model-controlled user ID. Each
request binds the authenticated user in Java; the database resolves the exact
teammate name to an ID. Invalid tool inputs terminate the request with an error,
not a fabricated availability answer. Only the user's message and common free slot
numbers/duration are sent to Google Gemini, not member records, passwords, JWTs, or other
people's bookings. Avoid putting sensitive information in messages.

This version is backend-only and stateless: there is no chat history, memory,
vector database, or booking. Use Swagger or curl before adding a UI.
Availability is a snapshot, not a reservation; existing booking validation still
applies when booking through the normal application. Tool selection is probabilistic;
successful availability wording is deterministic. The assistant is not an
authoritative booking engine.

The endpoint requires the same JWT authentication as other protected APIs.
Invalid input, self-selection, or duplicate names return 400, an unknown exact
teammate name returns 404, a missing team identity 403,
a disabled agent 503, and provider failures/invalid or empty replies 502.
Errors raised with an HTTP status return an `error` field directly as JSON,
avoiding a second, unauthenticated error dispatch that could mask the status as 401.

If logs mention a missing `thought_signature`, restart the application with the
native Gemini client changes above. Keep your existing `GEMINI_API_KEY` and
`GEMINI_MODEL`; no key replacement is necessary. A genuine 401 still means the
SpeedBack JWT is missing, invalid, or expired; log in again to get a fresh token.