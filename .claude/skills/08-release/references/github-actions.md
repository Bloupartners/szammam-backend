# GitHub Actions + gh releases

## Merge
`gh pr merge <n> --squash --delete-branch` (requires required checks green; never `--admin`).
Squash title must be a Conventional Commit (`feat(orders): ...`) so semver_bump.py works.

## Version + notes
`python scripts/semver_bump.py --json` → version; notes in `.factory/artifacts/changelog.md`.

## Tag + GitHub release (idempotent)
```
git rev-parse -q --verify "refs/tags/$V" || git tag -a "$V" -m "$V"
git ls-remote --tags origin "$V" | grep -q . || git push origin "$V"
gh release view "$V" >/dev/null 2>&1 || gh release create "$V" --title "$V" --notes-file .factory/artifacts/changelog.md
```

## Deploy
`gh workflow run release.yml -f tag=$V` then `gh run watch $(gh run list --workflow=release.yml --limit 1 --json databaseId -q '.[0].databaseId') --exit-status`.

## Reference workflow `.github/workflows/release.yml`
```yaml
on:
  workflow_dispatch:
    inputs: { tag: { required: true } }
jobs:
  release:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
        with: { ref: "${{ inputs.tag }}" }
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: 21, cache: maven }
      - run: ./mvnw -q -B verify
      - run: ./mvnw -q -B deploy -DskipTests   # or build + push image
```
