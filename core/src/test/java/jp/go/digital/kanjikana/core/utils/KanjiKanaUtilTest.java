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

import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;

/**
 * {@link KanjiKanaUtil#kanji_split(String)} のテスト（外部仕様 2.2 の例）
 */
@Tag("nodata")
class KanjiKanaUtilTest {

    @Test
    void plainNameIsReturnedAsIs() {
        assertThat(KanjiKanaUtil.kanji_split("山田　太郎"), contains("山田　太郎"));
    }

    @Test
    void oldSurnameInBracketsProducesTwoNames() {
        assertThat(KanjiKanaUtil.kanji_split("日本［東京］　花子"), contains("日本　花子", "東京　花子"));
    }

    @Test
    void alphabetNameWithChineseNameAndAlias() {
        List<String> res = KanjiKanaUtil.kanji_split("ＪＡＰＡＮ　ＦＬＯＷＥＲ＿日本　花子（東京　雪子）");
        assertThat(res, contains("ＪＡＰＡＮ　ＦＬＯＷＥＲ", "日本　花子", "東京　雪子"));
    }

    @Test
    void aliasInParenthesesProducesTwoNames() {
        assertThat(KanjiKanaUtil.kanji_split("山田（佐藤）"), contains("山田", "佐藤"));
    }

    @Test
    void edgeCasesWithEmptyParts() {
        assertThat(KanjiKanaUtil.kanji_split("ＪＡＰＡＮ＿"), contains("ＪＡＰＡＮ"));
        assertThat(KanjiKanaUtil.kanji_split("＿日本"), contains("", "日本"));
        assertThat(KanjiKanaUtil.kanji_split("日本（"), contains("日本"));
        assertThat(KanjiKanaUtil.kanji_split("日本［東京］"), contains("日本", "東京"));
        assertThat(KanjiKanaUtil.kanji_split("日本［"), contains("日本［"));
        assertThat(KanjiKanaUtil.kanji_split("日本［東京"), contains("日本［東京"));
    }
}
