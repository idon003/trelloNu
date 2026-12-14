# trelloNu: University Ticketing Backend

A role-aware **ticketing and request-routing REST API** for a university, built with **Java 17, Spring Boot 3 and PostgreSQL**. Students and staff file requests (tickets) addressed to a university department, such as the Registrar, Library or Student Support. A member of that department picks the ticket up, works it to completion, and talks to the requester in a per-ticket chat. The workflow is Trello-like: tickets move through a lifecycle and are always visible to the people who need to act on them.

> Senior-year university project. It is a working, containerised, documented API, not a tutorial clone.

---

## At a glance

| | |
|---|---|
| **Language / runtime** | Java 17 |
| **Framework** | Spring Boot 3.3 (Web, Data JPA, Security, Validation) |
| **Database** | PostgreSQL (Hibernate/JPA) |
| **Auth** | Stateless JWT (HS512), BCrypt password hashing, role-based authorisation |
| **API docs** | OpenAPI 3 / Swagger UI with a Bearer-token scheme |
| **Build / deploy** | Maven wrapper, multi-stage Dockerfile, docker-compose |
| **Size** | ~1,700 lines of Java across 41 source files, in a layered architecture |

---

## What it does

1. **Accounts and roles.** Users register with one of 8 roles: `STUDENT`, `DSS`, `USM`, `UMC`, `REGISTRAR`, `LIBRARY`, `CAC`, `ADMIN`. They log in and receive a JWT.
2. **Ticket creation and routing.** A user creates a ticket addressed to a department role (`POST /api/tickets/createTicket/{role}`). The ticket starts as `PENDING` and appears in that department's queue.
3. **Self-assignment.** A staff member whose role matches the ticket's target role claims it. It moves to `IN_PROGRESS`. The system refuses a claim if the ticket is already taken or belongs to another department.
4. **Resolution.** The assignee updates the status (`IN_PROGRESS`, `COMPLETED`, `CANCELED`). The creator can edit the title, description and priority.
5. **Per-ticket chat.** Each ticket gets a chat room created atomically with the ticket. Only the ticket owner and the assignee can post.
6. **Admin tools.** Admins can list, view, edit and delete users, and can list and delete all tickets.

### Ticket lifecycle

```
PENDING ──(staff self-assigns)──▶ IN_PROGRESS ──▶ COMPLETED
                                       └────────▶ CANCELED
```

---

## Architecture

A conventional layered design with a clear separation of concerns:

```
controllers/   HTTP layer: request mapping, @PreAuthorize rules, Swagger annotations
services/      Business rules: assignment, permissions, chat membership
repository/    Spring Data JPA repositories + custom JPQL
models/        JPA entities: Ticket, Chat, Message (+ status/priority enums)
accounts/      User (implements UserDetails) and Role
dto/           Validated request/response objects, JwtTokenProvider
configurations/ SecurityConfig, JwtAuthenticationFilter, OpenAPIConfig
```

Request flow: `JwtAuthenticationFilter` → `SecurityFilterChain` → `@PreAuthorize` → Controller → Service → Repository → PostgreSQL.

---

## Design decisions worth noting

**Security**
- **Stateless authentication.** A custom `OncePerRequestFilter` validates the Bearer token on every request and builds the `SecurityContext` from it. There is no server-side session, so the API scales horizontally and suits a separate SPA frontend.
- **BCrypt** password hashing through Spring's `PasswordEncoder`. Plain-text passwords are never stored.
- **Layered authorisation.** Coarse rules sit at the edge (`/api/auth/**` and Swagger are public, everything else needs a token). Fine-grained rules use method-level `@PreAuthorize` (e.g. `hasRole('ADMIN')`). Ownership and role checks (who may assign, who may update, who may chat) are enforced again in the service layer, so a controller mistake cannot bypass them.
- **Identity comes from the token, not the request.** The caller's user ID and role are resolved from the authenticated principal. Clients cannot pass their own user ID to create or assign a ticket.
- **No secrets in source.** The JWT signing key and database credentials come from environment variables (see `.env.example`). The app refuses to start if `JWT_SECRET` is missing or shorter than 32 characters.
- **Least-privilege registration.** Public sign-up always creates a `STUDENT`. Staff and admin accounts are created by an admin through `POST /api/user/staff`.
- **Restricted CORS.** One explicit origin with credentials enabled, instead of a wildcard.
- **Input validation** with Jakarta Bean Validation (`@Valid`, `@NotBlank`, `@Email`, `@Size(min = 8)` on passwords). API responses use a `UserResponse` DTO, so password hashes and reset tokens never leave the service.

**Data modelling and performance**
- **UUID primary keys** avoid guessable, enumerable IDs.
- **Indexes on the hot paths.** `Ticket` has indexes on `status`, `assignedRole` and a composite `(assignedRole, status)`. The composite index matches the most common query, a department's pending queue.
- **Priority-aware ordering.** Queue queries sort `HIGH → MEDIUM → LOW` with a JPQL `CASE` expression, because an alphabetical sort of the enum would give the wrong order.
- **Pagination everywhere it matters.** List endpoints return Spring `Page` objects with configurable `page`, `size`, `sortBy` and `direction`.
- **Audit timestamps.** `@CreationTimestamp`/`@UpdateTimestamp` on users and `@PrePersist`/`@PreUpdate` on tickets.
- **Composable filtering.** One endpoint filters by any combination of status, priority and role, using null-tolerant JPQL.

**Business logic**
- **Rule-driven self-assignment.** It rejects already-assigned tickets and tickets for the wrong department, and keeps the chat's assignee in sync with the ticket.
- **Chat access control.** The sender is always the authenticated user. Reading and posting are limited to the ticket owner, the assignee and admins.
- **Transactional chat creation.** A ticket and its chat are created together, and creating a second chat for the same ticket is rejected.

**Developer and operations experience**
- **Self-documenting API.** Swagger UI is grouped into Authentication, User Management and Ticket Service tags, with a Bearer-auth button so every endpoint can be tried live.
- **Multi-stage Docker build.** Maven builds in one stage, and only the jar ships in a slim JRE-based runtime image.
- **Externalised configuration.** Datasource and JPA settings come from environment variables, not hard-coded values.
- **Unit tests.** `TicketTest` has 14 JUnit 5 tests, including parameterised (`@EnumSource`) and repeated tests, covering the ticket entity's behaviour and lifecycle hooks.

---

## API overview

All endpoints except `/api/auth/**` need `Authorization: Bearer <token>`. Interactive docs are at `/swagger-ui/index.html` once the app is running.

### Authentication: `/api/auth`
| Method | Path | Description |
|---|---|---|
| POST | `/register` | Register a student account |
| POST | `/login` | Returns `{ "access": "<jwt>" }` |

### Users: `/api/user`
| Method | Path | Access | Description |
|---|---|---|---|
| GET | `/profile` | authenticated | Own profile |
| PUT | `/update` | authenticated | Update own profile |
| POST | `/change-password` | authenticated | Verifies the old password and checks the confirmation |
| POST | `/staff` | ADMIN | Create a user with a chosen role |
| GET | `/all` | ADMIN | List users |
| GET / PUT | `/{id}` | ADMIN | View / edit a user |
| DELETE | `/delete/{id}` | ADMIN | Delete a user |

### Tickets: `/api/tickets`
| Method | Path | Access | Description |
|---|---|---|---|
| POST | `/createTicket/{role}` | authenticated | Create a ticket for a department |
| GET | `/` | authenticated | Tickets I created |
| GET | `/{status}` | authenticated | My tickets by status (paged, sortable) |
| GET | `/pendingTickets` | authenticated | Pending queue for my role |
| POST | `/{ticketId}` | role match | Assign ticket to myself |
| GET | `/to-do` | authenticated | My in-progress assignments |
| GET | `/completed` | authenticated | Tickets I completed |
| PUT | `/{ticketId}` | creator or assignee | Update (fields depend on who you are) |
| GET | `/filter` | authenticated | Filter by status / priority / role |
| GET | `/{ticketId}/details` | authenticated | Ticket details |
| GET | `/all` | ADMIN | All tickets (paged) |
| DELETE | `/{ticketId}` | ADMIN | Delete ticket |

### Chat: `/api/chats`
| Method | Path | Description |
|---|---|---|
| GET | `/{ticketId}` | Get the chat for a ticket (owner, assignee, admin) |
| GET | `/{chatId}/messages` | Messages, oldest first (owner, assignee, admin) |
| POST | `/{chatId}/messages` | Post a message (owner and assignee only; sender taken from the token) |

---

## Getting started

### Prerequisites
- JDK 17+ (or Docker)
- A PostgreSQL database

### Run locally

```bash
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/trello_db
export SPRING_DATASOURCE_USERNAME=postgres
export SPRING_DATASOURCE_PASSWORD=<your-password>
export SPRING_JPA_HIBERNATE_DDL_AUTO=update
export JWT_SECRET=$(openssl rand -base64 48)   # at least 32 characters

./mvnw spring-boot:run
```

The API is served on `http://localhost:8080` and Swagger UI at `http://localhost:8080/swagger-ui/index.html`.

### Run with Docker

```bash
docker build -t trello-nu .
docker run -p 8080:8080 \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://<host>:5432/<db> \
  -e SPRING_DATASOURCE_USERNAME=<user> \
  -e SPRING_DATASOURCE_PASSWORD=<password> \
  -e SPRING_JPA_HIBERNATE_DDL_AUTO=update \
  -e JWT_SECRET=<random-string-of-32+-chars> \
  trello-nu
```

With docker-compose, copy `.env.example` to `.env`, fill it in, then run `docker compose up --build`.

### Run the tests

```bash
./mvnw test
```

### Quick try

```bash
curl -X POST localhost:8080/api/auth/register -H 'Content-Type: application/json' \
  -d '{"firstName":"Ada","lastName":"Lovelace","email":"ada@example.com","password":"changeme123"}'

# Self-registration always creates a STUDENT account
curl -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"ada@example.com","password":"changeme123"}'
```

---

## Roadmap and known limitations

This is a student project and still evolving. The next steps are:

- **Secrets management.** Move from environment variables to a managed secret store and add token refresh/rotation.
- **Real-time chat.** Add a WebSocket/STOMP layer on top of the existing REST chat. The WebSocket dependency is already in the project.
- **Notifications.** Email on status change and password reset. The mail starter is included, and the code is drafted but disabled.
- **Test depth.** Add service-layer and MockMvc/Testcontainers integration tests.
- **Error handling.** Add a global `@ControllerAdvice` that maps exceptions to consistent HTTP status codes and error bodies.
- **Schema migrations.** Replace Hibernate `ddl-auto=update` with Flyway or Liquibase.

---

## Skills demonstrated

Spring Boot · Spring Security · JWT · REST API design · JPA/Hibernate · PostgreSQL · JPQL and indexing · Pagination · Bean Validation · OpenAPI/Swagger · Docker (multi-stage) · JUnit 5 · Role-based access control · Layered architecture · Git
