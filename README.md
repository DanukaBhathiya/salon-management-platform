# salon-management-platform

Multi-tenant salon management and online booking platform. In early development: see
[docs/ASSESSMENT.md](docs/ASSESSMENT.md) for the plan and decisions.

## What works

Register, sign in and out, create a salon, and add, edit, deactivate and reactivate its services.
Each salon's data is isolated in the API and by PostgreSQL Row-Level Security.

## Layout

| Path | Contents |
|---|---|
| `backend/salon-api` | Spring Boot REST API (Java 21) |
| `frontend/salon-web` | React web app |
| `docker-compose.yml` | Local PostgreSQL |

## Run locally

Needs Java 21, Node 26 and Docker. Commands are for PowerShell, from the repository root.

1. Create your settings file (once): `Copy-Item .env.example .env`
2. Start the database: `docker compose up -d --wait`
3. Start the API: `cd backend/salon-api; .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"`
4. In another terminal, start the web app: `cd frontend; npm ci; npm run dev`

| Address | What |
|---|---|
| http://localhost:5173 | Web app |
| http://localhost:8080/actuator/health | API health |
| http://localhost:8080/swagger-ui.html | API docs (local profile only) |

The first start of the database also creates the restricted role that the API uses.

The database uses port 5433 so it does not clash with a PostgreSQL already on 5432.

## Test

- Backend, with Docker running: `cd backend/salon-api; .\mvnw.cmd verify`
- Frontend: `cd frontend; npm run lint; npm test; npm run build`
