# Financial Advisor

A small **multi-agent financial-education demo** built on [LangGraph4j](https://github.com/langgraph4j/langgraph4j) and Spring Boot.

Every question runs through a stateful graph rather than a single LLM call: it fetches market data, checks the portfolio for gaps, assesses risk, routes to one of two generation prompts, and runs the draft through an automated compliance check that can **send it back for another pass**. The whole run streams to the browser over SSE — tokens as they're generated, plus a live trace of which node is executing.

> ⚠️ This is a demo of graph orchestration, not a financial product. Nothing it produces is financial advice.

---

## Why this exists

Most "LLM + Java" examples are a single prompt behind a REST endpoint. This one exercises the parts of LangGraph4j that actually matter in production:

- **Cycles** — two of them: an info-gathering loop and a compliance retry loop.
- **Conditional routing** — risk assessment picks between a standard and a capital-preservation prompt.
- **Human-in-the-loop interrupts** — the graph *pauses* on missing data, returns to the browser, and resumes from a checkpoint once the user answers.
- **Checkpointing** — `MemorySaver` persists state per thread so a paused run can be resumed by id.
- **Token streaming through a graph** — the tricky bit, since node actions are synchronous but the model streams. See [Token streaming](#token-streaming).

---

## The graph

```
                                START
                                  │
                                  ▼
                          fetchMarketData
                                  │
                                  ▼
        ┌───────────────▶  analyzePortfolio
        │                         │
        │            ┌────────────┴────────────┐
        │       incomplete                  complete
        │            │                         │
        │            ▼                         ▼
        └──── requestMoreInfo              assessRisk
              ▲                                 │
              │  ⏸ interrupt: run pauses        │
              │    here, browser collects       │
              │    answers, /chat/resume        │
              │    picks it back up   ┌─────────┴─────────┐
                                  highRisk             normal
                                      │                   │
                                      ▼                   ▼
           generateConservativeRecommendation    generateRecommendation
                                      │                   │
                                      └─────────┬─────────┘
                                                ▼
                                        complianceCheck
                                                │
                        ┌───────────────────────┴───────────┐
                   fails, retries left                pass / give up
                        │                                   │
                        └──▶ back to whichever              ▼
                             generation node             finalize
                             produced the draft              │
                                                             ▼
                                                            END
```

### Nodes

| Node | What it does |
|---|---|
| `fetchMarketData` | Pulls a live snapshot from Alpha Vantage (S&P 500 / bond-index YTD, 10Y treasury yield, inflation, a crude volatility bucket). Falls back to a static demo snapshot if no key is configured or the call fails — nothing downstream depends on it being live. |
| `analyzePortfolio` | Validates the portfolio has `holdingsPercent`, `totalValueUsd`, `age`, `targetRetirementAge`, and a declared risk profile. Emits `missingFields`. |
| `requestMoreInfo` | Only reached when fields are missing. The graph is compiled with `interruptBefore` on this node, so execution **stops before it runs** and the server emits a `needInfo` event. On resume it bumps a loop counter and hands back to `analyzePortfolio` for a re-check. Capped at `MAX_INFO_LOOPS = 1` — it asks once, then proceeds with whatever it has. |
| `assessRisk` | Pure logic, no LLM. Flags high risk if the user declared "aggressive"/"high", **or** structurally: equity concentration ≥ 80% with ≤ 10 years to target retirement. |
| `generateRecommendation` | Streaming LLM call with the standard system prompt. |
| `generateConservativeRecommendation` | Same node class, `conservative = true` — the prompt leans toward capital preservation and gradual de-risking. |
| `complianceCheck` | Pure logic, no LLM. Rejects the draft on three rules (below) and feeds the failure reason back into the next generation attempt. |
| `finalize` | Returns the recommendation. If retries were exhausted, appends an explicit caveat naming what compliance couldn't validate. |

### Compliance rules

`ComplianceCheckNode` rejects a draft that:

1. **Omits the exact disclaimer** — `"This is educational information, not financial advice."` must appear verbatim.
2. **Contains guarantee language** — `guarantee(d/s) … returns/profits/gains/principal`, `risk-free`, `can't lose`, `zero risk`, `no risk of loss`.
3. **Picks individual securities** — `buy shares of` / `buy stock in`. The prompt asks for asset classes, not tickers.

On failure the feedback string is injected into the next user prompt (*"A compliance-review step rejected your previous draft with this feedback — fix it in this new draft: …"*), so the retry is informed rather than a blind resample.

### State

`AdvisorState` declares 16 channels. All are `Channels.base` (last-write-wins) except `trace`, which is an appender so every node's log line accumulates across the run and can be replayed in the UI.

---

## Running it

### Prerequisites

- **JDK 17+**
- **Maven 3.9+** (or use your IDE's bundled one)
- An **Ollama Cloud API key** — free at [ollama.com/settings/keys](https://ollama.com/settings/keys)

The app talks to Ollama Cloud through LangChain4j's `OpenAiStreamingChatModel`, because Ollama Cloud exposes the same `/v1/chat/completions` shape. Pointing this at OpenAI, Groq, or a local Ollama instance is just a matter of changing `OLLAMA_BASE_URL` and `OLLAMA_MODEL`.

### Start

```bash
export OLLAMA_API_KEY=your-key-here      # required — the app refuses to start without it
export ALPHAVANTAGE_API_KEY=your-key     # optional — omit to use the demo market snapshot

mvn spring-boot:run
```

On Windows PowerShell:

```powershell
$env:OLLAMA_API_KEY = "your-key-here"
mvn spring-boot:run
```

Then open **http://localhost:8080**. A sample portfolio is pre-seeded — edit the assumptions in the right-hand panel or just ask a question.

Try clearing the *Declared risk profile* field to see the interrupt/resume path, or set US stocks to 80% with a retirement age 8 years out to trigger the conservative branch.

### Build a jar

```bash
mvn clean package
java -jar target/finadvisor-1.0.0.jar
```

---

## Configuration

All settings are environment variables with defaults in `src/main/resources/application.yml`.

| Variable | Default | Notes |
|---|---|---|
| `OLLAMA_API_KEY` | — | **Required.** Startup fails fast with a clear message if unset. |
| `OLLAMA_BASE_URL` | `https://ollama.com/v1` | Any OpenAI-compatible endpoint. |
| `OLLAMA_MODEL` | `gpt-oss:20b-cloud` | |
| `OLLAMA_TIMEOUT_SECONDS` | `60` | Per-call HTTP timeout. A separate 180s backstop guards against a stream that never completes. |
| `ALPHAVANTAGE_API_KEY` | — | Optional. Unset ⇒ `fetchMarketData` uses its static demo snapshot. |
| `ALPHAVANTAGE_BASE_URL` | `https://www.alphavantage.co` | |
| `ALPHAVANTAGE_CACHE_TTL_MINUTES` | `20` | Snapshots are cached process-wide; calls are also spaced ≥1.1s apart for the free tier's burst limit. |
| `PORT` | `8080` | |

Actuator exposes `/actuator/health` (with liveness/readiness probes) and `/actuator/info`.

---

## API

### `GET /api/portfolio`

Returns the pre-seeded sample portfolio and a suggested question. Used to populate the UI on load.

### `GET /api/chat/stream` → `text/event-stream`

| Param | Required | |
|---|---|---|
| `question` | yes | The user's question. |
| `portfolioJson` | no | JSON object. Unparseable input is ignored rather than rejected. |
| `riskProfile` | no | `conservative` \| `moderate` \| `aggressive` (free text; matched on substrings). |

A fresh `threadId` (UUID) is generated per request and echoed in every event.

### `GET /api/chat/resume` → `text/event-stream`

| Param | Required | |
|---|---|---|
| `threadId` | yes | From the `needInfo` event. |
| `answersJson` | yes | JSON object. May contain `declaredRiskProfile` and any of `holdingsPercent`, `totalValueUsd`, `age`, `targetRetirementAge` — the portfolio ones are merged into the checkpointed portfolio. |

### SSE events

| Event | Payload | When |
|---|---|---|
| `token` | `{ token, threadId }` | Every token from a generation node, as it arrives. |
| `trace` | `{ node, message, threadId }` | Once per node completion. |
| `needInfo` | `{ threadId, missingFields, message }` | Graph paused before `requestMoreInfo`. Stream closes; call `/chat/resume`. |
| `final` | `{ answer, trace, threadId }` | Run complete. |
| `error` | `{ message }` | Anything went wrong. Message is user-facing and non-technical. |

---

## Token streaming

LangGraph4j node actions are synchronous — they return a state delta — but the model streams tokens through a callback on a different thread. Bridging the two is the one genuinely awkward part of this design.

The approach here: `TokenSinks` is a static `ConcurrentHashMap<threadId, Consumer<String>>`. The controller binds the request's `SseEmitter` to the thread id before starting the run; a generation node looks the sink up via `state.tokenSink()` and feeds it each token; the run's `finally` unbinds it. The thread id travels *inside graph state*, so the node never needs a reference to the web layer.

`AbstractGenerateRecommendationNode` then blocks on a `CompletableFuture` completed by `onComplete`, so the node still returns a plain map while the tokens have already reached the browser.

---

## Concurrency

Each run blocks a thread for the duration of its LLM calls, so `AdvisorService` uses a bounded pool (core 2, max 8, `SynchronousQueue`) rather than a cached one. Past 8 in flight, new requests get a polite "try again in a moment" error instead of queueing behind a multi-second model call. SSE emitters time out at 3 minutes.

---

## Project layout

```
src/main/java/com/example/finadvisor/
├── config/ChatModelConfig.java        # LangChain4j streaming model bean
├── graph/
│   ├── AdvisorState.java              # channel schema + typed accessors
│   ├── GraphConfig.java               # nodes, edges, routing fns, compile config
│   ├── TokenSinks.java                # threadId → SSE sink registry
│   └── nodes/                         # one class per node + shared prompts/validation
├── model/SamplePortfolio.java
├── service/
│   ├── AdvisorService.java            # run/resume, SSE event emission, thread pool
│   └── MarketDataService.java         # Alpha Vantage client, cache, rate limiting
└── web/ChatController.java            # 3 endpoints

src/main/resources/static/             # vanilla HTML/CSS/JS front end — no build step
```

The front end is deliberately dependency-free: three static files, no bundler, no framework.

---