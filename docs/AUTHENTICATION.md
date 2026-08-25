# Authentication Module

Production Spotify OAuth authentication with local user persistence.

## Sequence Diagram

```mermaid
sequenceDiagram
    participant Browser
    participant SpringSecurity
    participant SuccessHandler as ProductionOAuthLoginSuccessHandler
    participant AuthService as AuthenticationService
    participant OAuthSvc as OAuthService
    participant ProfilePort as SpotifyProfilePort
    participant UserSvc as UserService
    participant UserRepo as UserRepositoryPort
    participant Events as EventPublisherPort
    participant DB as PostgreSQL

    Browser->>SpringSecurity: GET /oauth2/authorization/spotify
    SpringSecurity->>Browser: Redirect to Spotify
    Browser->>SpringSecurity: GET /login/oauth2/code/spotify
    SpringSecurity->>SpringSecurity: Exchange code for tokens (session)
    SpringSecurity->>SuccessHandler: onAuthenticationSuccess()
    SuccessHandler->>AuthService: completeLogin()
    AuthService->>OAuthSvc: currentSessionToken()
    OAuthSvc->>SpringSecurity: OAuthSessionPort (session tokens)
    AuthService->>ProfilePort: fetchCurrentUserProfile()
    ProfilePort->>Spotify: GET /v1/me
    AuthService->>UserSvc: registerOrUpdate(profile, token)
    UserSvc->>UserRepo: findBySpotifyUserId / save
    UserRepo->>DB: Encrypted upsert (transactional)
    AuthService->>Events: publish(UserAuthenticatedEvent)
    AuthService-->>SuccessHandler: AuthenticatedUser
    SuccessHandler->>SpringSecurity: ApplicationUserPrincipal in SecurityContext
    SuccessHandler->>Browser: Redirect /?logged_in=true
    Browser->>Browser: GET /api/v1/users/me
    Note over Browser,DB: Loads user from DB via CurrentUserPort + UserRepositoryPort
```

## Authentication Lifecycle

1. **Authorization** — Browser initiates Spotify OAuth (PKCE). State/verifier stored in cookie.
2. **Callback** — Spring Security exchanges authorization code; tokens stored in session.
3. **Provisioning** — `AuthenticationService.completeLogin()` runs in a transaction:
   - Reads session tokens via `OAuthSessionPort`
   - Fetches Spotify profile via `SpotifyProfilePort`
   - Creates or updates `User` aggregate via `UserService`
   - Persists encrypted credentials via `UserRepositoryAdapter`
   - Publishes `UserAuthenticatedEvent`
4. **Principal** — `ApplicationUserPrincipal` replaces raw OAuth principal with internal `UserId`.
5. **Subsequent requests** — `GET /api/v1/users/me` loads user from PostgreSQL using `CurrentUserPort`.

## Class Responsibilities

| Layer | Class | Responsibility |
|-------|-------|----------------|
| Domain | `User` | Aggregate root; profile sync, token lifecycle rules |
| Domain | `OAuthToken` | Value object for access/refresh tokens and expiry |
| Domain | `UserAuthenticatedEvent` | Domain event placeholder for downstream reactions |
| Application | `AuthenticationService` | Orchestrates post-login flow; transaction boundary |
| Application | `UserService` | Create/update user business rules |
| Application | `OAuthService` | Maps session tokens to domain `OAuthToken` |
| Application | `CredentialService` | Credential persistence validation (refresh extension point) |
| Application | `GetCurrentUserService` | Loads persisted user for `/users/me` |
| Infrastructure | `ProductionOAuthLoginSuccessHandler` | OAuth callback; delegates to use case |
| Infrastructure | `SpringOAuthSessionAdapter` | Reads Spring Security OAuth session |
| Infrastructure | `UserRepositoryAdapter` | JPA persistence with token encryption |
| Infrastructure | `AesGcmTokenEncryptionService` | AES-256-GCM encryption at rest |
| Infrastructure | `ApplicationUserPrincipal` | Security principal with internal user ID |
| Infrastructure | `SecurityContextCurrentUserAdapter` | Resolves `UserId` from security context |

## Persistence Strategy

- **User data** — PostgreSQL `users` table (Flyway V1 + V2).
- **Tokens** — Encrypted with AES-256-GCM before INSERT/UPDATE; decrypted on read.
- **Key management** — `TOKEN_ENCRYPTION_KEY` environment variable (Base64-encoded 32-byte key).
- **Uniqueness** — `spotify_user_id` unique constraint; concurrent first-login handled via retry-on-conflict in `UserService`.

## Transaction Boundaries

`AuthenticationService.completeLogin()` is `@Transactional`. User lookup, profile sync, and credential persistence commit atomically. Spotify profile fetch occurs before persistence; network failure rolls back the transaction if persistence had started.

## Future Token Refresh Strategy

1. `User.requireValidToken()` detects expiry (domain rule).
2. `SpotifyTokenRefreshService` calls Spotify token endpoint (already scaffolded).
3. `CredentialService.persistCredentials()` updates encrypted tokens after refresh.
4. `SpotifyOAuthService.ensureValidToken()` orchestrates refresh for API adapters.

TODO: Wire refresh into `SpotifyProfileAdapter` and playlist adapters when implementing API calls.

## Configuration

```env
TOKEN_ENCRYPTION_KEY=<openssl rand -base64 32>
DATABASE_URL=jdbc:postgresql://localhost:5432/spotify_ai
SPOTIFY_CLIENT_ID=...
SPOTIFY_CLIENT_SECRET=...
```

Run with PostgreSQL:

```powershell
# Local development (activates the oauth slice via profile group, DEBUG logging)
mvn spring-boot:run "-Dspring-boot.run.profiles=local"

# Auth slice only, production-like logging
mvn spring-boot:run "-Dspring-boot.run.profiles=oauth"
```

Then open http://127.0.0.1:8080 — the landing page shows the Spotify login button.

## Security Notes

- OAuth tokens never appear in API responses, logs, or Swagger schemas.
- `ApplicationUserPrincipal` exposes only internal user ID and Spotify profile attributes.
- Re-login updates tokens and profile; refresh token rotation deferred to refresh slice.
