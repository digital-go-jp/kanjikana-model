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

package jp.go.digital.kanjikana.core.utils;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;

/**
 * 辞書・モデルに依存しない {@link Moji} の正規化・文字種判定のテスト
 */
@Tag("nodata")
class MojiNormalizeTest {

    @Test
    void normalizeBasicConvertsHankakuKanaAndSpaces() {
        assertThat(Moji.normalize_basic("ﾔﾏﾀﾞ ﾀﾛｳ"), equalTo("ヤマダ　タロウ"));
        assertThat(Moji.normalize_basic("ﾋﾞﾘｰ ｼﾞｮｴﾙ"), equalTo("ビリー　ジョエル"));
    }

    @Test
    void normalizeBasicConvertsHiraganaToKatakanaAndCollapsesSpaces() {
        assertThat(Moji.normalize_basic("やまだ  たろう"), equalTo("ヤマダ　タロウ"));
    }

    @Test
    void normalizeBasicCombinesSeparatedDakuten() {
        assertThat(Moji.normalize_basic("ヤマタ゛　ホ゛ーイ"), equalTo("ヤマダ　ボーイ"));
        assertThat(Moji.normalize_basic("ト゛"), equalTo("ド"));
    }

    @Test
    void normalizeBasicConvertsAlphabetAndHyphensToZenkaku() {
        assertThat(Moji.normalize_basic("abc-xyz"), equalTo("ＡＢＣーＸＹＺ"));
        assertThat(Moji.normalize_basic("ア−イ―ウ‐エ"), equalTo("アーイーウーエ"));
    }

    @Test
    void normalizeConvertsSmallKanaAndOldKana() {
        assertThat(Moji.normalize("ジョウジ　タカヲ　ヰヱ"), equalTo("ジヨウジ タカオ イエ"));
        assertThat(Moji.normalize("ㇷ゚ㇰヶヵ"), equalTo("プクケカ"));
    }

    @Test
    void normalizeUpperCasesAlphabet() {
        assertThat(Moji.normalize("billy"), equalTo("ＢＩＬＬＹ"));
    }

    @Test
    void alphabetNormalizationDoesNotDependOnDefaultLocale() {
        java.util.Locale original = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr-TR"));
            assertThat(Moji.normalize("billy"), equalTo("ＢＩＬＬＹ"));
        } finally {
            java.util.Locale.setDefault(original);
        }
    }

    @Test
    void normalizeKeepsSurrogatePairsAndKanji() {
        assertThat(Moji.normalize("𠮷田　太郎"), equalTo("𠮷田 太郎"));
        assertThat(Moji.normalize("髙橋　①"), equalTo("髙橋 １"));
    }

    @Test
    void toZenkakuUpperConvertsWidthAndCase() {
        assertThat(Moji.toZenkakuUpper("ｱｲｳ abc ①"), equalTo("アイウ ＡＢＣ １"));
    }

    @Test
    void isHiraganaChecksAllCharacters() {
        assertThat(Moji.isHiragana(null), is(false));
        assertThat(Moji.isHiragana(""), is(false));
        assertThat(Moji.isHiragana("やまだ"), is(true));
        assertThat(Moji.isHiragana("やまダ"), is(false));
    }

    @Test
    void isKatakanaChecksAllCharacters() {
        assertThat(Moji.isKatakana(null), is(false));
        assertThat(Moji.isKatakana(""), is(false));
        assertThat(Moji.isKatakana("ヤマダ"), is(true));
        assertThat(Moji.isKatakana("ヴァ・ー"), is(true));
        assertThat(Moji.isKatakana("ﾔﾏﾀﾞ"), is(false));
        assertThat(Moji.isKatakana("ヤマ　ダ"), is(false));
    }

    @Test
    void isAlphabetAcceptsOnlyZenkakuAlphabet() {
        assertThat(Moji.isAlphabet(null), is(false));
        assertThat(Moji.isAlphabet(""), is(false));
        assertThat(Moji.isAlphabet("ＡＢＣ"), is(true));
        assertThat(Moji.isAlphabet("abc"), is(false));
    }

    @Test
    void isKinsokuDetectsInvalidLeadingCharacters() {
        assertThat(Moji.isKinsoku(null), is(true));
        assertThat(Moji.isKinsoku(""), is(true));
        assertThat(Moji.isKinsoku("ヤマダ"), is(false));
        assertThat(Moji.isKinsoku("山田"), is(false));
        assertThat(Moji.isKinsoku("ャマダ"), is(true));
        assertThat(Moji.isKinsoku("ーア"), is(true));
        assertThat(Moji.isKinsoku("ンア"), is(true));
        assertThat(Moji.isKinsoku("ッア"), is(true));
    }
}
