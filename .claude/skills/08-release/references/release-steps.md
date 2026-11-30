# Release steps (edit for your project)
- Merge: `gh pr merge <n> --squash` (or your trunk policy)
- Tag: `git tag -a vX.Y.Z -m "..." && git push origin vX.Y.Z`
- Deploy: trigger your CI/CD workflow (`gh workflow run release.yml -f tag=vX.Y.Z`)
- Verify: smoke test URL / health check; rollback = redeploy previous tag
