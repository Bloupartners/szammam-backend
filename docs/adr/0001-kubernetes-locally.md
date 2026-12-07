# ADR 0001: Kubernetes locally with kind

Status: accepted (#96, Jira SZAM-408 – SZAM-413)

## Context

The API runs today with Docker Compose next to szammam-db's database. Sprint 2 moves it to a cloud cluster. The team
needs to learn Kubernetes objects (Deployment, StatefulSet, Service, ConfigMap, Secret, Job, probes) before that,
without paying for a cluster. The schema belongs to szammam-db (Flyway); the API only reads and writes data.

## Decision

- A local [kind](https://kind.sigs.k8s.io/) cluster (`szammam`, namespace `szammam-dev`), created and filled by
  `k8s/up.sh`, removed by `k8s/down.sh`. kind runs in Docker, which every developer already has.
- PostgreSQL 18 as a StatefulSet with its own volume, bootstrapped with szammam-db's `bootstrap.sql`; migrations and
  the dev seed are applied by a Flyway Job, as `docker compose run --rm flyway migrate` does in szammam-db. Its files
  are copied into ConfigMaps from the szammam-db checkout at run time, so there is one source of truth.
- The API as a Deployment with startup, readiness and liveness probes on `/actuator/health/{liveness,readiness}`
  (Spring Boot enables them inside Kubernetes) and the `dev` profile, like `compose.yaml`.
- Secrets come from the existing `.env` files through `kubectl create secret --from-env-file`; nothing secret is
  committed.
- Access through `kubectl port-forward`; no Ingress yet.
- The frontend's manifests live in the frontend repository.

## Consequences

- Same commands on every machine; the cluster can be thrown away and rebuilt in minutes.
- The image is built locally and loaded with `kind load`, so nothing is pulled from a registry.
- Port-forward is manual and per terminal: fine for development only.
- Sprint 2: a managed cluster, images from GitHub Container Registry (#95), Ingress or Gateway API with TLS, a
  managed PostgreSQL instead of the StatefulSet, secrets from the cloud's secret store, and the `prod` settings
  instead of the `dev` profile.
