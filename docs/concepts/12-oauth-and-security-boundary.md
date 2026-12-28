# 12 — OAuth and the authentication boundary

**Prerequisites:** [00-GLOSSARY.md](00-GLOSSARY.md) (OAuth, principal, scope, access/refresh token).

---

## What problem OAuth solves here

Users do not give you their Spotify password. They log in at Spotify; Spotify gives your app **tokens** to call the API **as that user**.

This app uses **Authorization Code + PKCE** via Spring Security OAuth2 Client (ADR-004, ADR-007).

---

## Vocabulary in this project’s flow

```text
Browser
  → Spring Security OAuth login with Spotify
  → ApplicationUserPrincipal (UserId + display fields — NOT tokens)
  → CurrentUserPort reads principal
  → load User aggregate from DB
  → SpotifyCredentialsPort.ensureValidToken
  → OAuthToken used for Spotify HTTP / placed on AiToolExecutionContext
```

### Principal

Spring Security’s “current user” object. Ours deliberately **does not store access/refresh tokens**. Tokens live encrypted with the `User` in persistence and are loaded when needed.

### CurrentUserPort

Application port so use cases do not import Spring Security classes. Adapter: `SecurityContextCurrentUserAdapter`.

### Scopes

Minimum playlist-related scopes (modify/read). Least privilege: do not ask for everything Spotify offers.

### Redirect URI

Local: `http://127.0.0.1:{port}/...` — **not** `localhost` (Spotify rule). Production: HTTPS.

---

## CSRF and sessions (high level)

- The browser sends the session cookie automatically, so any other website could make it call our API. That is a CSRF attack.
- Every POST, PUT, PATCH and DELETE, `/api/**` included, therefore needs a CSRF token. The token lives in the JavaScript-readable `XSRF-TOKEN` cookie, and the frontend echoes it in the `X-XSRF-TOKEN` header. Another site can make the browser *send* the cookie but can't *read* it, so it can't forge the header.

Details: `docs/ARCHITECTURE.md` (CSRF protection), `SecurityConfig` JavaDoc.

---

## Encryption at rest

OAuth tokens in PostgreSQL are sensitive. Encrypt with a key from environment (`TOKEN_ENCRYPTION_KEY` pattern in `.env.example`). Never commit secrets.

---

## What the LLM must never supply

- Spotify user ids to act as  
- access / refresh tokens  
- arbitrary playlist ids outside session  
- raw Authorization headers  

Identity always comes from the security context → credentials port → context object.

---

## What we rejected

| Idea | Why |
|------|-----|
| Custom username/password auth | Duplicate IdP; still need Spotify tokens |
| Tokens on the principal | Leak / serialization risk |
| `localhost` redirect in prod docs | Breaks Spotify compliance |

---

## Interview answer

> “Authentication is Spotify OAuth2 with PKCE. The principal carries only our UserId. Tokens are encrypted at rest and refreshed through SpotifyCredentialsPort. Tool execution gets credentials from AiToolExecutionContext populated by the use case—never from model arguments.”

---

## Where to look

- `docs/AUTHENTICATION.md`
- `infrastructure/security/`
- `application/port/out/CurrentUserPort.java`
- `docs/ARCHITECTURE.md` → Authentication boundary sequence diagram
- ADR-004, ADR-007
