# Raw solar data export

The exporter retrieves and stores timestamped observations from Fox ESS Cloud Kafka and the inverter history API. Treat each source observation as a value reported by Fox Cloud, with the vendor's identifier, unit, timestamp, and value where available. The installation's equipment and meter placement establish what that reading represents on site.

## API and discovery

- Use `POST /op/v0/device/history/query` with the inverter `sn` and explicit `begin` and `end` epoch milliseconds. Use `GET /op/v0/device/variable/get` to retrieve the variable catalog. It serves both real-time and history queries. [Fox ESS Cloud Open API](https://www.foxesscloud.com/public/i18n/en/OpenApiDocument.html)
- Confirm Kafka fields from actual snapshots and history fields from API responses. Fox Cloud's Kafka catalog lists per-channel PV voltage and current. Check per-channel power in the history API, which documents those fields. [Fox Cloud Kafka field catalog](https://ho0mrhk5pr.apifox.cn/8694077m0) · [Fox Cloud API variable dictionary](https://tzfvg9zm63.apifox.cn/9136328m0)
- For the CSV prototype, omit `variables` on a short history query to see what the inverter actually returns, then check a complete local day and the oldest intended backfill date. Use the results to confirm availability, sample cadence, timestamp format and offsets, meter direction, and the behavior of missing readings. Build the daily request's variable list from the confirmed series.
- The history API documents a 24-hour window for a request with explicit bounds. Split longer local days into bounded requests and reconcile their shared boundary so each observation is stored once. Verify endpoint inclusivity during discovery. The request window and the age of the oldest retrievable sample are separate checks. [Fox ESS Cloud Open API](https://www.foxesscloud.com/public/i18n/en/OpenApiDocument.html)

## Installation discovery

The [configuration download](../README.md#download-installation-configuration) inventories account inverters, their stations, and the current telemetry fields. Use this snapshot to guide the subsequent history checks.

- Use `POST /op/v0/device/list` to find the account's inverters and their station IDs, models (`deviceType`), and `hasPV` and `hasBattery` flags. `GET /op/v1/device/detail?sn=…` adds hardware, firmware and battery details. `GET /op/v0/plant/detail?id=…` provides station metadata, including its time zone and associated devices. [Fox ESS Cloud Open API](https://www.foxesscloud.com/public/i18n/en/OpenApiDocument.html) · [Device detail](https://ho0mrhk5pr.apifox.cn/438954938e0)
- The variable catalog is global. For a selected inverter, inspect a daylight history window with `variables` omitted to discover which series that device returns. An all-variable `POST /op/v1/device/real/query` for the inverter is an additional check. Confirm daily export fields in history and keep configured channels in the daily request through zero readings or temporary gaps. [Fox ESS Cloud Open API](https://www.foxesscloud.com/public/i18n/en/OpenApiDocument.html)
- The documented responses describe equipment and telemetry channels. The physical string count and wiring map need to come from the installation record. Inverter datasheets help interpret the model's inputs. For example, some Fox ESS H3 models support multiple strings on one tracker. Separate readings require a source that measures the strings individually. [Fox ESS H3 datasheet](https://www.fox-ess.com/Public/Uploads/uploadfile/files/Download/EN-H3AC3-Datasheet-V4.1-20250411.pdf)

## Two-string example installation

Keep voltage, current, and power separate for the two PV channels. Start the discovery query with the following candidates, then confirm that the two physical strings correspond to these channels before assigning string names.

| Channel tag | Fox Cloud history fields |
| --- | --- |
| `pv_input=1` | `pv1Volt`, `pv1Current`, `pv1Power` |
| `pv_input=2` | `pv2Volt`, `pv2Current`, `pv2Power` |

Record the confirmed channel-to-string mapping per inverter in installation configuration. Keep the Fox Cloud fields and channel tags on the source observations so downstream services can identify the strings from that mapping. Keep `pvPower` as its own inverter-level series. If an expected channel is missing, report the gap for that channel. [Fox Cloud variable table](https://ho0mrhk5pr.apifox.cn/8466313m0)

## Candidate source variables

These keys come from Fox Cloud's variable table. Confirm each in a history response from the actual installation before including it in the daily export. The groups describe where to start and include equipment-dependent readings. [Fox Cloud variable table](https://ho0mrhk5pr.apifox.cn/8466313m0)

| Group | Fox Cloud history candidates | Meaning and documented units |
| --- | --- | --- |
| PV inputs | `pv1Volt`, `pv1Current`, `pv1Power`, `pv2Volt`, `pv2Current`, `pv2Power` and matching keys for other exposed inputs | Per-input voltage (V), current (A), and power (kW) |
| PV totals | `pvPower`, `PVEnergyTotal` | PV input power (kW) and PV-side energy total (kWh). Check history availability for `PVEnergyTotal` independently of report and real-time availability. |
| AC electrical readings | `RVolt`, `RCurrent`, `RFreq`, `RPower` and corresponding S and T keys where present | Per-phase voltage (V), current (A), frequency (Hz), and active power (kW) |
| Meters | `meterPower`, `meterPower2`, `meterPowerR`, `meterPowerS`, `meterPowerT` | Active power (kW) for the reported meters or phases. Confirm placement and polarity at the installation. |
| Battery, if present | `invBatVolt`, `invBatCurrent`, `invBatPower`, `batVolt`, `batCurrent`, `batTemperature`, `SoC` | Voltage (V), current (A), power (kW), temperature (°C), and state of charge (%). Preserve inverter-side and battery-side series individually. |
| Energy register candidates | `feedin`, `gridConsumption`, `generation`, `chargeEnergyToTal`, `dischargeEnergyToTal` | API-reported energy totals (kWh). Keep each as returned and verify its availability and reset behavior in history. Fox Cloud describes `generation` as inverter-side AC output affected by battery operation. |
| Operating context | `invTemperation`, `ambientTemperation`, `runningState`, `currentFault` | Temperatures (°C) and vendor state or fault codes, where returned |

Use `loadsPower`, `feedinPower`, and `gridConsumptionPower` as comparison series during discovery while verifying their provenance for the installation. Start battery power with the signed `invBatPower` series. Fox Cloud documents `batChargePower` and `batDischargePower` as splits of that series, with negative values indicating charge and positive values indicating discharge. The production report endpoint may help validate downstream calculations against Fox Cloud's own aggregates. [Fox Cloud variable table](https://ho0mrhk5pr.apifox.cn/8466313m0) · [Device production report](https://ho0mrhk5pr.apifox.cn/438954947e0)

## Observation and tags

Use one CSV row per observation during the prototype. The history response groups series under `deviceSN`, describes each series with `variable`, `unit`, and `name`, and returns each observation as a `time` and numeric `value` pair. [Fox ESS Cloud Open API](https://www.foxesscloud.com/public/i18n/en/OpenApiDocument.html)

| Kind | Data to retain |
| --- | --- |
| Source data | Device serial, case-sensitive variable key, reported unit and display name, original timestamp, and value with its original precision and sign |
| Queryable time | Parsed UTC observation instant after verifying the source timestamp format and meaning. Keep Kafka receipt time and the history query's local date as separate metadata. |
| Stable tags | Installation and device aliases. Add `pv_input`, `phase`, or `meter` only when the source key or verified configuration identifies that dimension. |
| Provenance | Kafka topic, partition, and offset or history endpoint and query window. Keep device serials, dates, and run identifiers available for lookup as metadata. Use aliases as dashboard labels. |

Preserve zero readings. Represent absent samples as gaps and preserve explicit nulls if encountered. Keep the original value and unit if adding a normalized representation in the future.

## Application boundary

This project is the first independently deployable Fox Cloud application. It owns live Kafka ingestion, history reconciliation, validation, and storage for source observations. Later deployable applications and services will live in their own projects and can consume the stored data. Calculations such as daily energy, self-consumption, battery efficiency, and custom rollups belong downstream, along with time-series publishing and Grafana presentation. This lets calculation rules evolve against the stored source history.
