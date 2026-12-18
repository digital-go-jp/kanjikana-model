package jp.go.digital.kanjikana.core.engine.dict;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jp.go.digital.kanjikana.core.Resources;
import jp.go.digital.kanjikana.core.engine.ResultAttr;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.PrintStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 辞書プール（JSON→辞書Map変換、キャッシュ）、確率変換、AbstDict の振る舞いを合成JSONだけで検証する。
 * 実辞書(/dict/*.json)と辞書プール(/dict_*.dat)は読み込まない。
 * DictPool のシングルトンは各テストで合成インスタンスに差し替え、終了後に元へ戻す。
 */
@Tag("nodata")
class DictPoolNoDataTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    /** 合成辞書のクラスパス上の位置。リポジトリの .gitignore が resources を除外するため、テスト実行時に生成する */
    private static final String SYNTH_RESOURCE = "/nodata-generated/dictpool_synthetic.json";
    private static final String SYNTH_JSON = "{\n"
            + "  \"山田\": {\n"
            + "    \"ヤマダ\": {\"freq\": 53, \"dics\": [\"synthA\", \"synthB\"]},\n"
            + "    \"ヤマタ\": {\"freq\": 2, \"dics\": [\"synthA\"]}\n"
            + "  },\n"
            + "  \"ｶﾜ\": {\"ｶﾜ\": {\"dics\": [\"synthR\"]}},\n"
            + "  \"空欄\": {}\n"
            + "}\n";
    private static final double EPS = 1e-12;

    private Field singleton;
    private Object savedSingleton;

    @BeforeAll
    static void writeSyntheticResource() throws Exception {
        // テストクラスの出力ディレクトリ（target/test-classes）に合成JSONを置き、クラスパスから読めるようにする
        Path root = Path.of(DictPoolNoDataTest.class.getResource("/").toURI());
        Path p = root.resolve(SYNTH_RESOURCE.substring(1));
        Files.createDirectories(p.getParent());
        Files.writeString(p, SYNTH_JSON, StandardCharsets.UTF_8);
    }

    @BeforeEach
    void injectEmptyPool() throws Exception {
        singleton = DictPool.class.getDeclaredField("dictPool");
        singleton.setAccessible(true);
        savedSingleton = singleton.get(null);
        singleton.set(null, newPool(new HashMap<>()));
    }

    @AfterEach
    void restorePool() throws Exception {
        singleton.set(null, savedSingleton);
    }

    private static DictPool newPool(Map<String, Map<String, Map<String, ResultAttr>>> map) throws Exception {
        Constructor<DictPool> c = DictPool.class.getDeclaredConstructor(Map.class);
        c.setAccessible(true);
        return c.newInstance(map);
    }

    private static Map<String, Map<String, ResultAttr>> load(String json, boolean normalized, int minFreq) throws Exception {
        JsonNode node = MAPPER.readTree(json);
        return DictPool.load(node, normalized, minFreq);
    }

    // ---- DictProbs ----

    @Test
    void statisticsProbabilityIsClampedAndLinear() {
        assertThat(DictProbs.calcStatisticsProbs(-1), equalTo(0.0));
        assertThat(DictProbs.calcStatisticsProbs(0), equalTo(0.0));
        assertThat(DictProbs.calcStatisticsProbs(4), equalTo(0.0));
        assertThat(DictProbs.calcStatisticsProbs(5), closeTo(1.0 / 99.0, EPS));
        assertThat(DictProbs.calcStatisticsProbs(53), closeTo(49.0 / 99.0, EPS));
        assertThat(DictProbs.calcStatisticsProbs(102), closeTo(98.0 / 99.0, EPS));
        assertThat(DictProbs.calcStatisticsProbs(103), equalTo(1.0));
        assertThat(DictProbs.calcStatisticsProbs(Integer.MAX_VALUE), equalTo(1.0));
        for (int f = 0; f < 200; f++) {
            double p = DictProbs.calcStatisticsProbs(f);
            assertThat(p >= 0.0 && p <= 1.0, is(true));
            assertThat(p >= DictProbs.calcStatisticsProbs(f - 1), is(true)); // 単調非減少
        }
    }

    // ---- DictPool.getMapKey ----

    @Test
    void mapKeyCombinesResourceAndNormalizedFlag() {
        assertThat(DictPool.getMapKey("/dict/x.json", true), equalTo("/dict/x.json_true"));
        assertThat(DictPool.getMapKey("/dict/x.json", false), equalTo("/dict/x.json_false"));
        assertThat(DictPool.getMapKey("", false), equalTo("_false"));
        assertThat(DictPool.getMapKey("/dict/x.json", true, 4), equalTo("/dict/x.json_true_4"));
    }

    // ---- DictPool.load(JsonNode, ...) ----

    @Test
    void loadConvertsFrequencyToProbabilityAndKeepsDictNames() throws Exception {
        Map<String, Map<String, ResultAttr>> d = load(
                "{\"山田\":{\"ヤマダ\":{\"freq\":53,\"dics\":[\"synthA\",\"synthB\"]}}}", false, 0);
        assertThat(d.keySet(), contains("山田"));
        ResultAttr a = d.get("山田").get("ヤマダ");
        assertThat(a.getProb(), closeTo(49.0 / 99.0, EPS));
        assertThat(a.getDictNames(), contains("synthA", "synthB"));
    }

    @Test
    void loadSkipsPairsBelowMinFreqAndDropsEmptyKeys() throws Exception {
        String json = "{\"山田\":{\"ヤマダ\":{\"freq\":10,\"dics\":[\"s\"]},\"ヤマタ\":{\"freq\":3,\"dics\":[\"s\"]}},"
                + "\"川田\":{\"カワダ\":{\"freq\":1,\"dics\":[\"s\"]}}}";
        Map<String, Map<String, ResultAttr>> d = load(json, false, 4);
        assertThat(d.keySet(), contains("山田"));
        assertThat(d.get("山田").keySet(), contains("ヤマダ"));
        // 境界: freq == min_freq は残す
        Map<String, Map<String, ResultAttr>> d2 = load("{\"山\":{\"ヤマ\":{\"freq\":4,\"dics\":[\"s\"]}}}", false, 4);
        assertThat(d2.get("山"), hasKey("ヤマ"));
        // min_freq=0 なら全て残る
        assertThat(load(json, false, 0).keySet(), containsInAnyOrder("山田", "川田"));
    }

    @Test
    void loadWithoutFreqIsKeptAndUsesDefaultAttr() throws Exception {
        Map<String, Map<String, ResultAttr>> d = load("{\"山\":{\"ヤマ\":{\"dics\":[\"synthR\"]}}}", false, 50);
        ResultAttr a = d.get("山").get("ヤマ");
        // freqが無い(=0)場合は ResultAttr() となり、確率は既定値・辞書名は保持されない（現行仕様）
        assertThat(a.getProb(), equalTo(ResultAttr.model_default_min_prob));
        assertThat(a.getDictNames(), empty());
        // freq:0 も同様
        ResultAttr z = load("{\"山\":{\"ヤマ\":{\"freq\":0,\"dics\":[\"s\"]}}}", false, 0).get("山").get("ヤマ");
        assertThat(z.getDictNames(), empty());
    }

    @Test
    void loadSkipsKeysWithEmptyValues() throws Exception {
        Map<String, Map<String, ResultAttr>> d = load("{\"空欄\":{},\"山\":{\"ヤマ\":{\"dics\":[]}}}", false, 0);
        assertThat(d.keySet(), contains("山"));
        assertThat(load("{}", true, 0).isEmpty(), is(true));
    }

    @Test
    void loadBasicNormalizationConvertsWidthAndHiragana() throws Exception {
        Map<String, Map<String, ResultAttr>> d = load(
                "{\"ｶﾜ\":{\"ｼﾞｮｳ\":{\"dics\":[]}},\"ab\":{\"えー\":{\"dics\":[]}}}", false, 0);
        assertThat(d.keySet(), containsInAnyOrder("カワ", "ＡＢ"));
        assertThat(d.get("カワ").keySet(), contains("ジョウ"));
        assertThat(d.get("ＡＢ").keySet(), contains("エー"));
    }

    @Test
    void loadFullNormalizationAlsoConvertsSmallKana() throws Exception {
        Map<String, Map<String, ResultAttr>> d = load("{\"ｶﾜ\":{\"ｼﾞｮｳ\":{\"dics\":[]}}}", true, 0);
        assertThat(d.keySet(), contains("カワ"));
        assertThat(d.get("カワ").keySet(), contains("ジヨウ"));
    }

    @Test
    void loadMergesKeysThatNormalizeToSameString() throws Exception {
        String json = "{\"ｶﾜ\":{\"カワ\":{\"freq\":10,\"dics\":[\"first\"]}},"
                + "\"カワ\":{\"ｶﾜ\":{\"freq\":20,\"dics\":[\"second\"]},\"カワラ\":{\"dics\":[]}}}";
        Map<String, Map<String, ResultAttr>> d = load(json, false, 0);
        assertThat(d.keySet(), contains("カワ"));
        assertThat(d.get("カワ").keySet(), containsInAnyOrder("カワ", "カワラ"));
        // 同じ読みは後勝ち
        assertThat(d.get("カワ").get("カワ").getDictNames(), contains("second"));
    }

    @Test
    void loadRejectsEntryWithoutDics() {
        // 不正形式（dicsなし）は例外になる（現行は NullPointerException）
        assertThrows(Exception.class, () -> load("{\"山\":{\"ヤマ\":{\"freq\":10}}}", false, 0));
    }

    // ---- DictPool インスタンス（キャッシュ） ----

    @Test
    void newInstanceReturnsInjectedSingleton() throws Exception {
        assertThat(DictPool.newInstance(), sameInstance(singleton.get(null)));
        assertThat(DictPool.newInstance(), sameInstance(DictPool.newInstance()));
    }

    @Test
    void instanceLoadReadsClasspathJsonAndCaches() throws Exception {
        DictPool pool = DictPool.newInstance();
        Map<String, Map<String, ResultAttr>> d = pool.load(SYNTH_RESOURCE, false, 4);
        assertThat(d.keySet(), containsInAnyOrder("山田", "カワ"));
        assertThat(d.get("山田").keySet(), contains("ヤマダ"));
        assertThat(pool.load(SYNTH_RESOURCE, false, 4), sameInstance(d));
        // min_freq / normalized が違えば別キャッシュ
        Map<String, Map<String, ResultAttr>> d0 = pool.load(SYNTH_RESOURCE, false, 0);
        assertThat(d0, not(sameInstance(d)));
        assertThat(d0.get("山田").keySet(), containsInAnyOrder("ヤマダ", "ヤマタ"));
        assertThat(pool.load(SYNTH_RESOURCE, true, 4), not(sameInstance(d)));
    }

    @Test
    void instanceLoadReturnsPreloadedEntryWithoutReadingResource() throws Exception {
        Map<String, Map<String, Map<String, ResultAttr>>> m = new HashMap<>();
        Map<String, Map<String, ResultAttr>> preset = new HashMap<>();
        m.put(DictPool.getMapKey("/nodata/not-exist.json", true) + "_7", preset);
        DictPool pool = newPool(m);
        assertThat(pool.load("/nodata/not-exist.json", true, 7), sameInstance(preset));
    }

    @Test
    void instanceLoadFailsForMissingResource() throws Exception {
        DictPool pool = DictPool.newInstance();
        assertThrows(Exception.class, () -> pool.load("/nodata/not-exist.json", false, 0));
    }

    // ---- AbstDict ----

    @Test
    void abstDictLookupsOnSyntheticResource() throws Exception {
        AbstDict dict = new AbstDict(SYNTH_RESOURCE, false) {
        };
        assertThat(dict.isNormalized(), is(false));
        assertThat(dict.containsKey("山田"), is(true));
        assertThat(dict.containsKey("空欄"), is(false));
        assertThat(dict.containsValueKey("山田", "ヤマダ"), is(true));
        assertThat(dict.containsValueKey("山田", "カワダ"), is(false));
        assertThat(dict.containsValueKey("無い", "ヤマダ"), is(false));
        assertThat(dict.getValue("山田"), containsInAnyOrder("ヤマダ", "ヤマタ"));
        assertThat(dict.getValue("無い"), empty());
        assertThat(dict.getAttr("山田", "ヤマダ").getDictNames(), contains("synthA", "synthB"));
        assertThat(dict.getAttr("無い", "ヤマダ").getDictNames(), empty());
        assertThat(dict.getAttr("山田", "無い読み"), nullValue());
        assertThat(dict.getMaxKeyLen(), equalTo(2));
        assertThat(dict.getMaxValLen(), equalTo(3));
    }

    @Test
    void abstDictWithMinFreqAndNormalization() throws Exception {
        AbstDict dict = new AbstDict(SYNTH_RESOURCE, true, 4) {
        };
        assertThat(dict.isNormalized(), is(true));
        assertThat(dict.getValue("山田"), contains("ヤマダ"));
        assertThat(dict.containsValueKey("カワ", "カワ"), is(true));
    }

    @Test
    void abstDictSaveWritesJson(@TempDir Path dir) throws Exception {
        AbstDict dict = new AbstDict(SYNTH_RESOURCE, false, 4) {
        };
        Path out = dir.resolve("saved.json");
        dict.save(out.toString());
        JsonNode node = MAPPER.readTree(Files.readString(out, StandardCharsets.UTF_8));
        assertThat(node.has("山田"), is(true));
        assertThat(node.get("山田").has("ヤマダ"), is(true));
        assertThat(node.get("山田").has("ヤマタ"), is(false));
    }

    // ---- DictPoolMain（合成JSONディレクトリから辞書プールを生成） ----

    private static Map<String, Map<String, Map<String, ResultAttr>>> runDictPoolMain(Path dir) throws Exception {
        String json = SYNTH_JSON;
        for (Resources.PropKey k : List.of(Resources.PropKey.DIC_STATISTICS, Resources.PropKey.DIC_RELIABLE,
                Resources.PropKey.DIC_UNRELIABLE, Resources.PropKey.DIC_TANKANJI, Resources.PropKey.DIC_ITAIJI)) {
            Path p = dir.resolve("res" + Resources.getProperty(k));
            Files.createDirectories(p.getParent());
            Files.writeString(p, json, StandardCharsets.UTF_8);
        }
        Path out = dir.resolve("pool.dat");
        PrintStream orig = System.out;
        System.setOut(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
        try {
            DictPoolMain.main(new String[]{"--resource_dir", dir.resolve("res").toString(), "--outfile", out.toString()});
        } finally {
            System.setOut(orig);
        }
        try (ObjectInputStream ois = new ObjectInputStream(Files.newInputStream(out))) {
            @SuppressWarnings("unchecked")
            Map<String, Map<String, Map<String, ResultAttr>>> pool = (Map<String, Map<String, Map<String, ResultAttr>>>) ois.readObject();
            return pool;
        }
    }

    @Test
    void dictPoolMainSerializesAllDictionaries(@TempDir Path dir) throws Exception {
        Map<String, Map<String, Map<String, ResultAttr>>> pool = runDictPoolMain(dir);
        String stat = Resources.getProperty(Resources.PropKey.DIC_STATISTICS);
        assertThat(pool.size(), equalTo(10));
        assertThat(pool, hasKey(DictPool.getMapKey(stat, true) + "_" + DictPoolMain.minFreq));
        assertThat(pool, hasKey(DictPool.getMapKey(Resources.getProperty(Resources.PropKey.DIC_ITAIJI), false) + "_0"));
        // 統計辞書は最小頻度でフィルタされる
        assertThat(pool.get(DictPool.getMapKey(stat, false) + "_" + DictPoolMain.minFreq).get("山田").keySet(), contains("ヤマダ"));
        String rel = Resources.getProperty(Resources.PropKey.DIC_RELIABLE);
        assertThat(pool.get(DictPool.getMapKey(rel, false) + "_0").get("山田").keySet(), containsInAnyOrder("ヤマダ", "ヤマタ"));
    }

    @Test
    void dictPoolMainFailsForMissingDirectory(@TempDir Path dir) {
        PrintStream orig = System.out;
        System.setOut(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
        try {
            Exception e = assertThrows(Exception.class, () -> DictPoolMain.main(new String[]{
                    "--resource_dir", dir.resolve("nothing").toString(), "--outfile", dir.resolve("o.dat").toString()}));
            assertThat(e.getMessage(), containsString("nothing"));
        } finally {
            System.setOut(orig);
        }
        assertThat(Files.exists(dir.resolve("o.dat")), is(false));
    }

    @Test
    void dictPoolMainKeysMatchDictPoolLookupKeys(@TempDir Path dir) throws Exception {
        Map<String, Map<String, Map<String, ResultAttr>>> pool = runDictPoolMain(dir);
        String stat = Resources.getProperty(Resources.PropKey.DIC_STATISTICS);
        int minFreq = Integer.parseInt(Resources.getProperty(Resources.PropKey.DIC_STATISTICS_MINFREQ));
        assertThat(pool.keySet(), hasItem(DictPool.getMapKey(stat, true) + "_" + minFreq));
        String rel = Resources.getProperty(Resources.PropKey.DIC_RELIABLE);
        assertThat(pool.keySet(), hasItem(DictPool.getMapKey(rel, true) + "_0"));
        DictPool loaded = newPool(pool);
        assertThat(loaded.load(stat, true, minFreq), sameInstance(pool.get(DictPool.getMapKey(stat, true) + "_" + minFreq)));
        assertThat(loaded.load(rel, true, 0), sameInstance(pool.get(DictPool.getMapKey(rel, true) + "_0")));
    }
}
