package jp.go.digital.kanjikana.mcp.sample;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringApplicationRunListener;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link KanjikanaClientSample#main(String[])} を，JDK組込みHTTPサーバで作った最小の
 * Streamable HTTP MCPサーバ（偽サーバ）に向けて実行し，次を検証する。
 * <ul>
 *   <li>コマンドライン引数で接続先URLを上書きできること</li>
 *   <li>ツール一覧の表示と match_name_simple の呼び出し・結果表示</li>
 *   <li>ツールがisError=trueを返したときに例外で終了すること</li>
 *   <li>いずれの場合もSpringコンテキストが閉じられること</li>
 * </ul>
 * 実サーバ・辞書・AIモデルは不要。偽サーバの応答は合成データのみ。
 */
@Tag("nodata")
class KanjikanaClientSampleMainTest {
    private static final String URL_PROP = "--spring.ai.mcp.client.streamable-http.connections.kanjikana.url=";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private HttpServer server;
    private final List<String> methods = new CopyOnWriteArrayList<>();
    private final AtomicReference<JsonNode> callParams = new AtomicReference<>();
    private volatile boolean toolReturnsError;

    private PrintStream originalOut;
    private final ByteArrayOutputStream stdout = new ByteArrayOutputStream();

    @BeforeEach
    void startFakeServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/mcp", this::handle);
        server.start();
        originalOut = System.out;
        System.setOut(new PrintStream(stdout, true, StandardCharsets.UTF_8));
    }

    @AfterEach
    void stop() {
        System.setOut(originalOut);
        server.stop(0);
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private void handle(HttpExchange ex) throws IOException {
        try (ex) {
            if (!"POST".equals(ex.getRequestMethod())) {
                // サーバ発のSSEストリーム(GET)やセッション終了(DELETE)は未サポートとして応答する
                ex.sendResponseHeaders(405, -1);
                return;
            }
            JsonNode req = JSON.readTree(ex.getRequestBody().readAllBytes());
            String method = req.path("method").asString();
            methods.add(method);
            if (!req.has("id")) {
                ex.sendResponseHeaders(202, -1); // 通知
                return;
            }
            ObjectNode res = JSON.createObjectNode();
            res.put("jsonrpc", "2.0");
            res.set("id", req.get("id"));
            res.set("result", result(method, req.path("params")));
            byte[] body = JSON.writeValueAsBytes(res);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
        }
    }

    private JsonNode result(String method, JsonNode params) {
        ObjectNode r = JSON.createObjectNode();
        switch (method) {
            case "initialize" -> {
                r.put("protocolVersion", params.path("protocolVersion").asString());
                r.putObject("capabilities").putObject("tools");
                r.putObject("serverInfo").put("name", "fake-kanjikana").put("version", "0.0.0");
            }
            case "tools/list" -> {
                var tools = r.putArray("tools");
                for (String name : List.of("match_name_simple", "get_model_version")) {
                    ObjectNode t = tools.addObject();
                    t.put("name", name);
                    t.putObject("inputSchema").put("type", "object");
                }
            }
            case "tools/call" -> {
                callParams.set(params);
                r.putArray("content").addObject().put("type", "text")
                        .put("text", "{\"score\":100,\"synthetic\":true}");
                r.put("isError", toolReturnsError);
            }
            default -> {
                // ping 等は空の結果を返す
            }
        }
        return r;
    }

    @Test
    void mainListsToolsCallsMatchNameSimpleAndClosesContext() {
        AtomicReference<ConfigurableApplicationContext> ctx = new AtomicReference<>();
        runMainCapturing(ctx, URL_PROP + baseUrl());

        assertThat(methods).contains("initialize", "tools/list", "tools/call");
        JsonNode params = callParams.get();
        assertThat(params.path("name").asString()).isEqualTo("match_name_simple");
        assertThat(params.path("arguments").has("kanji")).isTrue();
        assertThat(params.path("arguments").has("kana")).isTrue();

        String out = stdout.toString(StandardCharsets.UTF_8);
        assertThat(out).contains("利用可能なツール:", "- match_name_simple", "- get_model_version",
                "match_name_simple の結果:", "{\"score\":100,\"synthetic\":true}");

        assertThat(ctx.get()).isNotNull();
        assertThat(ctx.get().isActive()).as("try-with-resourcesでコンテキストが閉じられる").isFalse();
    }

    @Test
    void mainFailsWhenToolReportsErrorAndStillClosesContext() {
        toolReturnsError = true;
        AtomicReference<ConfigurableApplicationContext> ctx = new AtomicReference<>();

        assertThatThrownBy(() -> runMainCapturing(ctx, URL_PROP + baseUrl()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("MCPツールの呼び出しに失敗しました。");
        // エラーでも結果本文は表示されてから例外になる
        assertThat(stdout.toString(StandardCharsets.UTF_8)).contains("{\"score\":100,\"synthetic\":true}");
        assertThat(ctx.get()).isNotNull();
        assertThat(ctx.get().isActive()).isFalse();
    }

    @Test
    void mainFailsFastWhenServerIsUnreachable() throws IOException {
        int closedPort;
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = s.getLocalPort();
        }
        AtomicReference<ConfigurableApplicationContext> ctx = new AtomicReference<>();

        assertThatThrownBy(() -> runMainCapturing(ctx, URL_PROP + "http://127.0.0.1:" + closedPort))
                .isInstanceOf(RuntimeException.class);
        assertThat(methods).isEmpty();
        if (ctx.get() != null) {
            assertThat(ctx.get().isActive()).isFalse();
        }
    }

    /** mainを実行し，例外で終了する場合も含めて起動したコンテキストを捕捉する。 */
    private static void runMainCapturing(AtomicReference<ConfigurableApplicationContext> ref, String... args) {
        SpringApplication.withHook(app -> new SpringApplicationRunListener() {
            @Override
            public void started(ConfigurableApplicationContext c, Duration timeTaken) {
                ref.set(c);
            }

            @Override
            public void failed(ConfigurableApplicationContext c, Throwable exception) {
                ref.set(c);
            }
        }, () -> KanjikanaClientSample.main(args));
    }
}
