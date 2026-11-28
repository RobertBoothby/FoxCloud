# Fox Cloud Data Exporter

Fox Cloud Data Exporter is the first independently deployable application in a series of Fox Cloud projects. It will collect timestamped source observations from solar power installations, starting with the project owner's installation. One Dockerized service will consume live Fox Cloud Kafka telemetry and use the Fox Cloud history API for reconciliation. Both paths will write to the same raw datastore. Downstream derivation, time-series publishing, and dashboards belong in separate projects.

The reconciliation job will check the preceding complete day in the installation's time zone and catch up missed dates after downtime. For example, if 10 November is the latest reconciled date and the exporter resumes on 14 November, it can fill in 11–13 November wherever the history API has data. The 14 November reconciliation becomes eligible on 15 November.

## Working in the monorepo

`FoxCloudDataExporter/` contains the exporter's Maven project. Git branches cover the entire checkout, and the Maven commands below run from `FoxCloudDataExporter/`, where `pom.xml` lives. [FoxCloud monorepo](https://github.com/RobertBoothby/FoxCloud)

Develop on a working branch such as `feature/data-exporter`. The project owner handles commits and merges into the monorepo's `master` branch.

## Download installation configuration

With JDK 27 and Maven installed, supply a Fox Cloud API key through the `FOX_CLOUD_API_KEY` environment variable and run this from `FoxCloudDataExporter/`.

```text
mvn compile exec:java
```

This writes `fox-cloud-configuration.csv`. To choose a different destination, pass `-Dexec.args=configuration.csv`. The UTF-8 CSV has one row per reported inverter field and includes the station, time zone, inverter, unit, and PV channel number where applicable. An inverter with no reported fields still appears with blank field columns. `ConfigurationDownload.download()` returns the same discovery snapshot as an `InstallationConfiguration` for use in the wider exporter.

Discovery finds channels such as PV1, PV2, and PV3 from the variable names reported by each inverter. It keeps zero-valued channels in the inventory and treats a channel's physical string mapping as installation configuration. Confirm the chosen daily export fields with historical readings.

Run `mvn verify` from `FoxCloudDataExporter/` to check the project. Kafka ingestion, scheduled reconciliation, and Docker packaging are planned.

## Documentation

- [Export design](docs/export-design.md) covers Kafka ingestion, daily reconciliation, and how both paths share a datastore.
- [Raw export specification](docs/raw-export.md) defines the source observations, candidate variables, and tags.
- [Docker deployment design](docs/deployment.md) covers runtime configuration, persistent storage, and recovery checks.
- [Repository guidance](AGENTS.md) covers conventions for developing the exporter.
