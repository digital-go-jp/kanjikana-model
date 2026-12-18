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

package jp.go.digital.kanjikana.core.executor;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.arrayContaining;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link Params} の入力行の分割のテスト
 */
@Tag("nodata")
class ParamsTest {

    @Test
    void csvSeparatorAndIndexes() throws Exception {
        Params p = new Params("id,kanji,kana", 1, 2, Params.Separator.CSV, List.of("0,山田,ヤマダ"));
        assertThat(p.getSep(), equalTo(","));
        assertThat(p.getSeparator(), equalTo(Params.Separator.CSV));
        assertThat(p.getSource_idx(), equalTo(1));
        assertThat(p.getTarget_idx(), equalTo(2));
        assertThat(p.hasHeader(), is(true));
        assertThat(p.getHeader(), equalTo("id,kanji,kana"));
        assertThat(p.getLines().size(), equalTo(1));
        assertThat(p.getKanjiKana("0,山田,ヤマダ"), arrayContaining("山田", "ヤマダ"));
        assertThat(p.getKanji("0,山田,ヤマダ"), equalTo("山田"));
        assertThat(p.getKana("0,山田,ヤマダ"), equalTo("ヤマダ"));
    }

    @Test
    void tsvSeparatorKeepsCommas() throws Exception {
        Params p = new Params(null, 0, 1, Params.Separator.TSV, List.of());
        assertThat(p.getSep(), equalTo("\t"));
        assertThat(p.hasHeader(), is(false));
        assertThat(p.getKanjiKana("山田,x\tヤマダ"), arrayContaining("山田,x", "ヤマダ"));
    }

    @Test
    void emptyHeaderMeansNoHeader() throws Exception {
        assertThat(new Params("", 0, 1, Params.Separator.CSV, List.of()).hasHeader(), is(false));
    }

    @Test
    void nullLinesAreRejected() {
        assertThrows(Exception.class, () -> new Params(null, 0, 1, Params.Separator.CSV, null));
    }

    @Test
    void trailingEmptyFieldsAreDropped() throws Exception {
        Params p = new Params(null, 1, 2, Params.Separator.CSV, List.of());
        assertThat(p.getKanjiKana("0,山田,ヤマダ,,"), arrayContaining("山田", "ヤマダ"));
        Exception e = assertThrows(Exception.class, () -> p.getKana("0,山田,,"));
        assertThat(e.getMessage(), equalTo("kana_index is not valid value,kana_idx;2,items.len;2,items;0"));
    }

    @Test
    void outOfRangeIndexesThrow() throws Exception {
        Params p = new Params(null, 5, 1, Params.Separator.CSV, List.of());
        Exception e = assertThrows(Exception.class, () -> p.getKanjiKana("山田,ヤマダ"));
        assertThat(e.getMessage(), startsWith("kanji_index is not valid value"));
        assertThrows(Exception.class, () -> p.getKanji("山田,ヤマダ"));
        assertThat(p.getKana("山田,ヤマダ"), equalTo("ヤマダ"));
    }
}
