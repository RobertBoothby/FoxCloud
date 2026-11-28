package com.robertboothby.foxcloud.exporter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.robertboothby.foxcloud.exporter.util.nio.files.JdkFilesWrapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigurationDownloadHttpTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path directory;

    @Test
    void discoversSparsePvChannelsAtZeroAndWritesCsvForAllInverters() throws Exception {
        var calls = new LinkedBlockingQueue<Call>();
        var signatures = Map.of(
                "/op/v0/device/list", "3bc9b20275c89560bd2cfa86baf3867d",
                "/op/v0/plant/detail", "143a0d3d740aded690394ad456f823b8",
                "/op/v1/device/real/query", "c87c6cba25147c2a03a6c67f68488424");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getPath();
                var headers = exchange.getRequestHeaders();
                String signature = headers.getFirst("signature");
                if (!signatures.getOrDefault(path, "").equals(signature)
                        || !"1715000000000".equals(headers.getFirst("timestamp"))
                        || !"fixture-api-key".equals(headers.getFirst("token"))) {
                    reply(exchange, 401, "{}");
                    return;
                }
                JsonNode body = JSON.readTree(exchange.getRequestBody());
                calls.add(new Call(exchange.getRequestMethod(), path, exchange.getRequestURI().getRawQuery(), body));
                String response = switch (path) {
                    case "/op/v0/device/list" -> devicePage(body.path("currentPage").asInt());
                    case "/op/v0/plant/detail" -> """
                            {"errno":0,"result":{"stationName":"Example, \\"home\\"","timezone":"Europe/London"}}
                            """;
                    case "/op/v1/device/real/query" -> """
                            {"errno":0,"result":[{"deviceSN":"inverter-a","datas":[
                              {"variable":"pv3Power","name":"PV3 power","unit":"kW","value":0},
                              {"variable":"pv1Volt","name":"PV1 voltage","unit":"V","value":0},
                              {"variable":"pv1Current","name":"PV1 current","unit":"A","value":0},
                              {"variable":"pvPower","name":"Total PV power","unit":"kW","value":0}
                            ]}]}
                            """;
                    default -> throw new IllegalArgumentException(path);
                };
                reply(exchange, 200, response);
            }
        });
        server.start();
        try (var client = client(server)) {
            var configuration = new ConfigurationDownload(client).download();
            var solar = configuration.inverters().get(0);
            var offline = configuration.inverters().get(1);

            assertEquals(1, configuration.stations().size());
            assertEquals("Europe/London", configuration.stations().getFirst().timeZone());
            assertEquals(List.of(1, 3), solar.pvInputs());
            assertEquals(4, solar.fields().size());
            assertTrue(offline.fields().isEmpty());

            List<Call> requests = List.copyOf(calls);
            assertEquals(List.of("POST", "POST", "POST", "GET"), requests.stream().map(Call::method).toList());
            assertEquals(List.of("/op/v0/device/list", "/op/v0/device/list", "/op/v1/device/real/query",
                    "/op/v0/plant/detail"), requests.stream().map(Call::path).toList());
            assertEquals(2, requests.get(1).body().path("currentPage").asInt());
            assertEquals(JSON.readTree("""
                    {"sns":["inverter-a","inverter-b"]}
                    """), requests.get(2).body());
            assertEquals("id=station+%2B+1", requests.get(3).query());

            Path csv = directory.resolve("configuration.csv");
            Files.writeString(csv, "old configuration");
            new ConfigurationCsv(JdkFilesWrapper.INSTANCE).write(configuration, csv);
            String contents = Files.readString(csv);
            assertTrue(contents.contains("station + 1,\"Example, \"\"home\"\"\",Europe/London,"));
            assertTrue(contents.contains("inverter-a,Model X,true,false,3,pv3Power,kW,PV3 power"));
            assertTrue(contents.contains("inverter-a,Model X,true,false,,pvPower,kW,Total PV power"));
            assertTrue(contents.contains("inverter-b,Model Y,true,true,,,,\r\n"));
            assertFalse(contents.contains("fixture-api-key"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void surfacesFoxCloudErrorCodeWithoutResponseBody() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                reply(exchange, 200, "{\"errno\":40400,\"msg\":\"private detail\"}");
            }
        });
        server.start();
        try (var client = client(server)) {
            var downloader = new ConfigurationDownload(client);
            var failure = assertThrows(IOException.class, downloader::download);
            assertEquals("Fox Cloud /op/v0/device/list returned errno 40400", failure.getMessage());
        } finally {
            server.stop(0);
        }
    }

    private static String devicePage(int page) {
        return switch (page) {
            case 1 -> """
                    {"errno":0,"result":{"total":2,"data":[
                      {"deviceSN":"inverter-a","stationID":"station + 1","deviceType":"Model X",
                       "hasPV":true,"hasBattery":false}
                    ]}}
                    """;
            case 2 -> """
                    {"errno":0,"result":{"total":2,"data":[
                      {"deviceSN":"inverter-b","stationID":"station + 1","deviceType":"Model Y",
                       "hasPV":true,"hasBattery":true}
                    ]}}
                    """;
            default -> throw new IllegalArgumentException("Unexpected page " + page);
        };
    }

    private static FoxCloudClient client(HttpServer server) {
        return new FoxCloudClient("fixture-api-key", URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                Clock.fixed(Instant.ofEpochMilli(1715000000000L), ZoneOffset.UTC), Duration.ZERO);
    }

    private static void reply(HttpExchange exchange, int status, String json) throws IOException {
        byte[] response = json.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, response.length);
        exchange.getResponseBody().write(response);
    }

    private record Call(String method, String path, String query, JsonNode body) {
    }
}
