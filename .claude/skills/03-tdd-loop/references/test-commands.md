# Test commands with JUnit output (edit for your project)

| stack | command | junit path |
|---|---|---|
| Python/pytest | `pytest -q --junitxml=.factory/junit.xml --cov --cov-report=json:.factory/cov.json` | .factory/junit.xml |
| Node/jest | `JEST_JUNIT_OUTPUT_FILE=.factory/junit.xml npx jest --reporters=jest-junit --coverage` | .factory/junit.xml |
| Java/Maven | `mvn -q test` | target/surefire-reports/TEST-*.xml (merge or point to one) |
| .NET | `dotnet test --logger "junit;LogFilePath=.factory/junit.xml"` | .factory/junit.xml |
| Go | `gotestsum --junitfile .factory/junit.xml` | .factory/junit.xml |

Coverage → write `.factory/artifacts/coverage.json` as `{"percent": <float>}` (convert from your tool's output).
