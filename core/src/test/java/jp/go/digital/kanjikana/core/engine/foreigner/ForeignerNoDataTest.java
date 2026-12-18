/*
 * MIT License
 *
 * Copyright (c) 2024 デジタル庁
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package jp.go.digital.kanjikana.core.engine.foreigner;

import jp.go.digital.kanjikana.core.engine.foreigner.aligner.DpList;
import jp.go.digital.kanjikana.core.engine.foreigner.aligner.DpResult;
import jp.go.digital.kanjikana.core.engine.foreigner.lib.Romaji;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

/**
 * 外国人氏名の突合（同梱のja_en.dicのみ使用）のテスト
 */
@Tag("nodata")
class ForeignerNoDataTest {

    private static ForeignerOutput run(String en, String ja) throws Exception {
        return new Foreigner().run(en, ja);
    }

    @Test
    void stringChecks() {
        assertThat(Foreigner.en_string_check("ＴＡＮＡＫＡ　ＨＡＮＡＫＯ"), is(true));
        assertThat(Foreigner.en_string_check("tanaka"), is(true));
        assertThat(Foreigner.en_string_check("ABCDEFGHIJKLMNOPQRSTUVWXYZ"), is(true));
        assertThat(Foreigner.en_string_check("ABC-123"), is(true));
        assertThat(Foreigner.en_string_check("ｔａｎａｋａ"), is(false));
        assertThat(Foreigner.en_string_check("田中"), is(false));
        assertThat(Foreigner.ja_string_check("タナカ　ハナコ"), is(true));
        assertThat(Foreigner.ja_string_check("ジョン・スミス"), is(true));
        assertThat(Foreigner.ja_string_check("たなか"), is(false));
        assertThat(Foreigner.ja_string_check("ﾀﾅｶ"), is(false));
    }

    @Test
    void matchedName() throws Exception {
        ForeignerOutput o = run("ＴＡＮＡＫＡ", "タナカ");
        assertThat(o.getCode(), equalTo("0000000"));
        assertThat(o.getEn_string(), equalTo("tanaka"));
        assertThat(o.getJa_string(), equalTo("タナカ"));
        assertThat(o.getR().doubtful, is(false));
        assertThat(o.getR().out, contains(List.of("タ", "Ta", "ta"), List.of("ナ", "Na", "na"), List.of("カ", "Ka", "ka")));
    }

    @Test
    void alphabetMatchingDoesNotDependOnDefaultLocale() throws Exception {
        java.util.Locale original = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.ROOT);
            ForeignerOutput expected = run("ＢＩＬＬＹ", "ビリー");
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr-TR"));
            ForeignerOutput actual = run("ＢＩＬＬＹ", "ビリー");
            assertThat(actual.getCode(), equalTo(expected.getCode()));
            assertThat(actual.getEn_string(), equalTo(expected.getEn_string()));
        } finally {
            java.util.Locale.setDefault(original);
        }
    }

    @Test
    void matchedNamesWithIrregularSpelling() throws Exception {
        assertThat(run("ＪＯＨＮ", "ジョン").getCode(), equalTo("0000000"));
        assertThat(run("ＭＩＣＨＡＥＬ", "マイケル").getCode(), equalTo("0000000"));
    }

    @Test
    void multipleWordsInOrder() throws Exception {
        ForeignerOutput o = run("ＴＡＮＡＫＡ　ＨＡＮＡＫＯ", "タナカ　ハナコ");
        assertThat(o.getCode(), equalTo("0000000"));
        assertThat(o.getEn_string(), equalTo("tanaka hanako"));
        assertThat(o.getJa_string(), equalTo("タナカ・ハナコ"));
    }

    @Test
    void reversedOrderSetsSixthDigit() throws Exception {
        ForeignerOutput o = run("ＴＡＮＡＫＡ　ＨＡＮＡＫＯ", "ハナコ　タナカ");
        assertThat(o.getCode(), equalTo("0000010"));
        assertThat(o.getEn_string(), equalTo("hanako tanaka"));
    }

    @Test
    void initialIsRemovedAndFlagged() throws Exception {
        ForeignerOutput o = run("Ｔ　ＴＡＮＡＫＡ", "タナカ");
        assertThat(o.getCode(), equalTo("0010000"));
        assertThat(o.getEn_string(), equalTo("tanaka"));
    }

    @Test
    void lengthMismatchAndUnmatched() throws Exception {
        assertThat(run("ＴＡＮＡＫＡ", "タナカ　ハナコ").getCode(), equalTo("0000101"));
        ForeignerOutput ng = run("ＴＡＮＡＫＡ", "ヤマダ");
        assertThat(ng.getCode(), equalTo("0000001"));
        assertThat(ng.getR().doubtful, is(true));
    }

    @Test
    void invalidCharactersAreRejectedEarly() throws Exception {
        ForeignerOutput kanji = run("山田", "ヤマダ");
        assertThat(kanji.getCode(), equalTo("1111111"));
        assertThat(kanji.getEn_string(), nullValue());
        assertThat(run("ＴＡＮＡＫＡ", "たなか").getCode(), equalTo("0111111"));
    }

    @Test
    void listPairsGeneratesPermutationsInOrder() {
        ListPairs lp = new ListPairs();
        lp.set(new String[]{"A", "B", "C"});
        assertThat(lp.getAllList(), contains(
                List.of("A", "B", "C"), List.of("A", "C", "B"), List.of("B", "A", "C"),
                List.of("B", "C", "A"), List.of("C", "A", "B"), List.of("C", "B", "A")));
    }

    @Test
    void alignerAlignsRomajiCharacters() throws Exception {
        DpResult d = new Aligner().dp_main("TaNaKa", "tanaka");
        assertThat(d.getList().size(), equalTo(6));
        StringBuilder src = new StringBuilder();
        StringBuilder tgt = new StringBuilder();
        for (DpList l : d.getList()) {
            src.append(String.join("", l.getSource()));
            tgt.append(String.join("", l.getTarget()));
        }
        assertThat(src.toString(), equalTo("TaNaKa"));
        assertThat(tgt.toString(), equalTo("tanaka"));
        assertThat(d.getScore(), equalTo(8988));
    }

    @Test
    void romajiConvertsKatakana() throws Exception {
        Romaji r = new Romaji();
        assertThat(r.k2r("タナカ"), equalTo("TaNaKa"));
        assertThat(r.k2r("ジョン・スミス"), equalTo("3o0@SuMiSu"));
        assertThat(r.k2r("キャー"), equalTo("Kja+"));
        assertThat(r.k2r("ッカ"), equalTo("!Ka"));
        assertThat(r.k2r("タナカ", true), contains(List.of("タ", "Ta"), List.of("ナ", "Na"), List.of("カ", "Ka")));
    }

    @Test
    void romajiNormalizesKatakana() throws Exception {
        Romaji r = new Romaji();
        assertThat(r.k2k("タナカ"), equalTo("タナカ"));
        assertThat(r.k2k("ジョウ"), equalTo("ジョウ"));
        assertThat(r.k2k("ヂャ"), equalTo("ジャ"));
        assertThat(r.k2k("ヴァ"), equalTo("ヴァ"));
    }
}
