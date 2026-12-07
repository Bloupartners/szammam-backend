#!/usr/bin/env bash
# Runs the database and the API in a local kind cluster (#96). Windows: run it in Git Bash or WSL.
#   k8s/up.sh            then, in another terminal:  kubectl -n szammam-dev port-forward svc/api 8080:8080
# Needs: Docker running, kind, kubectl, this repo's .env (JWT_SECRET) and szammam-db with its .env.
# Re-run after code or migration changes: it rebuilds the image, migrates and restarts the API. Stop: k8s/down.sh
set -euo pipefail
cd "$(dirname "$0")/.."

CLUSTER=szammam
NS=szammam-dev
DB_DIR="${SZAMMAM_DB_DIR:-../szammam-db}"
[[ -f .env ]] || { echo "Missing .env (copy .env.example, set JWT_SECRET)" >&2; exit 1; }
[[ -f "$DB_DIR/.env" && -d "$DB_DIR/db/migration" ]] \
  || { echo "szammam-db not found at $DB_DIR (with its .env); set SZAMMAM_DB_DIR" >&2; exit 1; }

if ! kind get clusters | grep -qx "$CLUSTER"; then
  kind create cluster --config k8s/kind-config.yaml
fi
kubectl config use-context "kind-$CLUSTER" >/dev/null

docker build -t szammam-api:dev .
kind load docker-image szammam-api:dev --name "$CLUSTER"

kubectl apply -f k8s/manifests/namespace.yaml
# Secrets and szammam-db's files: created or updated from disk, never stored in this repo
apply() { "$@" --dry-run=client -o yaml | kubectl apply -f - >/dev/null; }
apply kubectl -n "$NS" create secret generic szammam-db --from-env-file="$DB_DIR/.env"
apply kubectl -n "$NS" create secret generic szammam-api --from-env-file=.env
apply kubectl -n "$NS" create configmap szammam-db-bootstrap \
  --from-file="$DB_DIR/db/bootstrap/bootstrap.sql" --from-file="$DB_DIR/db/docker/initdb/00-bootstrap.sh"
apply kubectl -n "$NS" create configmap szammam-db-migrations --from-file="$DB_DIR/db/migration"
apply kubectl -n "$NS" create configmap szammam-db-seed --from-file="$DB_DIR/db/seed/dev"

kubectl apply -f k8s/manifests/postgres.yaml
kubectl -n "$NS" rollout status statefulset/postgres --timeout=180s

kubectl -n "$NS" delete job flyway-migrate --ignore-not-found
kubectl apply -f k8s/jobs/flyway-migrate.yaml
kubectl -n "$NS" wait --for=condition=complete job/flyway-migrate --timeout=180s \
  || { kubectl -n "$NS" logs job/flyway-migrate; exit 1; }

kubectl apply -f k8s/manifests/api.yaml
kubectl -n "$NS" rollout restart deployment/api   # same :dev tag, so force the new image
kubectl -n "$NS" rollout status deployment/api --timeout=240s

echo "Ready. In another terminal:  kubectl -n $NS port-forward svc/api 8080:8080"
echo "Then: http://localhost:8080/actuator/health  and  http://localhost:8080/swagger-ui.html"
