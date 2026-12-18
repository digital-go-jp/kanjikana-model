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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static jp.go.digital.sample.StubModels.BOS;
import static jp.go.digital.sample.StubModels.CAT;
import static jp.go.digital.sample.StubModels.EOS;
import static jp.go.digital.sample.StubModels.THE;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * GreedySearchの探索ロジックをスタブモデルで検証する（モデルファイル不要）。
 */
@Tag("nodata")
class GreedySearchTest {

    private static final double TOL = 1e-3;

    @TempDir
    Path tempDir;

    @BeforeEach
    void requireEngine() {
        assumeTrue(StubModels.engineAvailable(), StubModels::skipReason);
    }

    /** BOS→the(0.7) → cat(0.8) → EOS(0.9) */
    private static double[][] theCatTable() {
        double[][] t = StubModels.emptyTable();
        t[BOS][THE] = 0.7;
        t[BOS][CAT] = 0.3;
        t[THE][CAT] = 0.8;
        t[THE][EOS] = 0.2;
        t[CAT][EOS] = 0.9;
        t[CAT][THE] = 0.1;
        return t;
    }

    private List<SearchResult> run(double[][] table, int maxLen, String src, StubModels.Recorder rec) throws Exception {
        AiModels models = StubModels.create(tempDir, table, rec);
        GreedySearch search = new GreedySearch(models, new SearchParam(maxLen, 5, 5));
        try {
            return search.run(src);
        } finally {
            search.close();
        }
    }

    @Test
    void picksMostProbableTokenEachStepAndStopsAtEos() throws Exception {
        StubModels.Recorder rec = new StubModels.Recorder();
        List<SearchResult> res = run(theCatTable(), 10, "le chat", rec);

        assertEquals(1, res.size());
        // BOS/EOSは出力から除かれ，単語は空白で連結される
        assertEquals("the cat", res.get(0).getPredict());
        assertEquals(Math.log(0.7) + Math.log(0.8) + Math.log(0.9), res.get(0).getProbability(), TOL);
        // BOS→the, the→cat, cat→EOS の3ステップでEOSに到達し終了する
        assertEquals(3, rec.decoderCalls.get());
    }

    @Test
    void stopsAtMaxLenWithoutEos() throws Exception {
        StubModels.Recorder rec = new StubModels.Recorder();
        List<SearchResult> res = run(theCatTable(), 1, "le chat", rec);

        assertEquals(1, res.size());
        assertEquals("the", res.get(0).getPredict());
        assertEquals(Math.log(0.7), res.get(0).getProbability(), TOL);
        assertEquals(1, rec.decoderCalls.get());
    }

    @Test
    void maxLenZeroYieldsEmptyPredictionWithZeroLogProb() throws Exception {
        StubModels.Recorder rec = new StubModels.Recorder();
        List<SearchResult> res = run(theCatTable(), 0, "le chat", rec);

        assertEquals(1, res.size());
        assertEquals("", res.get(0).getPredict());
        assertEquals(0.0, res.get(0).getProbability());
        assertEquals(0, rec.decoderCalls.get());
    }

    @Test
    void immediateEosYieldsEmptyPrediction() throws Exception {
        double[][] t = StubModels.emptyTable();
        t[BOS][EOS] = 0.95;
        t[BOS][THE] = 0.05;
        List<SearchResult> res = run(t, 10, "le", new StubModels.Recorder());

        assertEquals(1, res.size());
        assertEquals("", res.get(0).getPredict());
        assertEquals(Math.log(0.95), res.get(0).getProbability(), TOL);
    }

    @Test
    void emptySourceReturnsEmptyListWithoutCallingModel() throws Exception {
        StubModels.Recorder rec = new StubModels.Recorder();
        List<SearchResult> res = run(theCatTable(), 10, "", rec);

        assertTrue(res.isEmpty());
        assertEquals(0, rec.decoderCalls.get());
    }

    @Test
    void unknownSourceTokensStillProduceOutput() throws Exception {
        // ソース語彙にない単語はUNKに置き換えられて推論が継続する
        List<SearchResult> res = run(theCatTable(), 10, "inconnu mot", new StubModels.Recorder());

        assertEquals("the cat", res.get(0).getPredict());
    }

    @Test
    void decoderReceivesCausalMaskGrowingEachStep() throws Exception {
        StubModels.Recorder rec = new StubModels.Recorder();
        run(theCatTable(), 10, "le chat", rec);

        assertEquals(3, rec.masks.size());
        assertArrayEquals(new boolean[][]{{false}}, rec.masks.get(0));
        assertArrayEquals(new boolean[][]{{false, true}, {false, false}}, rec.masks.get(1));
        assertArrayEquals(new boolean[][]{
                {false, true, true},
                {false, false, true},
                {false, false, false}}, rec.masks.get(2));
    }
}
