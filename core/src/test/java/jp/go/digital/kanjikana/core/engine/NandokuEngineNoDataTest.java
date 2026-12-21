package jp.go.digital.kanjikana.core.engine;

import jp.go.digital.kanjikana.core.engine.dict.DictIF;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

/**
 * 難読（キラキラネーム）エンジンを、合成辞書（メモリ上のスタブ）だけで検証する。
 * 実辞書・異体字辞書は読み込まない（hasItaiji=false でダミー異体字辞書を使用）。
 */
@Tag("nodata")
class NandokuEngineNoDataTest {

    /** メモリ上の合成辞書。getAttr は辞書名を由来として返す */
    static final class MapDict implements DictIF {
        private final Map<String, List<String>> map;
        private final boolean normalized;
        private final String name;

        MapDict(String name, boolean normalized, Map<String, List<String>> map) {
            this.name = name;
            this.normalized = normalized;
            this.map = map;
        }

        static MapDict of(String name, String... kv) {
            Map<String, List<String>> m = new LinkedHashMap<>();
            for (int i = 0; i < kv.length; i += 2) {
                m.computeIfAbsent(kv[i], k -> new ArrayList<>()).add(kv[i + 1]);
            }
            return new MapDict(name, false, m);
        }

        @Override
        public boolean containsKey(String key) {
            return map.containsKey(key);
        }

        @Override
        public boolean containsValueKey(String key, String valueKey) {
            return containsKey(key) && map.get(key).contains(valueKey);
        }

        @Override
        public List<String> getValue(String key) {
            return map.getOrDefault(key, new ArrayList<>());
        }

        @Override
        public ResultAttr getAttr(String key, String valueKey) {
            return new ResultAttr(null, List.of(name), null);
        }

        @Override
        public int getMaxKeyLen() {
            return map.keySet().stream().mapToInt(String::length).max().orElse(0);
        }

        @Override
        public int getMaxValLen() {
            return map.values().stream().flatMap(List::stream).mapToInt(String::length).max().orElse(0);
        }

        @Override
        public boolean isNormalized() {
            return normalized;
        }
    }

    private static NandokuEngine engine(DictIF... dicts) throws Exception {
        return new NandokuEngine(List.of(dicts), false);
    }

    /** 結果チェーンを「漢字:カナ」のリストにする */
    private static List<String> parts(ResultEngineParts r) {
        List<String> out = new ArrayList<>();
        for (ResultEngineParts p = r; p != null; p = p.getNextResult()) {
            out.add(p.getKanji() + ":" + p.getKana());
        }
        return out;
    }

    private static final MapDict BASE = MapDict.of("synth",
            "山", "ヤマ",
            "田", "ダ",
            "田", "タ",
            "心愛", "ココア");

    @Test
    void isAlwaysValid() throws Exception {
        assertThat(engine(BASE).isValidEngine(), is(true));
    }

    @Test
    void matchesByConcatenatingSingleKanjiReadings() throws Exception {
        ResultEngineParts r = engine(BASE).check("山田", "ヤマダ");
        assertThat(r.getType(), equalTo(ResultEngineParts.Type.OK));
        assertThat(parts(r), contains("山:ヤマ", "田:ダ"));
        assertThat(r.getKanji_begin_idx(), equalTo(0));
        assertThat(r.getKanji_end_idx(), equalTo(1));
        assertThat(r.getKana_begin_idx(), equalTo(0));
        assertThat(r.getKana_end_idx(), equalTo(2));
        assertThat(r.getNextResult().getPrevResult(), equalTo(r));
        assertThat(r.getAttr().getDictNames(), contains("synth"));
        assertThat(r.getEngine() instanceof NandokuEngine, is(true));
    }

    @Test
    void partialReadingIsAllowedWithoutOkiji() throws Exception {
        // 「山」の読み「ヤマ」の一部「ヤ」を使う（読みの一部が入る名）
        ResultEngineParts r = engine(BASE).check("山田", "ヤダ");
        assertThat(r.getType(), equalTo(ResultEngineParts.Type.OK));
        assertThat(parts(r), contains("山:ヤ", "田:ダ"));
    }

    @Test
    void jukujikunUsesMultiCharKey() throws Exception {
        ResultEngineParts r = engine(BASE).check("心愛", "ココア");
        assertThat(r.getType(), equalTo(ResultEngineParts.Type.OK));
        assertThat(parts(r), contains("心愛:ココア"));
        assertThat(r.getNextResult(), nullValue());
    }

    @Test
    void notFoundWhenReadingDoesNotMatch() throws Exception {
        ResultEngineParts r = engine(BASE).check("山田", "カワダ");
        assertThat(r.getType(), equalTo(ResultEngineParts.Type.NOT_FOUND));
        assertThat(r.getKanji(), equalTo("山田"));
        assertThat(r.getKana(), equalTo("カワダ"));
    }

    @Test
    void notFoundWhenKanaIsLongerThanReadings() throws Exception {
        assertThat(engine(BASE).check("山田", "ヤマダア").getType(), equalTo(ResultEngineParts.Type.NOT_FOUND));
        assertThat(engine(BASE).check("山田", "").getType(), equalTo(ResultEngineParts.Type.NOT_FOUND));
    }

    @Test
    void emptyKanaWithSingleKanjiIsNotFound() throws Exception {
        ResultEngineParts r = engine(BASE).check("山", "");
        assertThat(r, notNullValue());
        assertThat(r.getType(), equalTo(ResultEngineParts.Type.NOT_FOUND));
    }

    @Test
    void alphabetHiraganaKatakanaInputsAreRejected() throws Exception {
        NandokuEngine e = engine(MapDict.of("synth", "ＡＢ", "エービー", "ヤマ", "ヤマ"));
        assertThat(e.check("ＡＢ", "エービー").getType(), equalTo(ResultEngineParts.Type.NOT_FOUND));
        assertThat(e.check("AB", "エービー").getType(), equalTo(ResultEngineParts.Type.NOT_FOUND));
        assertThat(e.check("やま", "ヤマ").getType(), equalTo(ResultEngineParts.Type.NOT_FOUND));
        assertThat(e.check("ヤマ", "ヤマ").getType(), equalTo(ResultEngineParts.Type.NOT_FOUND));
        // 全角スペースを除去して判定される
        assertThat(e.check("ヤマ　ヤマ", "ヤマヤマ").getType(), equalTo(ResultEngineParts.Type.NOT_FOUND));
    }

    @Test
    void okijiSkipsUnreadableKanjiResultOverall() throws Exception {
        // 「川」は辞書にない＝置き字として読まない
        ResultEngineParts r = engine(BASE).check("山川田", "ヤマダ");
        assertThat(r.getType(), equalTo(ResultEngineParts.Type.OK));
        assertThat(r.getKanji_orig(), equalTo("山川田"));
        assertThat(r.getKana_orig(), equalTo("ヤマダ"));
    }

    @Test
    void okijiPartsReferToOriginalKanjiPositions() throws Exception {
        ResultEngineParts r = engine(BASE).check("山川田", "ヤマダ");
        assertThat(parts(r), contains("山:ヤマ", "田:ダ"));
        assertThat(r.getNextResult().getKanji_begin_idx(), equalTo(2));
        assertThat(r.getNextResult().getKanji_end_idx(), equalTo(3));
    }

    @Test
    void okijiAtEitherEndPreservesPositions() throws Exception {
        ResultEngineParts first = engine(BASE).check("川山田", "ヤマダ");
        assertThat(parts(first), contains("山:ヤマ", "田:ダ"));
        assertThat(first.getKanji_begin_idx(), equalTo(1));
        ResultEngineParts last = engine(BASE).check("山田川", "ヤマダ");
        assertThat(parts(last), contains("山:ヤマ", "田:ダ"));
        assertThat(last.getNextResult().getKanji_end_idx(), equalTo(2));
    }

    @Test
    void resultChainRetainsAllThreeParts() throws Exception {
        MapDict dict = MapDict.of("synth", "山", "ヤマ", "田", "ダ", "川", "カワ");
        ResultEngineParts r = engine(dict).check("山田川", "ヤマダカワ");
        assertThat(parts(r), contains("山:ヤマ", "田:ダ", "川:カワ"));
        assertThat(r.getNextResult().getNextResult().getPrevResult(), equalTo(r.getNextResult()));
    }

    @Test
    void okijiWithinCompoundUsesTheRemainingCharactersForLookup() throws Exception {
        MapDict dict = MapDict.of("synth", "山田", "ヤマダ");
        ResultEngineParts r = engine(dict).check("山川田", "ヤマダ");
        assertThat(r.getType(), equalTo(ResultEngineParts.Type.OK));
        assertThat(parts(r), contains("山川田:ヤマダ"));
        assertThat(r.getKanji_begin_idx(), equalTo(0));
        assertThat(r.getKanji_end_idx(), equalTo(3));
    }

    @Test
    void okijiCombinedWithPartialReadingIsRejected() throws Exception {
        // v1.8: 置き字があるときは読みの部分文字列を使わない（「ヤ」は「ヤマ」の一部）
        assertThat(engine(BASE).check("山川田", "ヤダ").getType(), equalTo(ResultEngineParts.Type.NOT_FOUND));
    }

    @Test
    void fullReadingFromAnotherDictionaryWinsOverPartial() throws Exception {
        // 辞書Aでは「ヤマ」は「ヤマト」の部分文字列、辞書Bでは完全な読み。置き字時は完全な読みが必要
        MapDict a = MapDict.of("dictA", "山", "ヤマト", "田", "ダ");
        MapDict b = MapDict.of("dictB", "山", "ヤマ");
        for (List<DictIF> order : List.<List<DictIF>>of(List.of(a, b), List.of(b, a))) {
            NandokuEngine e = new NandokuEngine(order, false);
            ResultEngineParts r = e.check("山川田", "ヤマダ");
            assertThat(r.getType(), equalTo(ResultEngineParts.Type.OK));
            assertThat(r.getAttr().getDictNames(), contains("dictB"));
        }
    }

    @Test
    void sameFullReadingInTwoDictionariesKeepsFirst() throws Exception {
        MapDict a = MapDict.of("dictA", "山", "ヤマ");
        MapDict b = MapDict.of("dictB", "山", "ヤマ");
        ResultEngineParts r = new NandokuEngine(List.of(a, b), false).check("山", "ヤマ");
        assertThat(r.getAttr().getDictNames(), contains("dictA"));
    }

    @Test
    void emptyDictionariesAreIgnored() throws Exception {
        MapDict empty = new MapDict("empty", false, new LinkedHashMap<>());
        NandokuEngine e = new NandokuEngine(List.of(empty), false);
        assertThat(e.check("山", "ヤマ").getType(), equalTo(ResultEngineParts.Type.NOT_FOUND));
        assertThat(new NandokuEngine(List.of(empty, BASE), false).check("山", "ヤマ").getType(),
                equalTo(ResultEngineParts.Type.OK));
    }

    @Test
    void keysLongerThanMaxKeyLenAreNotLookedUp() throws Exception {
        // 単漢字のみの辞書では2文字キーは引かれず、単漢字の組み合わせで判定される
        MapDict single = MapDict.of("single", "心", "ココ", "愛", "ア");
        ResultEngineParts r = engine(single).check("心愛", "ココア");
        assertThat(parts(r), contains("心:ココ", "愛:ア"));
    }

    @Test
    void normalizedDictionaryLooksUpNormalizedKanji() throws Exception {
        Map<String, List<String>> m = new LinkedHashMap<>();
        m.put("山", List.of("ヤマ"));
        MapDict norm = new MapDict("norm", true, m);
        assertThat(engine(norm).check("山", "ヤマ").getType(), equalTo(ResultEngineParts.Type.OK));
    }

    @Test
    void readingsStartingWithKinsokuCharAreSkipped() throws Exception {
        // 「ッ」「ー」で始まる部分文字列は読みとして使わない
        MapDict d = MapDict.of("synth", "八", "ハッ", "田", "タ");
        NandokuEngine e = engine(d);
        assertThat(e.check("八田", "ハッタ").getType(), equalTo(ResultEngineParts.Type.OK));
        assertThat(e.check("八田", "ッタ").getType(), equalTo(ResultEngineParts.Type.NOT_FOUND));
    }

    @Test
    void repeatedCallsUseMemoAndStayConsistent() throws Exception {
        NandokuEngine e = engine(BASE);
        List<String> first = parts(e.check("山田", "ヤマダ"));
        List<String> second = parts(e.check("山田", "ヤマダ"));
        assertThat(second, equalTo(first));
    }

    @Test
    void itaijiVariantIsTriedWhenNoReading() throws Exception {
        // 合成の異体字辞書を差し込む（実異体字辞書は読み込まない）
        MapDict itaiji = new MapDict("itaiji", false, Map.of("邊", List.of("邊", "辺")));
        NandokuEngine e = engine(MapDict.of("synth", "辺", "ベ", "山", "ヤマ"));
        Field f = NandokuEngine.class.getDeclaredField("idic");
        f.setAccessible(true);
        f.set(e, itaiji);
        ResultEngineParts r = e.check("山邊", "ヤマベ");
        assertThat(r.getType(), equalTo(ResultEngineParts.Type.OK));
        assertThat(parts(r), contains("山:ヤマ", "邊:ベ"));
        // 異体字に読みがない場合はNOT_FOUND
        assertThat(e.check("山邊", "ヤマナ").getType(), equalTo(ResultEngineParts.Type.NOT_FOUND));
    }

    @Test
    void itaijiReplacementUsesFirstCandidate() throws Exception {
        MapDict itaiji = new MapDict("itaiji", false, Map.of("髙", List.of("高")));
        NandokuEngine e = engine(MapDict.of("synth", "高", "タカ"));
        Field f = NandokuEngine.class.getDeclaredField("idic");
        f.setAccessible(true);
        f.set(e, itaiji);
        ResultEngineParts r = e.check("髙", "タカ");
        assertThat(r.getType(), equalTo(ResultEngineParts.Type.OK));
        assertThat(r.getKanji(), equalTo("高"));
    }

    // ---- 内部クラス（Yomi / YomiList / KanjiIdxKana）----

    private static Object newInner(String simpleName, Class<?>[] types, Object... args) throws Exception {
        Class<?> c = Class.forName(NandokuEngine.class.getName() + "$" + simpleName);
        Constructor<?> ctor = c.getDeclaredConstructor(types);
        ctor.setAccessible(true);
        return ctor.newInstance(args);
    }

    private static Object newYomi() throws Exception {
        return newInner("Yomi",
                new Class<?>[]{String.class, String.class, String.class, boolean.class, DictIF.class, ResultAttr.class},
                "山", "ヤ", "ヤマ", true, BASE, new ResultAttr());
    }

    @Test
    void yomiAndYomiListInternals() throws Exception {
        Object yomi = newYomi();
        assertThat(yomi.toString(), equalTo("山,ヤ,ヤマ,true,MapDict"));
        Method getKana = yomi.getClass().getDeclaredMethod("getKana");
        getKana.setAccessible(true);
        assertThat(getKana.invoke(yomi), equalTo("ヤ"));
        Method getAttr = yomi.getClass().getDeclaredMethod("getAttr");
        getAttr.setAccessible(true);
        assertThat(getAttr.invoke(yomi), notNullValue());

        Object list = newInner("YomiList", new Class<?>[]{String.class}, "山");
        Method add = list.getClass().getDeclaredMethod("add", yomi.getClass());
        add.setAccessible(true);
        add.invoke(list, yomi);
        Method getYomi = list.getClass().getDeclaredMethod("getYomi");
        getYomi.setAccessible(true);
        assertThat(((List<?>) getYomi.invoke(list)).size(), equalTo(1));
        Method getKanji = list.getClass().getDeclaredMethod("getKanji");
        getKanji.setAccessible(true);
        assertThat(getKanji.invoke(list), equalTo("山"));
    }

    @Test
    void kanjiIdxKanaKeepsYomi() throws Exception {
        Object yomi = newYomi();
        Object kik = newInner("KanjiIdxKana",
                new Class<?>[]{int.class, int.class, yomi.getClass(), int.class, int.class},
                3, 4, yomi, 0, 1);
        Method getYomi = kik.getClass().getDeclaredMethod("getYomi");
        getYomi.setAccessible(true);
        assertThat(getYomi.invoke(kik), equalTo(yomi));
        assertThat(kik.toString().endsWith("yomi;山,ヤ,ヤマ,true,MapDict"), is(true));
    }

    @Test
    void kanjiIdxKanaToStringShowsKanjiPositions() throws Exception {
        Object yomi = newYomi();
        Object kik = newInner("KanjiIdxKana",
                new Class<?>[]{int.class, int.class, yomi.getClass(), int.class, int.class},
                3, 4, yomi, 0, 1);
        assertThat(kik.toString(), equalTo("kanji;[3,4],kana;[0,1],yomi;山,ヤ,ヤマ,true,MapDict"));
    }
}
