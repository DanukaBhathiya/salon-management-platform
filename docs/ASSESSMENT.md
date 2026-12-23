# Phase 0: Assessment and Implementation Plan

Date: 23 December 2026. Status: **proposed, awaiting product owner review.**
"Brief" means the PRD v1.0 dated 23 December 2026. Sections 1 and 2 describe the repository before step 1.1.

## 1. Repository assessment

| Area | Finding |
|---|---|
| Contents | One commit containing a one-line `README.md`. No code to preserve; everything in the brief is a gap. |
| GitHub visibility | **Public.** For a commercial product, decide whether that is intended before pushing code or this document. |
| Java / Maven | Temurin 21.0.13, Maven 3.9.14: ready |
| Node / npm | 26.13.0 (LTS) / 12.2.2: ready |
| Docker | CLI and Compose installed, but the engine was not running. Needed for local PostgreSQL and database tests. |
| `psql` | Not installed. Not required; use the one in the container. |

## 2. Where I recommend departing from the brief

| # | Brief | Problem | Recommendation |
|---|---|---|---|
| 1 | Spring Boot 3 | The last 3.x line (3.5) left free support on 30 June 2026. A scan of 3.5.16 found critical vulnerabilities with no free fix. | **Decided 23 December 2026: Spring Boot 4.2**, replacing an earlier decision to stay on 3. |
| 2 | `EXCLUDE` constraint on `appointments` | Allows only one employee per appointment, and cannot include buffers without distorting the displayed times. | Put the constraint on a separate `employee_reservations` table (section 5). |
| 3 | `tenants.plan_id` and `subscriptions.plan_id` | Two sources of truth that can disagree. | Derive the plan from the current subscription; drop `tenants.plan_id`. |
| 4 | `SUPER_ADMIN` among tenant roles | It has no tenant, so it does not fit `membership_roles`. | Separate `platform_user_roles`. |
| 5 | `employees.branch_id` | Employees may work at several branches. | `employee_branches`, with working hours held per branch. |
| 6 | Mapping tables without `tenant_id` | Cannot be protected by Row-Level Security (RLS) or tenant-safe foreign keys. | Add `tenant_id` to both mapping tables. |
| 7 | `database/migrations/` | Separates migrations from the application version that needs them. | `backend/salon-api/src/main/resources/db/migration/`. |
| 8 | `infrastructure/github-actions/` | GitHub only runs workflows in `.github/workflows/`. | Use `.github/workflows/`. |
| 9 | CI in Phase 6, audit in Phase 4, entitlements in Phase 5 | Expensive to retrofit. | CI and the audit log in Phase 1. Plan tables and `EntitlementService` in Phase 2, before the first limited feature. Portal and billing stay in Phase 5. |

## 3. Technology decisions

Versions checked against Maven Central, npm and endoflife.date on 23 December 2026.

| Concern | Choice | Reason |
|---|---|---|
| Backend | Java 21, Spring Boot 4.2.1 | Free support to 31 December 2027. Boot's dependency list manages Spring Security, Hibernate, Flyway, the PostgreSQL driver and Testcontainers. |
| Database | PostgreSQL 17 | Supported to November 2029. Chosen while on Boot 3.5; version 18 is now possible but not needed. IDs use the built-in `gen_random_uuid()`. Confirm the hosting provider offers 17 and `btree_gist`. |
| API docs | springdoc-openapi 3.3.0 | The release line for Boot 4. |
| Frontend | React 19.3, Vite 8.4, Tailwind 4.3, React Router 8, TanStack Query 5 | Current stable versions. |
| TypeScript | **6.0.x, not 7.1** | `typescript-eslint` currently accepts only versions below 6.1. |
| JWT | Spring Security's resource-server support | No extra JWT library needed. |
| Tests | JUnit, Testcontainers, Vitest, Playwright | Tests use real PostgreSQL; H2 has neither RLS nor exclusion constraints. |
| Redis | Deferred | Not needed for a single instance. Rate limiting starts in-process and must move to a shared store before running a second instance. |

**Frontend layout:** npm workspaces with `salon-web`, a shared package for UI and generated API types, and `admin-web` added in Phase 5.

**Sessions:** the access token lasts about 10 minutes and is held in memory. The refresh token is an HttpOnly, Secure, SameSite cookie, rotated on each use and stored hashed. Reusing an old refresh token revokes that session family. Refresh and logout also check the request's Origin.

## 4. Tenant isolation design

Four independent layers, so one coding mistake does not expose data:

1. **Context.** The access token names the active tenant. Each request rechecks membership and tenant status, so suspension takes effect immediately. Switching tenant issues a new token. Tenant IDs in request bodies are never trusted.
2. **Queries.** Tenant-owned repositories always filter by tenant. Another tenant's record returns `404`, which does not reveal that it exists.
3. **Foreign keys.** Tenant tables have `UNIQUE (tenant_id, id)`, and references between them use both columns. This matters because PostgreSQL's foreign-key checks bypass RLS.
4. **RLS.** Enabled and forced on tenant tables. The application connects as a role that neither owns tables nor has `BYPASSRLS`; Flyway uses a different role. Tenant and user IDs are set per transaction, so they cannot leak through the connection pool. A missing context returns no rows.

Some legitimate access crosses tenants and needs its own narrow path:

| Access | Path |
|---|---|
| Public salon search and profiles | Database views exposing only published, public columns |
| Public booking | Resolve the tenant from the published salon, then set the context |
| Customer's own bookings across salons | Read policy matching the signed-in user, through a DTO that omits salon notes |
| Listing a user's memberships at login | Policy on user ID |
| Super Admin | Separate service and database role; every action audited |
| Background jobs | Tenant ID in the job record; one tenant per transaction |

## 5. Booking design

`employee_reservations` holds one row for each period an employee is blocked:

```sql
CREATE TABLE employee_reservations (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      uuid NOT NULL,
    employee_id    uuid NOT NULL,
    appointment_id uuid NOT NULL,
    blocked        tstzrange NOT NULL CHECK (NOT isempty(blocked)),
    FOREIGN KEY (tenant_id, employee_id)    REFERENCES employees (tenant_id, id),
    FOREIGN KEY (tenant_id, appointment_id) REFERENCES appointments (tenant_id, id),
    EXCLUDE USING gist (tenant_id WITH =, employee_id WITH =, blocked WITH &&)
);
```

- `blocked` includes buffers; the appointment keeps the times shown to the customer.
- Cancellation, no-show and pending expiry delete the row, in the same transaction as the status change. Only the appointment module writes this table, and a test checks that reservations match active appointments.
- Branch is deliberately not in the constraint: one person cannot be in two branches at once.

**Booking transaction**

1. Load services, prices, durations and rules from the database.
2. Lock the employee row. Changes to that employee's leave, hours and breaks take the same lock, so leave cannot be added midway through a booking. Branch-hours changes instead list affected appointments for staff to resolve.
3. Recheck availability and calculate the end time and price.
4. Insert the appointment, items, status history, reservation and notification event together.
5. An overlap error from the constraint becomes `409 Conflict`.

For "any available employee", try eligible employees in a fixed fair order, each in a fresh transaction, and return `409` only when all fail. An idempotency key stops a retried request from booking twice.

**Status transitions**

| From | To |
|---|---|
| `PENDING` | `CONFIRMED`, `CANCELLED` |
| `CONFIRMED` | `CHECKED_IN`, `CANCELLED`, `NO_SHOW` |
| `CHECKED_IN` | `IN_PROGRESS`, `CANCELLED` |
| `IN_PROGRESS` | `COMPLETED` |
| `COMPLETED`, `CANCELLED`, `NO_SHOW` | None (final) |

Rescheduling changes the time, not the status, and is recorded in history.

## 6. Initial entity relationship plan

```mermaid
erDiagram
    USERS ||--o{ TENANT_MEMBERSHIPS : joins
    USERS ||--o{ PLATFORM_USER_ROLES : "platform staff"
    USERS ||--o{ REFRESH_TOKENS : has
    TENANTS ||--o{ TENANT_MEMBERSHIPS : has
    TENANT_MEMBERSHIPS ||--|{ MEMBERSHIP_ROLES : grants
    TENANTS ||--o{ SUBSCRIPTIONS : has
    PLANS ||--o{ SUBSCRIPTIONS : defines
    PLANS ||--o{ PLAN_FEATURES : includes
    TENANTS ||--o{ SALONS : owns
    SALONS ||--|{ BRANCHES : has
    BRANCHES ||--o{ BRANCH_OPENING_HOURS : opens
    BRANCHES ||--o{ BRANCH_CLOSURES : closes
    TENANTS ||--o{ SERVICES : defines
    TENANTS ||--o{ EMPLOYEES : employs
    USERS |o--o{ EMPLOYEES : "may log in as"
    EMPLOYEES ||--o{ EMPLOYEE_BRANCHES : "works at"
    BRANCHES ||--o{ EMPLOYEE_BRANCHES : staffs
    EMPLOYEES ||--o{ EMPLOYEE_SERVICES : performs
    SERVICES ||--o{ EMPLOYEE_SERVICES : "performed by"
    EMPLOYEE_BRANCHES ||--o{ EMPLOYEE_WORKING_HOURS : schedules
    EMPLOYEES ||--o{ EMPLOYEE_BREAKS : takes
    EMPLOYEES ||--o{ EMPLOYEE_LEAVES : takes
    TENANTS ||--o{ CUSTOMERS : serves
    USERS |o--o{ CUSTOMERS : "may be linked to"
    CUSTOMERS ||--o{ CUSTOMER_NOTES : has
    CUSTOMERS ||--o{ APPOINTMENTS : books
    BRANCHES ||--o{ APPOINTMENTS : receives
    APPOINTMENTS ||--|{ APPOINTMENT_ITEMS : contains
    EMPLOYEES ||--o{ APPOINTMENT_ITEMS : performs
    APPOINTMENTS ||--|{ APPOINTMENT_STATUS_HISTORY : records
    APPOINTMENTS ||--o{ EMPLOYEE_RESERVATIONS : blocks
    EMPLOYEES ||--o{ EMPLOYEE_RESERVATIONS : "blocked by"
```

- **Employee per item.** The employee sits on `appointment_items`, not `appointments`. The MVP screens assign one employee to the whole appointment; the schema allows several later.
- **Customers are per salon business.** A customer has one global login but a separate `customers` record in each tenant. Guest history is linked to a login only after that phone or email is verified; otherwise anyone could claim another person's bookings.
- **Hours** are local times interpreted in the branch's time zone. Appointments use `TIMESTAMPTZ`.
- **Tables the brief omits:** refresh and verification tokens, invitations, opening hours and closures, media files, customer consent, idempotency keys, and a notification outbox.
- **Missing API operations:** create and switch tenant, publish salon, edit branch, manage schedules and leave, invite staff, manual booking, and reschedule.

Each phase adds only the tables it needs.

## 7. Implementation plan

The brief's phase order holds, with the moves in section 2. Phase 1 is split into reviewable steps:

| Step | Deliverable | Done when |
|---|---|---|
| 1.1 | Repository layout, Docker Compose, Spring Boot and React skeletons, CI | A clean checkout builds, starts and passes CI |
| 1.2 | Database roles, first migrations, error format, structured logging | Migrations run on an empty database; the app role cannot bypass RLS |
| 1.3 | Registration, verification, login, refresh, logout, recovery, rate limits | Token reuse, expiry and lockout tests pass |
| 1.4 | Tenants, memberships, roles, tenant context, RLS, audit log | The cross-tenant tests below pass |
| 1.5 | Login and registration screens, OpenAPI, architecture and security docs | A user can sign in through the browser and reach only permitted routes |

**Progress, 23 December 2026.** At the product owner's request, a usable slice was built early: registration,
login, salon creation and service management, across steps 1.2 to 1.5 and part of Phase 2. Still missing from
Phase 1: email verification, account recovery, staff invitations, the audit log, structured logging, and the
architecture and security documents. A tenant currently stands in for the salon profile; the `salons` and
`branches` tables come in Phase 2.

**Isolation tests for 1.4:** changed IDs in paths, queries and bodies; foreign keys pointing at another tenant; missing context; connection reuse between tenants; suspended tenant or membership; and an automated check that every table with `tenant_id` has forced RLS.

| Later phase | Main focus | Extra gate |
|---|---|---|
| 2. Salon operations | Onboarding, branches, services, employees, schedules, entitlements | Free-plan limits hold under simultaneous requests |
| 3. Appointment engine | Discovery, availability, booking, calendar | Design review first; many simultaneous requests for one slot give exactly one booking |
| 4. Customers and operations | Notifications, history, reports, employee view | Retries do not knowingly send duplicates |
| 5. SaaS management | Admin portal, plans, subscriptions, invoices | Expired plans keep data readable and exportable |
| 6. Production readiness | Load, security, backup and monitoring | A backup has actually been restored |

## 8. Risks

| Risk | Impact | Mitigation |
|---|---|---|
| Tenant data leak | Critical | Four layers and automated tests from Phase 1 |
| Double booking | Critical | Database constraint, employee lock, concurrency tests |
| Public booking spam blocks calendars | High | Rate limits, contact verification, limits on active bookings, pending expiry |
| Personal data obligations | High | Collect little, record consent, define retention; get Sri Lankan legal advice before the pilot |
| SMS cost or sender approval delays | Medium | Start with email; use a provider interface; contact SMS providers early |
| Scope exceeds team capacity | High | Pilot after a reduced Phase 5: tenant administration and Free-plan limits, without automated billing |
| Vulnerable dependencies | High | CI scans the built JAR and frontend packages, and fails on high or critical findings; plan the next Boot upgrade before December 2027 |
| Super Admin compromise | High | Multi-factor login before production, separate path, full audit |

## 9. Decisions needed

### Before Phase 1

1. **Spring Boot version:** decided, 4.2 (4.2.1).
2. **Should the repository be public?** Recommended: private.
3. **Java package name:** decided, `io.github.danukabhathiya.salon`.

### Before the phase shown

These are proposed defaults, not decided policy. Items marked † would be settings per salon.

| Brief §18 item | Proposed default | Needed by |
|---|---|---|
| 1. Plan limits and prices | Free: 1 branch, 3 employees, as editable demo data. No proposed prices. | Phase 2 (limits), 5 (prices) |
| 2. Guest booking | Allowed, with a verified phone or email | Phase 3 |
| 3. Confirmation † | Automatic; salon can require approval, with pending bookings expiring after 2 hours | Phase 3 |
| 4. Any available employee † | Yes | Phase 3 |
| 5. Cancel/reschedule † | Up to 4 hours before; staff can override | Phase 3 |
| 6. Buffer and notice † | No buffer; 1 hour minimum notice; 60 days maximum ahead | Phase 3 |
| 7. Walk-ins | Yes, entered by staff | Phase 3 |
| 8. Email/SMS | Local mail catcher in development; email first in production; SMS provider undecided | Email before pilot, SMS in Phase 4 |
| 9. Payments | Manual records only for MVP | Phase 5 |
| 10. Retention and deletion | No default proposed; needs legal advice | Before pilot |
| 11. Several salon brands per tenant | Schema supports it; MVP allows one | Phase 2 |
| 12. Branch-specific services and prices | Not in MVP; can be added as optional overrides | Phase 2 |

## 10. Not yet verified

- Step 1.1 built and ran locally on 23 December 2026. The GitHub Actions workflow has not run yet, because nothing has been pushed.
- The SQL in section 5 has not been run. `btree_gist` is confirmed available in the local PostgreSQL 17 image.
- The brief's schedule, performance and availability targets have not been validated.
