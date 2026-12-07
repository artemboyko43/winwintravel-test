# WinWin backend test

Two Spring Boot services and Postgres, started with Docker Compose.

`auth-api` on port 8080 registers a user, returns a JWT, and accepts `POST /api/process`. It sends the text to `data-api` and stores one row in `processing_log`. `data-api` on port 8081 reverses the text by Unicode code point, then uppercases it with the root locale. `hello` becomes `OLLEH`.

## Prerequisites

- JDK 21
- Maven 3.9 or newer
- Docker with Compose v2

## Run

The images copy jars built on the host, so package first.

```bash
mvn -f auth-api/pom.xml clean package -DskipTests
mvn -f data-api/pom.xml clean package -DskipTests
docker compose up -d --build
```

Postgres is published on host port 5432. If that port is already in use:

```bash
POSTGRES_PUBLISH_PORT=5433 docker compose up -d --build
```

Wait until both health checks answer:

```bash
curl -sS http://localhost:8080/api/health
curl -sS http://localhost:8081/api/health
```

Both return `{"status":"up"}`.

Stop the stack with `docker compose down`.

## Check

Register and log in. The sample password is `pass`.

```bash
curl -sS -X POST http://localhost:8080/api/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"email":"a@a.com","password":"pass"}'
```

`201` and `{"id":"...","email":"a@a.com"}`. Registering that email again returns `409`.

```bash
curl -sS -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"a@a.com","password":"pass"}'
```

`200` and `{"token":"..."}`. Pass the token to process:

```bash
curl -sS -X POST http://localhost:8080/api/process \
  -H 'Authorization: Bearer <token>' \
  -H 'Content-Type: application/json' \
  -d '{"text":"hello"}'
```

`{"result":"OLLEH"}`. The same call without `Authorization` returns `401`.

`data-api` answers `403` when `X-Internal-Token` is missing, and the same `403` when the value is wrong:

```bash
curl -sS -X POST http://localhost:8081/api/transform \
  -H 'Content-Type: application/json' \
  -d '{"text":"hello"}'

curl -sS -X POST http://localhost:8081/api/transform \
  -H 'Content-Type: application/json' \
  -H 'X-Internal-Token: nope' \
  -d '{"text":"hello"}'
```

The log row:

```bash
docker compose exec -T postgres \
  psql -U winwin -d winwin \
  -c "select u.email, l.input_text, l.output_text, l.created_at from processing_log l join users u on u.id = l.user_id;"
```

One row: `a@a.com`, `hello`, `OLLEH`. The password column holds a bcrypt hash.

## Configuration

`auth-api` reads:

| Variable | Role |
| --- | --- |
| `POSTGRES_URL` | JDBC URL. Compose uses `jdbc:postgresql://postgres:5432/winwin` |
| `POSTGRES_USER`, `POSTGRES_PASSWORD` | Database login |
| `JWT_SECRET` | HMAC key, at least 32 bytes. A shorter value stops startup |
| `INTERNAL_TOKEN` | Shared secret sent as `X-Internal-Token` |
| `DATA_API_URL` | Defaults to `http://data-api:8081` |

`data-api` reads the same `INTERNAL_TOKEN`. A blank value stops startup.

The values in `docker-compose.yml` are for this local run. Leave passwords, password hashes, JWTs, and `INTERNAL_TOKEN` out of logs.

## Tests

```bash
mvn -f auth-api/pom.xml test
mvn -f data-api/pom.xml test
```

The `auth-api` tests need a running Docker daemon. They start Postgres 16 through Testcontainers.
