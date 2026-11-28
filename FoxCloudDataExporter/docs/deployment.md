# Docker deployment design

The initial Docker deployment will run one Java 27 exporter instance. It will connect to Fox Cloud's Kafka broker and run history reconciliation at startup and on the daily schedule. Both paths will write to the same OLTP backend and report their progress independently.

## Runtime configuration

| Setting | Purpose |
| --- | --- |
| Fox Cloud API key | Authenticate requests. Inject it at runtime through the deployment's secret mechanism. Keep it out of the image, source files, and logs. |
| Fox Cloud Kafka connection | Use the provisioned broker addresses, topic, consumer group, and security settings. Supply Kafka credentials through the deployment's secret mechanism. |
| Installation identifier and time zone | Select the target and define its local day boundaries. |
| First export date | The earliest local date to reconcile. Carry the original installation start date into the first OLTP deployment. |
| Daily run time | Trigger history reconciliation after the preceding local day ends and its data is expected to be available. |
| OLTP connection | Persist source observations from both paths and reconciliation status across restarts. |

For local container storage, mount a named volume or bind mount for export data and any completion state. Attach the same storage when replacing the container. If the exporter uses an external destination, preserve the durable completion information with the exported data or in durable storage accessible to the replacement. [Docker volume documentation](https://docs.docker.com/engine/storage/volumes/)

## Operational checks

- The initial OLTP catch-up starts with an empty database and fetches all available dates from Fox Cloud from the original start date through yesterday in the installation's time zone.
- The Kafka path stores live observations while the history job reconciles a backlog. Restarting resumes Kafka consumption from committed offsets and retries pending reconciliation dates.
- A Kafka batch replay after a database commit preserves one durable result per source observation. History adds recoverable gaps at the API's cadence, including dates older than the Kafka replay window where the API has data.
- An interrupted history write leaves its date eligible for retry. A successful retry records reconciliation as complete for that date.
- Report Kafka consumption progress and last received telemetry separately from reconciled and pending history dates. Keep credentials and identifying data out of routine logs.

The deployment command, image name, and configuration keys will be documented when the application and container packaging are implemented.
