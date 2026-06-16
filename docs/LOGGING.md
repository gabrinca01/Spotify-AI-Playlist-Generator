# Logging Strategy

## Principles

1. **Structured logging** — key-value pairs via SLF4J MDC for machine parsing
2. **Correlation IDs** — every request traceable end-to-end
3. **Security first** — never log secrets, tokens, or PII
4. **Actionable levels** — ERROR for failures, WARN for recoverable issues, INFO for business events, DEBUG for diagnostics

## What to Log

| Event | Level | Fields |
|-------|-------|--------|
| Request received | INFO | method, path, correlationId, userId |
| Playlist generation started | INFO | userId, correlationId, promptLength |
| Playlist generation completed | INFO | userId, correlationId, playlistId, trackCount, durationMs |
| Playlist generation failed | ERROR | userId, correlationId, errorCode (not stack trace to client) |
| AI intent extracted | DEBUG | correlationId, promptVersion, intentTitle |
| Spotify API call | DEBUG | endpoint, statusCode, correlationId |
| Token refresh | INFO | userId (not token values) |
| Domain event published | INFO | eventType, aggregateId, correlationId |
| Audit entry recorded | DEBUG | action, resourceType, resourceId |

## What Never to Log

| Data | Reason |
|------|--------|
| OAuth access/refresh tokens | Credential leak |
| OpenAI API keys | Credential leak |
| Full user prompts containing PII | Privacy |
| Spotify user email | PII |
| Database connection strings | Credential leak |
| Stack traces in API responses | Information disclosure |

## Correlation IDs

```
Client Request
    │
    ▼
CorrelationIdFilter
    ├── Reads X-Correlation-Id header (or generates UUID)
    ├── Sets CorrelationIdHolder (ThreadLocal)
    ├── Sets MDC["correlationId"]
    └── Adds X-Correlation-Id to response header
    │
    ▼
All downstream logging includes [correlationId=xxx]
    │
    ▼
ErrorResponse includes correlationId for client support
```

## Request Tracing

Micrometer Tracing (Brave bridge) is configured for distributed tracing readiness:

- `management.tracing.sampling.probability` controls sample rate
- Trace IDs propagate via HTTP headers when calling external services
- Future: export to Zipkin/Jaeger for visualization

## Log Format

Production log pattern (from `application.yml`):

```
%5p [spotify-ai-playlist-generator,correlationId] message
```

## Implementation

| Component | Location |
|-----------|----------|
| CorrelationIdHolder | `shared/logging/CorrelationIdHolder.java` |
| CorrelationIdFilter | `infrastructure/logging/CorrelationIdFilter.java` |
| MDC integration | Automatic via filter + `%X{correlationId}` in log pattern |
