# Export design

## One service, two ingestion paths

The Java 27 exporter will run as one Dockerized service with two independently scheduled ingestion paths and one raw OLTP datastore. Both paths use the same installation and device configuration, field names, and channel tags. The service can consume live observations while a historical catch-up is in progress.

| Path | Responsibility |
| --- | --- |
| Fox Cloud Kafka | Continuously consume and store live device snapshots as Fox publishes them. Resume from the last committed consumer offsets. |
| Fox Cloud history API | Reconcile each completed local day, add available observations missing from the live feed, and backfill missed dates on startup. |

Fox Cloud provisions Kafka access separately. Its integration guide describes best-effort delivery and a three-day replay window. History can fill gaps to the extent that the API retains comparable data for the device and field. Check model-specific cadence and field coverage when onboarding the installation. [Fox Cloud data pipeline and retention](https://tzfvg9zm63.apifox.cn/9092119m0) · [Fox Cloud Kafka field catalog](https://ho0mrhk5pr.apifox.cn/8694077m0)

## Example installation

The first deployment will use the project owner's solar installation. The following values illustrate the configuration. Confirm the installation's time zone and what it exposes through Fox Cloud when setting up the deployment.

| Setting | Example |
| --- | --- |
| Installation label | `home-solar` |
| Installation time zone | `Europe/London` |
| Fox Cloud device or station identifier | Supplied in deployment configuration |
| Fox Cloud API key | Supplied as a runtime secret |
| Fox Cloud Kafka connection | Broker, topic, consumer group, and credentials supplied for the deployment |
| Solar strings | Two physical strings. Confirm and record their mappings to the inverter's reported PV channels. |
| First date to cover | `2026-11-10`, if deliberately backfilling from that date |

## CSV prototype and OLTP rollout

Use CSV during early development to inspect Fox Cloud responses for the example installation. Explore which measurements are available, their units and granularity, how timestamps and missing values are represented, and how far back the API can retrieve them. Use those findings to design the OLTP schema and metric catalog.

Record the original first export date in the installation configuration. Start the OLTP exporter with an empty database and that same date. The history job fetches available records directly from Fox Cloud through the preceding complete day while Kafka ingestion starts independently. The CSV files serve as development artifacts. Check that the chosen API endpoint can still return data for the original start date before the rollout, and report any dates it can no longer serve.

## Daily reconciliation and catch-up

1. On startup and at the daily scheduled time, determine yesterday from the current date in the installation's configured IANA time zone.
2. Check durable reconciliation status for the inclusive range from the installation's first export date through yesterday. For a fresh deployment, the proposed default first date is yesterday at the initial run. Persist that starting date so it remains fixed across restarts. Allow an explicit earlier date for a deliberate historical backfill.
3. Fetch history for dates that still need reconciliation, including gaps between successful days and days with live data already stored. Derive each window from the start of the chosen local date to the start of the following local date, with the end excluded. Convert those boundaries to the API's required representation and account for its endpoint semantics. A local day can span 23 or 25 hours at a daylight-saving transition.
4. Validate the required history windows and commit the day's observations and reconciliation status together. Retain failed or incomplete dates as pending for subsequent runs. A reconciled date records completion at the history API's coverage and cadence. Track gaps in live-only or higher-frequency telemetry separately.

For example, on 14 November, if the first export date is 10 November and reconciliation has completed for 10 and 12 November, fetch 11 and 13 November. A second run after both succeed has no history work for those dates.

## Shared storage and replay

- Save Kafka observations durably before committing the corresponding consumer offsets. A restart after the database commit can replay the batch. Use the Kafka source identity, topic, partition, and offset to make reprocessing the same message safe. [Apache Kafka consumer documentation](https://kafka.apache.org/43/javadoc/org/apache/kafka/clients/consumer/KafkaConsumer.html)
- Keep both sources' provenance. Compare observations by installation, device, case-sensitive variable key, and exact UTC observation time after validating that the source timestamps have the same meaning. Apply repeated history responses idempotently. Present agreeing values and units once in the reconciled view, with both sources traceable. Retain differing readings for investigation and preserve distinct observation times at their original cadence.
- Scope daily reconciliation to the fields and times the history API can recover. Keep valid live-only readings and record gaps that remain after combining both sources. Treat vendor-reported zeros as observations.

## Fox Cloud API

Use the [Fox ESS Cloud Open API guide](https://ho0mrhk5pr.apifox.cn/8466313m0) for the production host, API-key signing, response codes, and request limits. Validate the HTTP status and the Fox Cloud result before publishing. Back off on transient failures or throttling, and bound catch-up work to respect the API limits across runs.

Use timestamped inverter history for reconciliation. The [raw export specification](raw-export.md) lists candidate source variables, the observation fields and tags to retain, and the boundary between the exporter and downstream services.

Confirm historical retention, the delay before a day becomes available, and how the selected endpoint represents missing data for the example installation. Keep unavailable dates visible in run summaries. Preserve valid zero readings and leave ambiguous empty responses pending until the API's behavior is understood.

## Decisions to make before implementation

- Confirm Kafka access, the live message format, and overlaps in fields, timestamps, units, and cadence with history for the example installation.
- Confirm the available history variables and meter placement for the example installation.
- Prototype CSV layout, followed by the OLTP schema, replay keys, and the transaction that records completed reconciliation.
- Daily run time in the installation's time zone, allowing for any delay in Fox Cloud publishing the previous day's data.
