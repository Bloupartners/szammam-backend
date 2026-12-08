# ADR 0002: Environments and the way to Kubernetes

Status: proposed (#44, Jira SZAM-66) — the team confirms the hosted environments before Sprint 2

## Context

Today the API runs in three ways, all on a developer machine or in CI:

| Where | How | Profile | Database |
|---|---|---|---|
| Developer machine | `./mvnw spring-boot:run` or `docker compose up` | `dev` | szammam-db's Docker PostgreSQL (port 5433), dev seed |
| Developer machine | `k8s/up.sh` in kind ([ADR 0001](0001-kubernetes-locally.md)) | `dev` | PostgreSQL StatefulSet, same migrations and seed |
| CI (GitHub Actions) | `./mvnw verify` | `test` | Testcontainers `postgres:18`, built from szammam-db's `main` |

After every merge to `main`, CI publishes the image to GitHub Container Registry (`ghcr.io/<owner>/szammam-api`, tags `main` and `sha-<commit>`). There is no shared or public environment yet. The base `application.yml` has no defaults for the database or `JWT_SECRET`, so anything that is not `dev` or `test` must set them.

## Decision

Four environments, each with its own database, secrets and URLs; the same image moves from one to the next:

| Environment | Purpose | Runs | Data | Who deploys |
|---|---|---|---|---|
| **local** | Development | Compose or kind, profile `dev` | Dev seed, throwaway | Each developer |
| **dev** | Shared integration with the frontends | Cloud Kubernetes, image tag `main` | Dev seed, may be reset | Automatically on merge to `main` |
| **stage** | Release check, demos to partners | Cloud Kubernetes, image `sha-<commit>` picked for release | Migrations only, test data added by hand | On a release tag, after QA |
| **prod** | Customers and vendors | Cloud Kubernetes, the same `sha-<commit>` as stage | Real data, backups | Manually approved promotion from stage |

Rules:

- One image for all environments; only configuration differs (environment variables and Kubernetes Secrets). `dev` is the only Spring profile with defaults; hosted environments run without a profile and set everything explicitly.
- Hosted environments use a managed PostgreSQL. szammam-db's Flyway migrations run as a deploy step before the new API version starts; the dev seed runs only in local and dev.
- Secrets live in the cloud's secret store and reach the pods as Kubernetes Secrets. Nothing secret is committed, and `JWT_SECRET` differs per environment.
- `szammam.notifications.log-only` stays `true` only in local and dev; stage and prod need the real SMS and e-mail senders.
- Traffic enters through an Ingress (or Gateway API) with TLS. CORS origins, `PARTNERS_URL` and `LANDING_URL` are set per environment.

Path to it:

1. **Sprint 1 (done):** kind locally ([ADR 0001](0001-kubernetes-locally.md)), images in GHCR.
2. **Sprint 2:** choose the cloud and managed PostgreSQL; create **dev** with Ingress and TLS; a deploy workflow applies the manifests with the `main` image and runs the Flyway step.
3. **Before the first real users:** **stage** and **prod**, promotion by image digest, backups and monitoring, real notification senders.

## Consequences

- What was tested on stage is byte-for-byte what runs in prod (same image digest).
- The `k8s/` manifests become the base for hosted environments; per-environment values (replicas, URLs, secret names) will need an overlay tool such as Kustomize.
- Until **dev** exists, frontends integrate against a developer's local API.
- Open: the cloud provider, the managed database offering, and who approves prod promotions.
