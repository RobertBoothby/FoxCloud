This repository will contain the code for my persional experiments with FoxCloud API, creating tools to work with the data and systems for my Solar PV installation that may have eventual use for other people.

Initially I am working on a Data Exporter and supporting infrastructure to enable me to capture and analyse the behaviour of my installation.

This will be a mono-repository containing multiple sub-modules / deployable services but will be structured so that I can, later break it into multiple repositories.

I will also use this repository to experiment with various approached to AI coding and seeing how high quality we can get the code and testing.

## Development workflow

Work on a dedicated branch and merge completed changes into `master`. The project owner handles commits and merges.

The data exporter lives in `FoxCloudDataExporter/`. Run its Maven commands from that directory. [Exporter setup and development](FoxCloudDataExporter/README.md)
