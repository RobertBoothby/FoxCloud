package com.robertboothby.foxcloud.exporter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.robertboothby.foxcloud.exporter.InstallationConfiguration.Station;
import com.robertboothby.foxcloud.exporter.InstallationConfiguration.TelemetryField;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class FoxCloudClient implements ConfigurationSource, AutoCloseable {

    private static final URI PRODUCTION_HOST = URI.create("https://www.foxesscloud.com");
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int PAGE_SIZE = 50;
    private static final int TELEMETRY_BATCH_SIZE = 50;
    private static final String DEVICE_LIST = "/op/v0/device/list";
    private static final String PLANT_DETAIL = "/op/v0/plant/detail";
    private static final String REAL_TIME = "/op/v1/device/real/query";

    private final String apiKey;
    private final URI host;
    private final Clock clock;
    private final HttpClient http;
    private final Duration requestInterval;
    private final Map<String, Long> lastRequestByPath = new HashMap<>();

    public FoxCloudClient(String apiKey) {
        this(apiKey, PRODUCTION_HOST, Clock.systemUTC(), Duration.ofSeconds(1));
    }

    FoxCloudClient(String apiKey, URI host, Clock clock, Duration requestInterval) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException("Set FOX_CLOUD_API_KEY to a Fox Cloud API key.");
        }
        this.apiKey = apiKey.strip();
        this.host = host;
        this.clock = clock;
        this.requestInterval = requestInterval;
        this.http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    }

    @Override
    public List<InverterSummary> listInverters() throws IOException, InterruptedException {
        Map<String, InverterSummary> devices = new LinkedHashMap<>();
        for (int page = 1; ; page++) {
            JsonNode result = post(DEVICE_LIST, Map.of("currentPage", page, "pageSize", PAGE_SIZE));
            JsonNode entries = result.path("data");
            JsonNode total = result.path("total");
            if (!entries.isArray() || !total.isIntegralNumber() || !total.canConvertToInt() || total.asInt() < 0) {
                throw new IOException("Fox Cloud device list returned invalid pagination data");
            }
            int previousSize = devices.size();
            for (JsonNode entry : entries) {
                String serial = requiredText(entry, "deviceSN");
                devices.put(serial, new InverterSummary(serial, entry.path("stationID").asText(""),
                        entry.path("deviceType").asText(""), optionalBoolean(entry.path("hasPV")),
                        optionalBoolean(entry.path("hasBattery"))));
            }
            if (devices.size() >= total.asInt()) {
                return List.copyOf(devices.values());
            }
            if (devices.size() == previousSize) {
                throw new IOException("Fox Cloud device list ended before reaching its reported total");
            }
        }
    }

    @Override
    public Station station(String id) throws IOException, InterruptedException {
        JsonNode result = get(PLANT_DETAIL, "id", id);
        if (!result.isObject()) {
            throw new IOException("Fox Cloud plant detail returned no station result");
        }
        return new Station(id, result.path("stationName").asText(""), result.path("timezone").asText(""));
    }

    @Override
    public Map<String, List<TelemetryField>> telemetryFields(List<String> serials)
            throws IOException, InterruptedException {
        Map<String, List<TelemetryField>> bySerial = new HashMap<>();
        for (int start = 0; start < serials.size(); start += TELEMETRY_BATCH_SIZE) {
            List<String> batch = serials.subList(start, Math.min(start + TELEMETRY_BATCH_SIZE, serials.size()));
            JsonNode result = post(REAL_TIME, Map.of("sns", batch));
            if (!result.isArray()) {
                throw new IOException("Fox Cloud real-time query returned no device results array");
            }
            for (JsonNode device : result) {
                String serial = requiredText(device, "deviceSN");
                JsonNode variables = device.path("datas");
                if (variables.isMissingNode() || variables.isNull()) {
                    continue;
                }
                if (!variables.isArray()) {
                    throw new IOException("Fox Cloud real-time query returned invalid device fields");
                }
                Map<String, TelemetryField> fields = new LinkedHashMap<>();
                for (JsonNode variable : variables) {
                    String key = requiredText(variable, "variable");
                    fields.putIfAbsent(key, new TelemetryField(key, variable.path("unit").asText(""),
                            variable.path("name").asText("")));
                }
                bySerial.put(serial, List.copyOf(fields.values()));
            }
        }
        return Map.copyOf(bySerial);
    }

    private static String requiredText(JsonNode object, String field) throws IOException {
        JsonNode value = object.path(field);
        if (!value.isTextual() || value.textValue().isBlank()) {
            throw new IOException("Fox Cloud response is missing " + field);
        }
        return value.textValue();
    }

    private static Boolean optionalBoolean(JsonNode value) {
        return value.isBoolean() ? value.booleanValue() : null;
    }

    private JsonNode get(String path, String parameter, String value) throws IOException, InterruptedException {
        String query = "?" + parameter + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8);
        return send(path, query, null);
    }

    private JsonNode post(String path, Map<String, ?> body) throws IOException, InterruptedException {
        return send(path, "", JSON.writeValueAsString(body));
    }

    private synchronized JsonNode send(String path, String query, String body)
            throws IOException, InterruptedException {
        Long lastRequest = lastRequestByPath.get(path);
        if (lastRequest != null) {
            long remainingNanos = requestInterval.toNanos() - (System.nanoTime() - lastRequest);
            if (remainingNanos > 0) {
                Thread.sleep(Duration.ofNanos(remainingNanos));
            }
        }

        String timestamp = Long.toString(clock.millis());
        HttpRequest.Builder request = HttpRequest.newBuilder(host.resolve(path + query))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .header("User-Agent", "FoxCloudDataExporter/1.0")
                .header("lang", "en")
                .header("token", apiKey)
                .header("timestamp", timestamp)
                .header("signature", signature(path, timestamp));
        if (body == null) {
            request.GET();
        } else {
            request.POST(HttpRequest.BodyPublishers.ofString(body));
        }

        lastRequestByPath.put(path, System.nanoTime());
        HttpResponse<String> response = http.send(request.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) {
            throw new IOException("Fox Cloud " + path + " returned HTTP " + response.statusCode());
        }

        JsonNode payload;
        try {
            payload = JSON.readTree(response.body());
        } catch (IOException exception) {
            throw new IOException("Fox Cloud " + path + " returned invalid JSON");
        }
        if (payload == null || !payload.path("errno").isIntegralNumber()) {
            throw new IOException("Fox Cloud " + path + " returned no numeric errno");
        }
        if (payload.path("errno").longValue() != 0) {
            throw new IOException("Fox Cloud " + path + " returned errno " + payload.path("errno"));
        }
        return payload.path("result");
    }

    private String signature(String path, String timestamp) {
        try {
            // Fox Cloud's reference code uses literal backslash-r, backslash-n separators.
            var md5 = MessageDigest.getInstance("MD5");
            byte[] input = (path + "\\r\\n" + apiKey + "\\r\\n" + timestamp).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(md5.digest(input));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("MD5 is required by the Fox Cloud API", exception);
        }
    }

    @Override
    public void close() {
        http.close();
    }
}
