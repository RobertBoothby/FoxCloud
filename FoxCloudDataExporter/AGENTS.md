# Fox Cloud Data Exporter

This Java 27 Maven project is the first in a series of Fox Cloud applications. Its first Docker deployment will collect solar data for the project owner's installation through Fox Cloud Kafka and the history API.

## Repository workflow

- `FoxCloudDataExporter/` is an application subproject of the FoxCloud monorepo. The Git root is one directory above this module. The `origin` remote is `https://github.com/RobertBoothby/FoxCloud.git`.
- Check the active branch before making changes. Use a dedicated working branch for development and keep `master` as the integration branch. `feature/data-exporter` is the working branch for the current exporter work.
- Stage each new project file you add with `git add -- <path>`. Use explicit paths so existing edits remain available for the owner to stage separately.
- The project owner handles commits and merges. Leave changes ready for the owner to review unless they explicitly delegate a Git operation.

## Development

- Keep Java sources under `src/main/java/com/robertboothby/foxcloud/exporter` and tests under `src/test/java/com/robertboothby/foxcloud/exporter`.
- Use Java 27 for development and builds. Run `mvn verify` with JDK 27 from `FoxCloudDataExporter/` to validate implementation changes.
- Put calls to JVM and third-party static APIs behind constructor-injected interfaces. Mirror the underlying API signatures and keep production wrappers as direct delegates. Keep workflow and error handling in the caller so unit tests can exercise them by substituting the wrapper. Use existing injectable abstractions where available, such as `Clock` for the current time.
- Wire one shared production instance of each reusable wrapper at the application entry point. Tests supply their own dependencies, such as `Clock.fixed(...)` or a Mockito `FilesWrapper`.
- Keep API payloads and transport details inside the Fox Cloud client. Unit-test CSV publishing by controlling file operations through `FilesWrapper`, and verify JDK delegation in an integration test with a temporary directory.
- Use JUnit Jupiter for unit and integration tests. Use real domain values and Mockito when substituting a collaborator interface. The test suite uses Mockito's proxy mock maker so interface mocks run without attaching a Java agent. Use a local HTTP fixture for request signing and response parsing checks.
- Keep Fox Cloud request signing, transport and response handling independent of export scheduling and storage so later applications can reuse the integration as needed.
- Use read-only Fox Cloud queries and Kafka subscriptions. Supply credentials at runtime and use synthetic identifiers and sample data in committed examples and test fixtures.

## Export behavior

- Preserve timestamped source observations and their provenance. Keep calculation and dashboard logic in separate deployable projects downstream of storage. See the [raw export specification](docs/raw-export.md).
- Run Kafka ingestion and history reconciliation in the same service. Give each path independent progress and write both through the same durable storage boundary. Keep Kafka replay and history writes safe to repeat.
- Use CSV to explore the API during development. Bootstrap the OLTP exporter by fetching directly from Fox Cloud from the installation's original start date.
- Use the installation's configured time zone and calendar dates. A regularly scheduled run exports the preceding complete local day.
- Reconcile missing dates on startup and on scheduled runs. Include gaps between successful exports as well as dates missed during downtime.
- Mark a date reconciled only after validating and saving its required history results. Track Kafka progress independently of daily reconciliation.
- Keep export data and any completion state on persistent storage so a replacement container can resume reconciliation.
- Use a controllable clock and stubbed Fox Cloud responses when verifying day boundaries, daylight-saving transitions, gaps, and retries.

See the [project overview](README.md), [export design](docs/export-design.md), and [Docker deployment design](docs/deployment.md).
