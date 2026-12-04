Source: https://github.com/Bloupartners/szammam-backend/issues/50

# GH-50: Align Testcontainers test config with Jira SZAM-406

Labels: documentation

## Description
Problem: Jira SZAM-406 says to create `backend/src/test/resources/application-test.yml`. The project uses `src/test/resources/config/application.yml` with the same purpose, and the Testcontainers setup already works.

Fix: Either update the Jira ticket to match the repo, or rename the file if the team prefers the Jira layout.

Acceptance (verbatim): Ticket and repository describe the same file.

## Comments
None. Attachments: none.
