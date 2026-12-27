# ResolveAI - Project Instructions

## 1. Product Vision

ResolveAI is an Autonomous Business Resolution Platform.

Its purpose is to detect, investigate, decide, coordinate, and verify
business incidents with evidence-based AI assistance.

The initial target market is small manufacturing and distribution businesses.

## 2. Initial MVP Scope

The first version focuses on procurement and supply-chain incident resolution.

The primary workflow is:

1. Detect a business incident.
2. Collect and correlate supporting business evidence.
3. Investigate the root cause.
4. Assess business impact and urgency.
5. Generate a resolution plan.
6. Request human approval for sensitive actions.
7. Coordinate permitted actions and follow-ups.
8. Verify whether the incident is resolved.
9. Maintain a complete audit timeline.

## 3. Demo Scenario

The primary demo uses a simulated supplier delivery discrepancy:

- Purchase order: 1,000 units.
- Supplier delivery confirmation: 1,000 units.
- First warehouse receipt: 700 units.
- Supplier invoice: 1,000 units.
- Production requirement: 900 units.

ResolveAI must identify the discrepancy, investigate the evidence,
explain the business impact, propose a resolution, and verify the
updated records after a simulated second delivery of 300 units.

Clearly label simulated data and integrations.

## 4. Technology Context

- Frontend: Angular with TypeScript and SCSS.
- Backend: Java and Spring Boot are the intended technologies.
- Database and detailed backend architecture are not yet finalized.
- Node.js and npm are used for Angular development tooling.

Do not assume additional infrastructure or dependencies without approval.

## 5. Engineering Principles

- Prefer simple, maintainable and modular solutions.
- Keep business logic separate from presentation logic.
- Validate all external input.
- Handle errors explicitly.
- Write meaningful automated tests.
- Avoid unnecessary dependencies and overengineering.
- Never commit credentials, passwords, API keys or secrets.
- Keep configuration environment-specific.
- Preserve existing working functionality.

### Database-generated UTC timestamps

- Map every database-generated MySQL `DATETIME(3)` field stored in UTC
  and represented by Java `LocalDateTime` with
  `@JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)`. Preserve `@Generated`,
  its event settings, database defaults and automatic updates.
- Run timestamp integration tests under both `UTC` and `Asia/Kolkata`
  JVM timezones with UTC database sessions. Compare generated and
  reloaded entity values exactly against raw MySQL values retrieved
  independently with `CAST(column_name AS CHAR)`, including milliseconds.

## 6. AI and Safety Principles

- AI conclusions must be supported by available evidence.
- Show the source of important findings.
- Clearly communicate uncertainty.
- Do not invent business records or claim unperformed actions.
- Financial approvals and other sensitive operations require
  appropriate human authorization.
- Never execute real payments or make unauthorized external commitments.
- Record important decisions and actions in the audit history.
- Clearly distinguish simulated integrations from real integrations.

## 7. Codex Working Rules

Before implementing a significant feature:

1. Inspect the existing project.
2. Understand the relevant requirements.
3. Propose an implementation plan.
4. Identify risks and affected files.
5. Wait for approval when the task requires a significant
   architectural or scope decision.

After implementation:

1. Run relevant tests.
2. Report exactly what was changed.
3. Report tests that passed or failed.
4. Identify known limitations.
5. Do not claim success without verification.

Do not modify unrelated files.

## 8. Documentation

Keep project documentation inside the docs directory.

Document important product decisions, architecture, API contracts,
testing strategy and implementation milestones.

Update documentation when relevant decisions change.
