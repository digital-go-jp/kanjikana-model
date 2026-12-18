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

package jp.go.digital.kanjikana.core.engine.ai.generate;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 推計の補助クラス（モデルファイル不要）のテスト
 */
@Tag("nodata")
class GenerateSupportTest {

    @Test
    void wordIndexAssignsLineNumbers() throws Exception {
        String vocab = "<pad>\n<s>\n山\n𠮷\nア\n";
        WordIndex wi = new WordIndex(new ByteArrayInputStream(vocab.getBytes(StandardCharsets.UTF_8)));
        assertThat(wi.getWord2Index().size(), equalTo(5));
        assertThat(wi.getWord2Index().get("<pad>"), equalTo(0L));
        assertThat(wi.getWord2Index().get("𠮷"), equalTo(3L));
        assertThat(wi.getIndex2Word().get(4L), equalTo("ア"));
        assertThat(wi.getIndex2Word().get(2L), equalTo("山"));
    }

    @Test
    void searchParamDefaultsFromProperties() throws Exception {
        SearchParam p = new SearchParam();
        assertThat(p.getMax_len(), equalTo(100));
        assertThat(p.getBeam_width(), equalTo(5));
        assertThat(p.getN_best(), equalTo(5));
        assertThat(p.isParallel_enabled(), is(true));
        assertThat(p.getParallelism(), equalTo(0));
    }

    @Test
    void searchParamRejectsNegativeParallelism() throws Exception {
        assertThrows(Exception.class, () -> new SearchParam(10, 3, 2, true, -1));
        SearchParam p = new SearchParam(10, 3, 2, false, 4);
        assertThat(p.getMax_len(), equalTo(10));
        assertThat(p.getBeam_width(), equalTo(3));
        assertThat(p.getN_best(), equalTo(2));
        assertThat(p.isParallel_enabled(), is(false));
        assertThat(p.getParallelism(), equalTo(4));
    }

    @Test
    void searchResultToString() {
        SearchResult r = new SearchResult("ヤマダ", 0.75);
        assertThat(r.getPredict(), equalTo("ヤマダ"));
        assertThat(r.getProbability(), equalTo(0.75));
        assertThat(r.toString(), equalTo("predict:ヤマダ;probability:0.75"));
    }
}
