/*
 * MIT License
 *
 * Copyright (c) 2025 デジタル庁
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
package jp.go.digital.sample;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 値を保持するだけのSearchParamとSearchResultのテスト。
 */
@Tag("nodata")
class SearchValueTest {

    @Test
    void searchParamKeepsConstructorArgumentsInOrder() {
        SearchParam p = new SearchParam(100, 5, 3);

        assertEquals(100, p.getMax_len());
        assertEquals(5, p.getBeam_width());
        assertEquals(3, p.getN_best());
    }

    @Test
    void searchResultKeepsPredictionAndProbability() {
        SearchResult r = new SearchResult("ヤマダ", -0.25);

        assertEquals("ヤマダ", r.getPredict());
        assertEquals(-0.25, r.getProbability());
    }

    @Test
    void searchResultToStringFormat() {
        assertEquals("predict;abc:probability;-1.5", new SearchResult("abc", -1.5).toString());
    }
}
