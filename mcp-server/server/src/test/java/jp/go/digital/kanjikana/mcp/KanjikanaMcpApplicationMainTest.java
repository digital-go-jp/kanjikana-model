package jp.go.digital.kanjikana.mcp;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringApplicationRunListener;
import org.springframework.context.ConfigurableApplicationContext;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 実際のエントリポイント {@link KanjikanaMcpApplication#main(String[])} を起動し，
 * コマンドライン引数がSpring設定へ反映されること，ログ設定のシステムプロパティが設定されること，
 * 起動したサーバへMCPクライアントで接続できることを検証する。
 * mainはコンテキストを返さないため，{@link SpringApplication#withHook} で起動したコンテキストを捕捉して終了させる。
 * 辞書・AIモデルを使うツール呼び出しは行わない。
 */
@Tag("nodata")
class KanjikanaMcpApplicationMainTest {
    private static final String LOGBACK_PROP = "logback.statusListenerClass";

    private ConfigurableApplicationContext context;
    private String previousLogbackProp;

    @AfterEach
    void tearDown() {
        if (context != null) {
            context.close();
        }
        if (previousLogbackProp == null) {
            System.clearProperty(LOGBACK_PROP);
        } else {
            System.setProperty(LOGBACK_PROP, previousLogbackProp);
        }
    }

    private ConfigurableApplicationContext runMain(String... args) {
        previousLogbackProp = System.getProperty(LOGBACK_PROP);
        AtomicReference<ConfigurableApplicationContext> ref = new AtomicReference<>();
        SpringApplication.withHook(app -> new SpringApplicationRunListener() {
            @Override
            public void ready(ConfigurableApplicationContext ctx, Duration timeTaken) {
                ref.set(ctx);
            }
        }, () -> KanjikanaMcpApplication.main(args));
        return ref.get();
    }

    @Test
    void mainStartsStreamableServerOnLoopbackHonoringCommandLineArgs() {
        context = runMain("--server.port=0", "--spring.ai.mcp.server.name=synthetic-test-server");

        assertThat(context).isNotNull();
        assertThat(context.isActive()).isTrue();
        assertThat(System.getProperty(LOGBACK_PROP))
                .isEqualTo("ch.qos.logback.core.status.NopStatusListener");

        var env = context.getEnvironment();
        assertThat(env.getProperty("server.address")).isEqualTo("127.0.0.1");
        int port = env.getProperty("local.server.port", Integer.class, -1);
        assertThat(port).isPositive().isNotEqualTo(8080);

        HttpClientStreamableHttpTransport transport = HttpClientStreamableHttpTransport
                .builder("http://127.0.0.1:" + port)
                .endpoint("/mcp")
                .build();
        McpSyncClient client = McpClient.sync(transport).requestTimeout(Duration.ofSeconds(30)).build();
        try {
            var init = client.initialize();
            // --spring.ai.mcp.server.name の引数がサーバ情報へ反映される
            assertThat(init.serverInfo().name()).isEqualTo("synthetic-test-server");
            List<Tool> tools = client.listTools().tools();
            assertThat(tools).extracting(Tool::name).containsExactlyInAnyOrder(
                    "match_name_detail", "match_name_simple", "match_name_ai",
                    "generate_kana_candidates", "generate_kanji_candidates", "get_model_version");
        } finally {
            client.closeGracefully();
        }
    }
}
