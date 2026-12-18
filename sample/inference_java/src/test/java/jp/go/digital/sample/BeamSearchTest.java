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
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static jp.go.digital.sample.StubModels.BOS;
import static jp.go.digital.sample.StubModels.CAT;
import static jp.go.digital.sample.StubModels.EOS;
import static jp.go.digital.sample.StubModels.THE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * BeamSearchの探索ロジック（候補生成・長さ正規化による順位付け・EOS処理）をスタブモデルで検証する。
 */
@Tag("nodata")
class BeamSearchTest {

    private static final double TOL = 1e-3;
    /** BeamSearchNodeの長さペナルティ ((5+len)/6)^0.6 */
    private static double lp(int len) {
        return Math.pow((5 + len) / 6.0, 0.6);
    }

    @TempDir
    Path tempDir;

    @BeforeEach
    void requireEngine() {
        assumeTrue(StubModels.engineAvailable(), StubModels::skipReason);
    }

    /**
     * BOS→the(0.6)/cat(0.4), the→EOS(0.5)/cat(0.4), cat→EOS(≒1)。
     * 正しいビームサーチ(幅2)の最良は "cat"+EOS（logP=log0.4）で，
     * 1ステップ目で確率の高い "the" を貪欲に選ぶと到達できない。
     */
    private static double[][] trapTable() {
        double[][] t = StubModels.emptyTable();
        t[BOS][THE] = 0.6;
        t[BOS][CAT] = 0.4;
        t[THE][EOS] = 0.5;
        t[THE][CAT] = 0.4;
        t[THE][THE] = 0.1;
        t[CAT][EOS] = 1.0;
        return t;
    }

    private List<SearchResult> run(double[][] table, int maxLen, int beamWidth, int nBest, String src,
                                   StubModels.Recorder rec) throws Exception {
        AiModels models = StubModels.create(tempDir, table, rec);
        BeamSearch search = new BeamSearch(models, new SearchParam(maxLen, beamWidth, nBest));
        try {
            return search.run(src);
        } finally {
            search.close();
        }
    }

    private static List<String> predicts(List<SearchResult> res) {
        return res.stream().map(SearchResult::getPredict).collect(Collectors.toList());
    }

    @Test
    void returnsNBestOrderedByLengthNormalizedScore() throws Exception {
        List<SearchResult> res = run(trapTable(), 10, 2, 2, "le chat", new StubModels.Recorder());

        // 評価値 -logP/lp(len) の昇順: cat+EOS (0.916/1.097=0.835) < the+EOS (1.204/1.097=1.097)
        assertEquals(List.of("cat", "the"), predicts(res));
        assertEquals(Math.log(0.4), res.get(0).getProbability(), TOL);
        assertEquals(Math.log(0.6) + Math.log(0.5), res.get(1).getProbability(), TOL);
        double eval0 = -res.get(0).getProbability() / lp(2);
        double eval1 = -res.get(1).getProbability() / lp(2);
        assertTrue(eval0 <= eval1);
    }

    @Test
    void nBestLimitsNumberOfResults() throws Exception {
        List<SearchResult> res = run(trapTable(), 10, 3, 1, "le chat", new StubModels.Recorder());
        assertEquals(1, res.size());
    }

    @Test
    void finishedHypothesesAreKeptWithoutFurtherExpansion() throws Exception {
        StubModels.Recorder rec = new StubModels.Recorder();
        run(trapTable(), 10, 2, 2, "le chat", rec);

        // step1: BOS 1回, step2: the/cat 2回, step3: 上位2件がともにEOS済みで展開なし→終了
        assertEquals(3, rec.decoderCalls.get());
    }

    @Test
    void maxLenTruncatesHypotheses() throws Exception {
        List<SearchResult> res = run(trapTable(), 1, 2, 2, "le chat", new StubModels.Recorder());

        assertEquals(List.of("the", "cat"), predicts(res));
        assertEquals(Math.log(0.6), res.get(0).getProbability(), TOL);
        assertEquals(Math.log(0.4), res.get(1).getProbability(), TOL);
    }

    @Test
    void maxLenZeroReturnsOnlyBosNodeAsEmptyPrediction() throws Exception {
        StubModels.Recorder rec = new StubModels.Recorder();
        List<SearchResult> res = run(trapTable(), 0, 2, 2, "le chat", rec);

        assertEquals(1, res.size());
        assertEquals("", res.get(0).getPredict());
        assertEquals(0.0, res.get(0).getProbability());
        assertEquals(0, rec.decoderCalls.get());
    }

    @Test
    void emptySourceReturnsEmptyList() throws Exception {
        StubModels.Recorder rec = new StubModels.Recorder();
        assertTrue(run(trapTable(), 10, 2, 2, "", rec).isEmpty());
        assertEquals(0, rec.decoderCalls.get());
    }

    @Test
    void explicitArgumentOverloadsOverrideSearchParam() throws Exception {
        AiModels models = StubModels.create(tempDir, trapTable(), new StubModels.Recorder());
        BeamSearch search = new BeamSearch(models, new SearchParam(10, 5, 5));
        try {
            assertEquals(1, search.run(2, 1, "le chat").size());
            assertEquals(List.of("the", "cat"), predicts(search.run(1, 2, 2, "le chat")));
        } finally {
            search.close();
        }
    }

    @Test
    void singleTokenOutputsHaveNoSeparators() throws Exception {
        double[][] t = StubModels.emptyTable();
        t[BOS][THE] = 0.9;
        t[BOS][CAT] = 0.1;
        t[THE][EOS] = 1.0;
        t[CAT][EOS] = 1.0;
        List<SearchResult> res = run(t, 10, 2, 2, "le", new StubModels.Recorder());

        assertEquals(List.of("the", "cat"), predicts(res));
    }

    @Test
    @Disabled("bug: BeamSearch.run(BeamSearch.java:186付近)で次ステップに残す候補数がbeam_widthではなくn_bestで"
            + "切り詰められるため，n_best<beam_widthのとき実質的にビーム幅がn_bestになり，"
            + "1ステップ目で確率の低い枝から始まる最良仮説を取りこぼす。修正後に有効化する")
    void beamIsNotCutToNBest() throws Exception {
        // beam_width=2, n_best=1: 正しくは幅2で探索して最良の "cat"(logP=log0.4) を返すべき
        // 現状は1ステップ目で "the" のみが残り "the"(logP=log0.3) を返す
        List<SearchResult> res = run(trapTable(), 10, 2, 1, "le chat", new StubModels.Recorder());

        assertEquals(List.of("cat"), predicts(res));
        assertEquals(Math.log(0.4), res.get(0).getProbability(), TOL);
    }

    @Test
    void currentBehaviorWithNBestSmallerThanBeamWidth() throws Exception {
        // 上記不具合の現状挙動を固定する（修正時はこのテストを削除し，beamIsNotCutToNBestを有効化する）
        List<SearchResult> res = run(trapTable(), 10, 2, 1, "le chat", new StubModels.Recorder());

        assertEquals(List.of("the"), predicts(res));
        assertEquals(Math.log(0.6) + Math.log(0.5), res.get(0).getProbability(), TOL);
    }

    @Test
    @Disabled("bug(疑い): GreedySearchは出力単語を空白で連結するが，BeamSearchは区切りなしで連結するため，"
            + "同じモデルでも複数語の出力が \"thecat\" となり探索方式で結果表記が食い違う。仕様確認後に有効化する")
    void multiWordOutputIsSpaceSeparatedLikeGreedy() throws Exception {
        double[][] t = StubModels.emptyTable();
        t[BOS][THE] = 0.9;
        t[BOS][CAT] = 0.1;
        t[THE][CAT] = 0.9;
        t[THE][EOS] = 0.1;
        t[CAT][EOS] = 1.0;
        List<SearchResult> res = run(t, 10, 2, 1, "le chat", new StubModels.Recorder());

        assertEquals("the cat", res.get(0).getPredict());
    }
}
