---
name: 00-ticket-intake
description: Pre-stage – pull a ticket from Jira, Linear or GitHub Issues and normalise it into .factory/artifacts/ticket.md. Use at the start of the pipeline when the user gives a ticket ID or URL.
---
# Ticket intake

Output: `.factory/artifacts/ticket.md` (title, description, labels, linked issues, comments that change scope, attachments list).

## Steps
1. Identify the system from the ID/URL (`ABC-123` = Jira/Linear, `#123` or github.com URL = GitHub).
2. Fetch:
   - **GitHub:** `gh issue view <n> --json title,body,labels,comments,assignees` (preferred, no MCP needed).
   - **Jira / Linear:** use the connected MCP tool. Find it via ToolSearch (`jira`, `linear`) – do not load all tool schemas. If none is connected, ask the user to paste the ticket.
3. Normalise to `ticket.md`: strip signatures, noise and bot comments. Keep acceptance hints verbatim.
4. Record the source link in the first line so release notes can link back.
5. `python scripts/state.py init <ticket-id>` if not initialised.

Never write back to the tracker (comments, status) without explicit user approval.
