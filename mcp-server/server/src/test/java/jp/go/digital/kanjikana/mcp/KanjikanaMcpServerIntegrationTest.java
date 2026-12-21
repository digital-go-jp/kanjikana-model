package jp.go.digital.kanjikana.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import io.modelcontextprotocol.spec.McpSchema.ToolAnnotations;
import jp.go.digital.kanjikana.core.Resources;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

/**
 * Spring コンテキストを起動し、Streamable HTTP の /mcp エンドポイントへ MCP クライアントで接続して、
 * クライアントから見えるツール定義と呼び出し結果を検証する結合テスト。
 * ポートは衝突を避けるためランダムにする。辞書・AIモデルに依存する呼び出しは行わない。
 */
@Tag("nodata")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class KanjikanaMcpServerIntegrationTest {
    private static final List<String> TOOL_NAMES = List.of(
            "match_name_detail", "match_name_simple", "match_name_ai",
            "generate_kana_candidates", "generate_kanji_candidates", "get_model_version");

    @LocalServerPort
    private int port;

    @Autowired
    private Environment environment;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private McpSyncClient client;

    @BeforeEach
    void connect() {
        // server.address=127.0.0.1 で待ち受けるため、localhost（::1 に解決され得る）ではなく IPv4 を明示する
        HttpClientStreamableHttpTransport transport = HttpClientStreamableHttpTransport
                .builder("http://127.0.0.1:" + port)
                .endpoint("/mcp")
                .build();
        client = McpClient.sync(transport).requestTimeout(Duration.ofSeconds(30)).build();
        client.initialize();
    }

    @AfterEach
    void close() {
        if (client != null) {
            client.closeGracefully();
        }
    }

    @Test
    void applicationPropertiesKeepLoopbackStreamableDefaults() throws Exception {
        Properties properties = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));
        assertThat(properties.getProperty("server.address")).isEqualTo("127.0.0.1");
        assertThat(properties.getProperty("spring.ai.mcp.server.protocol")).isEqualTo("STREAMABLE");
        // ポート未指定により Spring Boot 既定の 8080 で待ち受ける（README・外部仕様の 127.0.0.1:8080）
        assertThat(properties.getProperty("server.port", "8080")).isEqualTo("8080");

        assertThat(environment.getProperty("server.address")).isEqualTo("127.0.0.1");
        assertThat(environment.getProperty("spring.ai.mcp.server.protocol")).isEqualToIgnoringCase("STREAMABLE");
    }

    @Test
    void listsExactlyTheSixDocumentedTools() {
        assertThat(listTools().keySet()).containsExactlyInAnyOrderElementsOf(TOOL_NAMES);
    }

    @Test
    void toolDescriptionsMatchSource() {
        Map<String, Tool> tools = listTools();
        assertThat(tools.get("match_name_detail").description()).isEqualTo("詳細モデルで漢字氏名とカナ氏名を照合します。");
        assertThat(tools.get("match_name_simple").description()).isEqualTo("簡易モデルで漢字氏名とカナ氏名を照合します。");
        assertThat(tools.get("match_name_ai").description()).isEqualTo("AIモデルで漢字氏名とカナ氏名を照合します。");
        assertThat(tools.get("generate_kana_candidates").description()).isEqualTo("漢字氏名からカナ氏名の候補を生成します。");
        assertThat(tools.get("generate_kanji_candidates").description()).isEqualTo("カナ氏名から漢字氏名の候補を生成します。");
        assertThat(tools.get("get_model_version").description()).isEqualTo("コアモデルのバージョンを返します。");
    }

    @Test
    void allToolsAreAnnotatedAsReadOnlyIdempotentClosedWorld() {
        listTools().values().forEach(tool -> {
            ToolAnnotations annotations = tool.annotations();
            assertThat(annotations).as(tool.name()).isNotNull();
            assertThat(annotations.readOnlyHint()).as(tool.name()).isTrue();
            assertThat(annotations.destructiveHint()).as(tool.name()).isFalse();
            assertThat(annotations.idempotentHint()).as(tool.name()).isTrue();
            assertThat(annotations.openWorldHint()).as(tool.name()).isFalse();
        });
    }

    @Test
    void matchToolsExposeKanjiKanaRequiredAndOptionalDebug() {
        Map<String, Tool> tools = listTools();
        for (String name : List.of("match_name_detail", "match_name_simple", "match_name_ai")) {
            Map<String, Object> schema = tools.get(name).inputSchema();
            assertThat(schema.get("type")).as(name).isEqualTo("object");
            assertThat(properties(schema).keySet()).as(name).containsExactlyInAnyOrder("kanji", "kana", "debug");
            assertProperty(schema, "kanji", "string", "漢字氏名");
            assertProperty(schema, "kana", "string", "カナ氏名");
            assertProperty(schema, "debug", "boolean", "判定メモも返す場合はtrue");
            assertThat(required(schema)).as(name).containsExactlyInAnyOrder("kanji", "kana");
        }
    }

    @Test
    void generateToolsExposeInputRequiredAndOptionalMax() {
        Map<String, Tool> tools = listTools();

        Map<String, Object> kanaSchema = tools.get("generate_kana_candidates").inputSchema();
        assertThat(properties(kanaSchema).keySet()).containsExactlyInAnyOrder("kanji", "max");
        assertProperty(kanaSchema, "kanji", "string", "漢字氏名");
        assertProperty(kanaSchema, "max", "integer", "返す候補数（1-10）。省略時は5");
        assertThat(required(kanaSchema)).containsExactly("kanji");

        Map<String, Object> kanjiSchema = tools.get("generate_kanji_candidates").inputSchema();
        assertThat(properties(kanjiSchema).keySet()).containsExactlyInAnyOrder("kana", "max");
        assertProperty(kanjiSchema, "kana", "string", "カナ氏名");
        assertProperty(kanjiSchema, "max", "integer", "返す候補数（1-10）。省略時は5");
        assertThat(required(kanjiSchema)).containsExactly("kana");
    }

    @Test
    void getModelVersionHasNoParameters() {
        Map<String, Object> schema = listTools().get("get_model_version").inputSchema();
        assertThat(properties(schema)).isEmpty();
        assertThat(required(schema)).isEmpty();
    }

    @Test
    void getModelVersionReturnsVersionJsonAsText() throws Exception {
        CallToolResult result = client.callTool(new CallToolRequest("get_model_version", Map.of()));

        assertThat(result.isError()).isNotEqualTo(Boolean.TRUE);
        JsonNode json = objectMapper.readTree(singleText(result));
        assertThat(json.size()).isEqualTo(1);
        assertThat(json.get("version").asText()).isEqualTo(Resources.getProperty(Resources.PropKey.VERSION));
    }

    @Test
    void maxOutOfRangeIsReportedAsToolError() {
        for (String name : List.of("generate_kana_candidates", "generate_kanji_candidates")) {
            String input = name.equals("generate_kana_candidates") ? "kanji" : "kana";
            for (int max : new int[]{0, 11}) {
                CallToolResult result = client.callTool(new CallToolRequest(name, Map.of(input, "山田", "max", max)));
                assertThat(result.isError()).as("%s max=%d", name, max).isTrue();
                assertThat(singleText(result)).as("%s max=%d", name, max).contains("maxは1から10の整数で指定してください。");
            }
        }
    }

    @Test
    void generateToolsReturnCoreErrorJsonForEmptyInput() throws Exception {
        CallToolResult kana = client.callTool(new CallToolRequest("generate_kana_candidates", Map.of("kanji", "", "max", 10)));
        assertThat(kana.isError()).isNotEqualTo(Boolean.TRUE);
        assertThat(objectMapper.readTree(singleText(kana)).get("response").asText()).isEqualTo("E001");

        // max 省略時（既定値5）も受け付ける
        CallToolResult kanji = client.callTool(new CallToolRequest("generate_kanji_candidates", Map.of("kana", "")));
        assertThat(kanji.isError()).isNotEqualTo(Boolean.TRUE);
        JsonNode json = objectMapper.readTree(singleText(kanji));
        assertThat(json.get("response").asText()).isEqualTo("E002");
        assertThat(json.get("version").asText()).isEqualTo(Resources.getProperty(Resources.PropKey.VERSION));
    }

    @Test
    void matchNameSimpleOmitsNotesWithoutDebug() throws Exception {
        KanjikanaToolsTest.assumeBasicStrategyAvailable();

        CallToolResult plain = client.callTool(new CallToolRequest("match_name_simple",
                Map.of("kanji", "山田　太郎", "kana", "ヤマダ　タロウ")));
        assertThat(plain.isError()).isNotEqualTo(Boolean.TRUE);
        assertThat(objectMapper.readTree(singleText(plain)).get("result").has("notes")).isFalse();

        CallToolResult debug = client.callTool(new CallToolRequest("match_name_simple",
                Map.of("kanji", "山田　太郎", "kana", "ヤマダ　タロウ", "debug", true)));
        assertThat(debug.isError()).isNotEqualTo(Boolean.TRUE);
        assertThat(objectMapper.readTree(singleText(debug)).get("result").has("notes")).isTrue();
    }

    private Map<String, Tool> listTools() {
        return client.listTools().tools().stream()
                .collect(Collectors.toMap(Tool::name, Function.identity()));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> properties(Map<String, Object> schema) {
        Object properties = schema.get("properties");
        return properties == null ? Map.of() : (Map<String, Object>) properties;
    }

    @SuppressWarnings("unchecked")
    private static List<String> required(Map<String, Object> schema) {
        Object required = schema.get("required");
        return required == null ? List.of() : (List<String>) required;
    }

    @SuppressWarnings("unchecked")
    private static void assertProperty(Map<String, Object> schema, String name, String type, String description) {
        Map<String, Object> property = (Map<String, Object>) properties(schema).get(name);
        assertThat(property).as(name).contains(entry("type", type), entry("description", description));
    }

    private static String singleText(CallToolResult result) {
        assertThat(result.content()).hasSize(1);
        assertThat(result.content().get(0)).isInstanceOf(TextContent.class);
        return ((TextContent) result.content().get(0)).text();
    }
}
