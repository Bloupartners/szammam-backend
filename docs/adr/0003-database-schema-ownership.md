# ADR 0003: The database schema lives in szammam-db

Status: proposed (#45, Jira SZAM-68, SZAM-69, SZAM-71, SZAM-76) — records how the code works today; the team confirms it and updates the Jira tickets

## Context

The Jira Sprint 0/1 tickets expect Flyway migrations in this repository (`V1__...` for users and roles, then suppliers, products, categories). The code works differently:

- The schema is owned by the separate **szammam-db** project: Flyway migrations in `db/migration` (V1–V16 today), the dev seed in `db/seed/dev`, roles and database created by `db/bootstrap/bootstrap.sql`, everything in schema `app`.
- The API connects as `szammam_app`, which can read and write data but not change the schema. Hibernate runs with `ddl-auto: validate`: it only checks that the entities match the tables at startup.
- This repository uses Flyway **only in tests** (`flyway-core`, test scope): Testcontainers builds the test database from szammam-db's bootstrap and migrations (`SZAMMAM_DB_DIR`, or szammam-db's `main` in CI).
- Local Kubernetes runs the same migrations as a Job from the szammam-db checkout ([ADR 0001](0001-kubernetes-locally.md)).

The options from #45:

- **A. Keep szammam-db as the owner** (what the code does).
- **B. Move the migrations into this repository** (what Jira describes).

## Decision

**A.** szammam-db stays the single owner of the schema; this repository never migrates.

- A schema change is a pull request in szammam-db first, then the API change here. CI tests the API against szammam-db's `main`, so the API change merges after the schema change.
- The Flyway test dependency stays: it is how the tests build the real schema.
- In hosted environments the migrations run as a deploy step before the new API version starts ([ADR 0002](0002-environments.md)).

Why not B: the schema is already shared (the API's least-privilege role, the bootstrap, pgAdmin and seed tooling live with it), and moving 16 migrations with their history is a large change with no gain for the product.

## Consequences

- The API runs with a role that cannot alter the schema, so a bug or a compromised API cannot drop or change tables.
- Schema and API changes are two pull requests in order; a forgotten schema PR shows up as a red CI run here (`ddl-auto: validate` or a failing test), not in production.
- The Jira tickets that put migrations in this repository (SZAM-68, SZAM-69, SZAM-71, SZAM-76 and the Sprint 1 DB tasks SZAM-415 – SZAM-419) should point to szammam-db instead.
