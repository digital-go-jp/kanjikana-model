package jp.go.digital.kanjikana.core.engine.foreigner.lib;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

/**
 * 外国人氏名照合の文字種テーブル(CharApi/Char)と拗音置換(Utils)の単体テスト。辞書・モデル不要
 */
@Tag("nodata")
class CharApiNoDataTest {
    private final Char chars = new Char();

    private static List<String> split(String s) {
        return Arrays.asList(s.split(""));
    }

    @Test
    void typeEnumLookup() {
        for (CharApi.Type t : CharApi.Type.values()) {
            assertThat(CharApi.Type.getType(t.getVal()), equalTo(t));
        }
        assertThat(CharApi.Type.getType("c"), equalTo(CharApi.Type.c));
        assertThat(CharApi.Type.getType("C"), equalTo(CharApi.Type.C));
        assertThat(CharApi.Type.getType("z"), nullValue());
        assertThat(CharApi.Type.getType(""), nullValue());
    }

    @Test
    void validEnString() {
        assertThat(chars.valid_en_string("taro"), is(true));
        assertThat(chars.valid_en_string("TARO YAMADA"), is(true)); // 小文字化して判定
        assertThat(chars.valid_en_string("o'hara-smith=x"), is(true));
        assertThat(chars.valid_en_string(""), is(true));
        assertThat(chars.valid_en_string("taro1"), is(false));
        assertThat(chars.valid_en_string("tarō"), is(false));
        assertThat(chars.valid_en_string("ｔａｒｏ"), is(false)); // 全角は不可
        assertThat(chars.valid_en_string("タロ"), is(false));
    }

    @Test
    void validJaString() {
        assertThat(chars.valid_ja_string("タロウ"), is(true));
        assertThat(chars.valid_ja_string("ヤマダ・タロウ"), is(true));
        assertThat(chars.valid_ja_string("ヴァン＝ー－"), is(true));
        assertThat(chars.valid_ja_string("たろう"), is(false));
        assertThat(chars.valid_ja_string("ﾀﾛｳ"), is(false));
        assertThat(chars.valid_ja_string("タロウ "), is(false));
        assertThat(chars.valid_ja_string(""), is(false));
    }

    @Test
    void enTypeString() {
        assertThat(chars.en_type_string(split("taro")), equalTo("cvcv"));
        assertThat(chars.en_type_string(split("o'k- =")), equalTo("vXcXXX"));
        // 未定義文字（大文字含む）は空文字として連結される
        assertThat(chars.en_type_string(split("T1a")), equalTo("v"));
        assertThat(chars.en_type_string(List.of()), equalTo(""));
    }

    @Test
    void jaTypeString() {
        assertThat(chars.ja_type_string(split("KjaA+")), equalTo("CsvVl"));
        assertThat(chars.ja_type_string(split("0@=-")), equalTo("CXXX"));
        // 小文字の子音は大文字にして引く
        assertThat(chars.ja_type_string(split("ka")), equalTo("Cv"));
        assertThat(chars.ja_type_string(split("?")), equalTo(""));
        Map<String, CharApi.Type> custom = new HashMap<>();
        custom.put("X", CharApi.Type.s);
        assertThat(chars.type_string(custom, split("xXy")), equalTo("ss"));
    }

    @Test
    @Disabled("bug: CharApi.Type.Q の値が \"O\" になっており、Aligner が期待する促音タイプ \"Q\"（スコア2000）にならない")
    void sokuonTypeIsQ() {
        assertThat(chars.ja_type_string(split("!")), equalTo("Q"));
    }

    @Test
    void jaConsonant() {
        assertThat(chars.ja_consonant("K"), is(true));
        assertThat(chars.ja_consonant("0"), is(true));
        assertThat(chars.ja_consonant("A"), is(false));
        assertThat(chars.ja_consonant("j"), is(false));
        assertThat(chars.ja_consonant("?"), is(false));
    }

    @Test
    void defineCharOverwrites() {
        Map<String, CharApi.Type> table = new HashMap<>();
        chars.define_char(table, List.of("a", "b"), CharApi.Type.v);
        chars.define_char(table, List.of("b"), CharApi.Type.c);
        assertThat(table.get("a"), equalTo(CharApi.Type.v));
        assertThat(table.get("b"), equalTo(CharApi.Type.c));
    }

    @SuppressWarnings("unchecked")
    private List<List<String>> corrToFeature(String ka, String en, String ro) throws Exception {
        Method m = CharApi.class.getDeclaredMethod("corr_to_feature", List.class);
        m.setAccessible(true);
        return (List<List<String>>) m.invoke(chars, Arrays.asList(ka, en, ro));
    }

    @Test
    void corrToFeatureNormal() throws Exception {
        assertThat(corrToFeature("カ", "ka", "Ka"), contains(
                List.of("ka"), List.of("ka"), List.of("cv"), List.of("カ"), List.of("Cv"),
                List.of("K", "K"), List.of("a", "a", "v")));
    }

    @Test
    void corrToFeatureLongVowelAndSemivowel() throws Exception {
        List<List<String>> f = corrToFeature("キョー", "kyo", "Kjo+");
        assertThat(f.get(4), equalTo(List.of("Csvl")));
        assertThat(f.get(5), equalTo(List.of("Kj", "K")));
        assertThat(f.get(6), equalTo(List.of("o+", "o", "l")));
    }

    @Test
    void corrToFeatureVowelOnlyHasNoConsonant() throws Exception {
        List<List<String>> f = corrToFeature("ア", "a", "A");
        assertThat(f.get(5), equalTo(List.of("*", "*")));
        assertThat(f.get(6), equalTo(List.of("A", "A", "V")));
    }

    @Test
    void corrToFeatureConsonantOnlyHasNoVowel() throws Exception {
        List<List<String>> f = corrToFeature("ン", "n", "0");
        assertThat(f.get(5), equalTo(List.of("0", "0")));
        assertThat(f.get(6), equalTo(List.of("*", "*", "*")));
    }

    @Test
    void corrToFeatureDeletedKatakana() throws Exception {
        assertThat(corrToFeature("", "h", ""), contains(
                List.of("h"), List.of("h"), List.of("c"),
                List.of("*", "*", "*", "*", "*", "*", "*")));
    }

    @Test
    void replaceYouonMakesSmallKanaNormalSize() {
        assertThat(Utils.replaceYouon("ショウジ"), equalTo("シヨウジ"));
        assertThat(Utils.replaceYouon("ァィゥェォャュョヮ"), equalTo("アイウエオヤユヨワ"));
        assertThat(Utils.replaceYouon("ッ"), equalTo("ッ")); // 促音は対象外
        assertThat(Utils.replaceYouon(""), equalTo(""));
        assertThat(Utils.replaceYouon("ABC"), equalTo("ABC"));
    }
}
