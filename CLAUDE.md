# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Overview

<!-- @AI-Begin kM2x8 20260918 Claude Code -->
`database-web` is a Spring Boot web application for managing multiple database systems (Oracle, MySQL, 达梦/DM, GaussDB, Redis, Kafka) with an integrated AI assistant (NL2SQL, optimization, audit, chat). The React/TypeScript frontend is built and bundled into the same executable JAR as static resources, so one `java -jar` serves both UI and API under the context path **/database-web** (base `application.yml` port 8084; the `local` profile overrides to 8083).
<!-- @AI-End kM2x8 20260918 Claude Code -->

## Build & Run

The backend and frontend are one Maven build: `frontend-maven-plugin` downloads Node v18.17.0, runs `npm install` + `npm run build` in `client/`, then `maven-resources-plugin` copies `client/build` into `classes/static`.

```bash
# Full build (auto-builds frontend), produces target/database-web-1.0.5.jar
mvn clean package -DskipTests
./package.sh          # Linux/Mac wrapper; sets JAVA_HOME to JDK 21 (override via JDK21_PATH)
package.bat           # Windows wrapper

mvn spring-boot:run   # Run backend only (expects client/build to already exist for static UI)
java -jar target/database-web-1.0.5.jar --server.port=8080
```

<!-- @AI-Begin qT7w3 20260918 Claude Code -->
Requires **JDK 21** and Maven 3.6+. App URL: `http://localhost:<port>/database-web/` (API under `/database-web/api`, logical paths stay `/api/...`; H2 console at `/database-web/h2-console` in H2 mode). The context path is `server.servlet.context-path` (default `/database-web`, override with `SERVER_SERVLET_CONTEXT_PATH=/` for root deployment).
<!-- @AI-End qT7w3 20260918 Claude Code -->

### Backend tests

```bash
mvn test                                   # all tests
mvn test -Dtest=ClassName                  # single test class
mvn test -Dtest=ClassName#methodName       # single test method
```

### Frontend dev (iterating on UI only)

```bash
cd client
npm install
<!-- @AI-Begin nB5r9 20260918 Claude Code -->
npm start        # CRA dev server on :3000, proxies /api (rewritten to /database-web/api) to http://localhost:8083 (see package.json "proxy"); PUBLIC_URL is forced to '' in dev
<!-- @AI-End nB5r9 20260918 Claude Code -->
npm run build
```

Run the backend (`mvn spring-boot:run`) alongside `npm start` so the proxy has a target. `prestart`/`prebuild` run `scripts/copy-monaco-assets.js` to stage the Monaco editor workers.

## Architecture

### Layering (backend, `src/main/java/com/database/`)

Strict `controller → service (interface) → impl → repository (Spring Data JPA) → H2`. Controllers only handle request/validation/response; business logic lives in `service/impl/*Impl`. Models in `model/`, JPA repos in `repository/`, transport objects in `dto/` (domain-split subpackages, e.g. `dto/kafka`).

H2 (`./data/database.mv.db`) is **internal storage only** — it persists connection configs, users, query history, system settings, Kafka audit/history tables. The databases users actually operate on are reached at runtime via JDBC/Jedis/Kafka clients built from saved `ConnectionDTO` records.

### Multi-database dispatch

`enums/DatabaseType` is the discriminator across the codebase. `util/ConnectionManager` is the central runtime connection layer: it pools JDBC connections, builds Jedis (standalone/cluster) clients, and Kafka `AdminClient`s, dispatching by `DatabaseType`. New database support means extending `DatabaseType`, `ConnectionManager`, and the relevant service impls — grep `DatabaseType` to find every dispatch site.

### Kafka subsystem

Kafka connections reuse the same "connection config" entries (`databaseType=kafka`). Client wiring lives in `kafka/` (`KafkaClientPropertiesFactory`, `KafkaMessageOperations`, `KafkaConsumerGroupOperations`); REST surface is `KafkaController` + `KafkaServiceImpl`. Message deletes and consume sampling are written to internal H2 audit/history tables. Lag thresholds come from `SystemSettings` (`kafka_lag_warning_threshold` / `kafka_lag_critical_threshold`). Authoritative contract: `SPEC.md`; task breakdown: `TASKS.md`.

### AI subsystem

`service/ai/` is provider-agnostic: `LLMProvider` + `LLMProviderResolver` abstract the model backend (OpenAI-compatible HTTP via okhttp). Feature services — `SQLGenerationService` (NL2SQL), `SQLOptimizationService`, `SQLAuditService`, `SQLAutocompleteService`, `SQLErrorFixService`, `QueryAnalysisService`, `ChatService`, `DatabaseInsightsService` — share `SchemaService` (schema context), `AIGovernanceService` (rate-limit/governance), and `AIResponseCacheService` (Caffeine cache). Endpoints are annotated `@AIEndpoint`. Model config is managed at runtime (`AIModelConfigService`) and overridable via env vars (e.g. `DOUBAO_API_KEY`, `DOUBAO_BASE_URL`, `DOUBAO_MODEL`).

### Security & request pipeline

- **JWT auth**: `filter/JwtAuthenticationFilter` + `config/SecurityConfig` + `util/JwtUtil`. Three roles in `enums/UserRole`: `ADMIN`, `EXECUTE`, `QUERY`.
- **Role enforcement**: method-level `@RequireRole` annotation, applied by `aspect/RoleAspect`.
- **Payload encryption**: `filter/EncryptedPayloadFilter` (`@Order(-100)`) transparently decrypts request bodies carrying `encryptedKey`/`encryptedData`/`iv` for configured sensitive paths (e.g. connection endpoints), via `TransmitCryptoService`. Login/change-password are intentionally excluded (plaintext). The frontend counterpart is `client/src/utils/transmitCrypto.ts`. Because it rewrites the body, it uses `CachedBodyRequestWrapper`.
- Default seed user (`DataInitializer`): `query` / `query` (QUERY role).

### Frontend (`client/src/`)

React 18 + TypeScript + Ant Design 5, CRA (react-scripts). Routing in `components/AllRoutes.tsx` with `ProtectedRoute`; route-level caching via `PageCacheContext` + `RouteCacheWrapper`/`CachedRoute` (keep-alive style). State via React Context (`contexts/`: `AuthContext`, `AIConfigContext`, `PageCacheContext`). API calls go through the single axios instance in `utils/api.ts`. SQL editing uses Monaco (`SqlEditor.tsx`, `QueryEditor.tsx`) with custom autocomplete (`utils/sqlAutocomplete.ts`), formatting (`utils/sqlFormatter.ts`), and multi-statement splitting (`utils/sqlSplitter.ts`). Major feature panels are top-level components: `KafkaManager`, `RedisManager`, `DatabaseExplorer`, `BatchExecution`, `StatisticsQuery`, `AIChat`, `Settings`, `UserManagement`.

## Configuration

<!-- @AI-Begin vC8p4 20260918 Claude Code -->
- `application.yml` — base config (port 8084, `server.servlet.context-path: /database-web`, H2 datasource, Tomcat tuning, multipart 100MB, JWT, Redis, AI). Active profile defaults to `dm` (`SPRING_PROFILES_ACTIVE`); the `local` profile overrides the port to 8083.
<!-- @AI-End vC8p4 20260918 Claude Code -->
- `application-local.yml` — local overrides; copy from `application-local.yml.example`.
- Override via CLI args (`--server.port=`, `--spring.config.location=`) or env vars (`SERVER_PORT`, `JWT_SECRET`, AI keys).

## Project conventions (from `.cursor/rules/`)

These rules are enforced for this repo — read them before non-trivial work:

- **AI code markers** (`.cursor/rules/AICodeMarker-*` and global rule): every block you newly add or modify must be wrapped in paired `// @AI-Begin <ID> <yyyyMMdd> <Editor>` / `// @AI-End ...` comments (HTML comments in Vue/HTML templates, XML comments in pom/xml). Wrap **only the lines you actually changed** — never a whole untouched method or the whole file; use a separate unique 5-char ID per distinct block; date is Beijing time (UTC+8).
- **Dev change log**: after any file add/modify/delete, append an entry to `devLogs/YYYY-MM-DD.md` (Beijing-time, second precision; operator from `git config user.name`). Pure read/explain turns don't log.
- **TDD** (`CTJ-TDD-Mandatory.md`, always-on): test-first — create `src/test/java/**/*Test.java`, see it fail (Red), implement minimally (Green), refactor, with `mvn test` green at each gate.
- **Java backend rules** (`CTJ-Java后端rule.md`): interface + `Impl` naming, no cross-layer calls, SLF4J `@Slf4j` with placeholder logging (no string concat, no `System.out`), methods ≤80 lines, ≤6 params, parameterized exceptions with error codes.
