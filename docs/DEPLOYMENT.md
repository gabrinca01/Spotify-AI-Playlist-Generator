# Deployment Guide

## Environments

| Environment | Purpose | Database | AI Model |
|-------------|---------|----------|----------|
| local | Development | Docker PostgreSQL | gpt-4o-mini |
| staging | Pre-production validation | Managed PostgreSQL | gpt-4o-mini |
| production | Live service | Managed PostgreSQL (HA) | gpt-4o |

## Environment Variables

All secrets configured via environment variables. See `.env.example` for the full list.

| Variable | Required | Description |
|----------|----------|-------------|
| `SPOTIFY_CLIENT_ID` | Yes | Spotify app client ID |
| `SPOTIFY_CLIENT_SECRET` | Yes | Spotify app client secret |
| `OPENAI_API_KEY` | Yes | OpenAI API key |
| `DATABASE_URL` | Yes | JDBC connection string |
| `DATABASE_USERNAME` | Yes | Database user |
| `DATABASE_PASSWORD` | Yes | Database password |
| `CORS_ALLOWED_ORIGINS` | No | Frontend origin (default: localhost:3000) |
| `TRACING_SAMPLE_RATE` | No | Trace sampling (default: 0.1) |

## Docker Deployment

### Build

```bash
docker build -t spotify-ai-playlist-generator:latest .
```

### Run with Docker Compose

```bash
# Start PostgreSQL only
docker compose up postgres -d

# Start full stack (app + postgres)
docker compose --profile full up -d
```

### Health Checks

| Probe | Endpoint | Purpose |
|-------|----------|---------|
| Liveness | `/actuator/health/liveness` | Process is alive |
| Readiness | `/actuator/health/readiness` | Ready to accept traffic |
| Startup | `/actuator/health` | All dependencies healthy |

## Kubernetes (Reference)

```yaml
# Skeleton — adapt for your cluster
apiVersion: apps/v1
kind: Deployment
metadata:
  name: spotify-ai
spec:
  replicas: 2
  template:
    spec:
      containers:
        - name: app
          image: spotify-ai-playlist-generator:latest
          ports:
            - containerPort: 8080
          envFrom:
            - secretRef:
                name: spotify-ai-secrets
          livenessProbe:
            httpGet:
              path: /actuator/health/liveness
              port: 8080
          readinessProbe:
            httpGet:
              path: /actuator/health/readiness
              port: 8080
          resources:
            requests:
              memory: "512Mi"
              cpu: "250m"
            limits:
              memory: "1Gi"
              cpu: "1000m"
```

## Database Migrations

Flyway runs automatically on startup. For manual migration:

```bash
mvn flyway:migrate -Dflyway.url=$DATABASE_URL
```

## Monitoring

| Endpoint | Purpose |
|----------|---------|
| `/actuator/prometheus` | Prometheus metrics scrape |
| `/actuator/health` | Health status |
| `/actuator/metrics` | Micrometer metrics |

Key metrics to alert on:
- `playlist.generation.total{status="failure"}` — generation failure rate
- `spotify.api.rate_limit` — Spotify rate limit hits
- `ai.intent.extraction.errors` — AI extraction failures
- Circuit breaker state transitions

## Rollback

1. Deploy previous container image tag
2. Flyway does not auto-rollback — create compensating migration if needed
3. Feature flags allow disabling features without redeployment
