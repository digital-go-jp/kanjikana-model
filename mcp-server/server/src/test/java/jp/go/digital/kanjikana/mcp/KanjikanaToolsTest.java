package jp.go.digital.kanjikana.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jp.go.digital.kanjikana.core.Resources;
import jp.go.digital.kanjikana.core.executor.match.strategy.impl.StrategyBasic;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * {@link KanjikanaTools} を Spring を介さずに直接呼び出す単体テスト。
 * 辞書・AIモデルを含まないコアJARでも成立する、データに依存しない振る舞いだけを検証する。
 */
@Tag("nodata")
class KanjikanaToolsTest {
    private static final String MAX_ERROR_MESSAGE = "maxは1から10の整数で指定してください。";

    private final KanjikanaTools tools = new KanjikanaTools();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void getModelVersionReturnsVersionObjectOnly() throws Exception {
        JsonNode json = objectMapper.readTree(tools.getModelVersion());

        assertThat(json.isObject()).isTrue();
        assertThat(json.size()).isEqualTo(1);
        assertThat(json.get("version").asText())
                .isNotBlank()
                .isEqualTo(Resources.getProperty(Resources.PropKey.VERSION));
    }

    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 0, 11, Integer.MAX_VALUE})
    void generateKanaCandidatesRejectsMaxOutOfRange(int max) {
        assertMaxRejected(m -> tools.generateKanaCandidates("山田　太郎", m), max);
    }

    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 0, 11, Integer.MAX_VALUE})
    void generateKanjiCandidatesRejectsMaxOutOfRange(int max) {
        assertMaxRejected(m -> tools.generateKanjiCandidates("ヤマダ　タロウ", m), max);
    }

    /**
     * 空の入力ではコアがモデルを読み込まずに E001/E002 を返すため、
     * max の境界値（1, 10）と省略時（null）が検証を通過することをデータなしで確認できる。
     */
    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {1, 5, 10})
    void generateKanaCandidatesAcceptsMaxInRange(Integer max) throws Exception {
        assertErrorOutput(tools.generateKanaCandidates("", max), "E001");
        assertErrorOutput(tools.generateKanaCandidates(null, max), "E001");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {1, 5, 10})
    void generateKanjiCandidatesAcceptsMaxInRange(Integer max) throws Exception {
        assertErrorOutput(tools.generateKanjiCandidates("", max), "E002");
        assertErrorOutput(tools.generateKanjiCandidates(null, max), "E002");
    }

    @Test
    void matchToolsReturnErrorCodesForMissingInput() throws Exception {
        assumeBasicStrategyAvailable();

        assertErrorOutput(tools.matchNameSimple("", "ヤマダ　タロウ", null), "E001");
        assertErrorOutput(tools.matchNameSimple(null, "ヤマダ　タロウ", false), "E001");
        assertErrorOutput(tools.matchNameSimple("山田　太郎", "", true), "E002");
        assertErrorOutput(tools.matchNameSimple("山田　太郎", null, null), "E002");
    }

    @Test
    void matchNameSimpleRemovesNotesUnlessDebugIsTrue() throws Exception {
        assumeBasicStrategyAvailable();

        for (Boolean debug : new Boolean[]{null, Boolean.FALSE}) {
            JsonNode json = objectMapper.readTree(tools.matchNameSimple("山田　太郎", "ヤマダ　タロウ", debug));
            assertMatchOutputShape(json);
            assertThat(json.get("result").has("notes")).as("debug=%s", debug).isFalse();
        }

        JsonNode debugJson = objectMapper.readTree(tools.matchNameSimple("山田　太郎", "ヤマダ　タロウ", true));
        assertMatchOutputShape(debugJson);
        assertThat(debugJson.get("result").has("notes")).isTrue();
    }

    private void assertMaxRejected(Function<Integer, String> call, int max) {
        assertThatThrownBy(() -> call.apply(max))
                .isInstanceOf(RuntimeException.class)
                .satisfies(e -> assertThat(causalChain(e))
                        .anySatisfy(c -> assertThat(c)
                                .isInstanceOf(IllegalArgumentException.class)
                                .hasMessage(MAX_ERROR_MESSAGE)));
    }

    private void assertErrorOutput(String text, String responseCode) throws Exception {
        JsonNode json = objectMapper.readTree(text);
        assertThat(json.get("response").asText()).isEqualTo(responseCode);
        assertThat(json.get("version").asText()).isEqualTo(Resources.getProperty(Resources.PropKey.VERSION));
        assertThat(json.has("result")).isTrue();
    }

    private static void assertMatchOutputShape(JsonNode json) {
        assertThat(json.get("response").asText()).isEqualTo("OK");
        assertThat(json.get("result").isObject()).isTrue();
        assertThat(json.get("result").has("status")).isTrue();
        assertThat(json.get("version").asText()).isNotBlank();
    }

    private static List<Throwable> causalChain(Throwable throwable) {
        List<Throwable> chain = new ArrayList<>();
        for (Throwable t = throwable; t != null && !chain.contains(t); t = t.getCause()) {
            chain.add(t);
        }
        return chain;
    }

    /** 簡易モデル（辞書）を読み込めない環境では照合ツールのテストをスキップする。 */
    static void assumeBasicStrategyAvailable() {
        boolean available;
        try {
            StrategyBasic.newInstance();
            available = true;
        } catch (Throwable t) {
            available = false;
        }
        assumeTrue(available, "簡易モデル用の辞書が core JAR に含まれていないためスキップする");
    }
}
