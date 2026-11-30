# Mermaid diagrams in design.md (fenced ```mermaid blocks; max 2 per design)

Sequence (main flow + one failure path):
```mermaid
sequenceDiagram
  participant C as Client
  participant A as API
  participant D as DB
  C->>A: POST /orders
  A->>D: insert order
  D-->>A: id
  A-->>C: 201 {id}
  Note over A,D: on constraint error -> 409 problem+json
```
Component (only for new modules):
```mermaid
flowchart LR
  Client --> Controller --> Service --> Repository --> DB[(Postgres)]
  Service --> Queue[[events]]
```
Keep labels short; one diagram = one idea. Do not draw what the text already says.
