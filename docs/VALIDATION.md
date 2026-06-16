# Validation Strategy

## Approach

Validation occurs at multiple layers, each with distinct responsibility:

| Layer | Mechanism | Validates |
|-------|-----------|-----------|
| API (infrastructure) | Bean Validation (`@Valid`, `@NotBlank`, `@Size`) | Request shape, field constraints |
| Application | Command DTO validation + domain calls | Business preconditions |
| Domain | Aggregate methods, value object constructors | Business invariants |

## API Validation Rules

### GeneratePlaylistRequest

| Field | Rule | Message |
|-------|------|---------|
| `prompt` | `@NotBlank` | Prompt is required |
| `prompt` | `@Size(min=10, max=2000)` | Prompt must be between 10 and 2000 characters |

### RefinePlaylistRequest

| Field | Rule | Message |
|-------|------|---------|
| `prompt` | `@NotBlank` | Prompt is required |
| `prompt` | `@Size(min=5, max=1000)` | Prompt must be between 5 and 1000 characters |

### GetUserHistoryQuery

| Field | Rule | Message |
|-------|------|---------|
| `page` | `@Min(0)` | Page must be non-negative |
| `size` | `@Min(1) @Max(100)` | Size must be between 1 and 100 |

## Domain Validation Rules

### PlaylistIntent

- Title is required and non-blank
- At least one search criterion required (genre, artist, mood, or year range)

### DurationConstraint

- Minimum: 5 minutes
- Maximum: 480 minutes (8 hours)

### YearRange

- Start year ≤ end year
- Reasonable bounds (1900 – current year)

### OAuthToken

- Access token must not be null
- Expiry timestamp must not be null

## Error Response

Validation failures return HTTP 400 with structured `ErrorResponse`:

```json
{
  "timestamp": "2026-06-16T10:00:00Z",
  "status": 400,
  "error": "Bad Request",
  "errorCode": "VALIDATION_ERROR",
  "message": "Request validation failed",
  "correlationId": "abc-123",
  "fieldErrors": [
    { "field": "prompt", "message": "Prompt must be between 10 and 2000 characters" }
  ]
}
```

Handled by `GlobalExceptionHandler.handleBeanValidation()`.

## Implementation

| Component | Location |
|-----------|----------|
| Request DTOs | `infrastructure/web/dto/request/` |
| Command DTOs | `application/dto/command/` |
| Domain validation | Aggregate/value object methods |
| Exception handler | `infrastructure/web/exception/GlobalExceptionHandler.java` |
