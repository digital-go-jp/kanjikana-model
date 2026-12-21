package jp.go.digital.kanjikana.mcp.sample;

import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * クライアントサンプルの設定と、サンプルが依存する自動構成（Bean 名 {@code mcpSyncClients}）を検証する。
 * サーバへは接続しないよう {@code spring.ai.mcp.client.initialized=false} で起動する。
 */
@Tag("nodata")
@SpringBootTest(properties = "spring.ai.mcp.client.initialized=false")
class KanjikanaClientSampleContextTest {
    @Autowired
    private ApplicationContext context;

    @Autowired
    private Environment environment;

    @Test
    void connectionSettingsPointToDefaultServerEndpoint() {
        assertThat(environment.getProperty("spring.main.web-application-type")).isEqualTo("none");
        assertThat(environment.getProperty("spring.ai.mcp.client.streamable-http.connections.kanjikana.url"))
                .isEqualTo("http://localhost:8080");
        assertThat(environment.getProperty("spring.ai.mcp.client.streamable-http.connections.kanjikana.endpoint"))
                .isEqualTo("/mcp");
    }

    @Test
    void mcpSyncClientsBeanProvidesOneSyncClient() {
        // KanjikanaClientSample#main は Bean 名 "mcpSyncClients" で List を取得している
        List<?> clients = context.getBean("mcpSyncClients", List.class);
        assertThat(clients).hasSize(1).allMatch(McpSyncClient.class::isInstance);
    }
}
