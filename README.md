# DevPulse

A developer productivity workspace for AI-assisted code reviews, bug analysis, test generation and technical documentation. Submit a snippet or repository file, inspect findings with severity and line references, and generate tests and docs. The interface works with a deterministic local analyzer out of the box; configure an OpenAI API key for LLM-powered results.

## Stack

Java 21 · Spring Boot 3 · React · TypeScript · PostgreSQL · Docker · OpenAI API

## Run locally

Requirements: Java 21, Node 20+, npm. PostgreSQL and OpenAI are optional for local development.

1. Copy `.env.example` to `.env` and add an OpenAI key if desired.
2. Install Gradle 8+ and start the API: `gradle -p backend bootRun`.
3. Start the UI in another terminal: `cd frontend && npm install && npm run dev`.
4. Open the Vite URL, usually `http://localhost:5173`.

Or run the full stack with Docker Compose: `docker compose up --build`. Set `OPENAI_API_KEY` in `.env` to enable model-backed analysis. Without one, the API uses local rules and remains fully usable.

## API

All routes are prefixed `/api`: `GET /health`, `GET /dashboard`, `GET /repositories`, `GET /issues`, `GET /activity`, `GET /analyses`, `POST /analyze`, `POST /generate/tests`, `POST /generate/docs`, `POST /analyze/bugs`, `GET /analyses/{id}`, `DELETE /analyses/{id}`. Swagger UI is at `/swagger-ui.html` when the backend is running.

The analysis record is persisted in PostgreSQL when configured. For a quick local start without a database, set `SPRING_PROFILES_ACTIVE=local`; the H2 in-memory profile is used.
