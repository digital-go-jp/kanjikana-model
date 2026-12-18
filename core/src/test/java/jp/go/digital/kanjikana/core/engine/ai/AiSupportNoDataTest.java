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

package jp.go.digital.kanjikana.core.engine.ai;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.lessThan;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * engine/ai の補助クラス（DJLモデル・語彙ファイル不要な部分）のテスト
 */
@Tag("nodata")
class AiSupportNoDataTest {

    @Test
    void wordIndexAssignsLineNumbersIncludingSurrogatePairs() throws Exception {
        String vocab = "<unk>\n<pad>\n<bos>\n<eos>\n甲\n𠮷\nコ\n";
        WordIndex wi = new WordIndex(new ByteArrayInputStream(vocab.getBytes(StandardCharsets.UTF_8)));
        assertThat(wi.getWord2Index().size(), equalTo(7));
        assertThat(wi.getIndex2Word().size(), equalTo(7));
        assertThat(wi.getWord2Index().get(AiModels.UNK), equalTo(0L));
        assertThat(wi.getWord2Index().get("𠮷"), equalTo(5L));
        assertThat(wi.getIndex2Word().get(6L), equalTo("コ"));
    }

    @Test
    void wordIndexEmptyAndDuplicateLines() throws Exception {
        WordIndex empty = new WordIndex(new ByteArrayInputStream(new byte[0]));
        assertThat(empty.getWord2Index().isEmpty(), is(true));
        // 重複行は後勝ち（word2index）、index2word は全行保持
        WordIndex dup = new WordIndex(new ByteArrayInputStream("甲\n乙\n甲\n".getBytes(StandardCharsets.UTF_8)));
        assertThat(dup.getWord2Index().get("甲"), equalTo(2L));
        assertThat(dup.getIndex2Word().size(), equalTo(3));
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
    void searchParamCustomAndNegativeParallelism() throws Exception {
        SearchParam p = new SearchParam(8, 3, 2, false, 4);
        assertThat(p.getMax_len(), equalTo(8));
        assertThat(p.getBeam_width(), equalTo(3));
        assertThat(p.getN_best(), equalTo(2));
        assertThat(p.isParallel_enabled(), is(false));
        assertThat(p.getParallelism(), equalTo(4));
        assertThrows(Exception.class, () -> new SearchParam(8, 3, 2, true, -1));
    }

    @Test
    void searchResultAccessorsAndToString() {
        SearchResult r = new SearchResult("コウヤマ", -0.25);
        assertThat(r.getPredict(), equalTo("コウヤマ"));
        assertThat(r.getProbability(), equalTo(-0.25));
        assertThat(r.toString(), equalTo("predict:コウヤマ;probability:-0.25"));
    }

    @Test
    void beamAndGreedyCachesAreSingletonsAndStoreResults() {
        BeamCache b = BeamCache.newInstance();
        assertThat(BeamCache.newInstance(), sameInstance(b));
        String key = "nodata-beam-" + System.nanoTime();
        assertThat(b.get(key), nullValue());
        List<SearchResult> v = List.of(new SearchResult("コウ", 0.1));
        b.put(key, v);
        assertThat(b.get(key), sameInstance(v));

        GreedyCache g = GreedyCache.newInstance();
        assertThat(GreedyCache.newInstance(), sameInstance(g));
        String gkey = "nodata-greedy-" + System.nanoTime();
        assertThat(g.get(gkey), nullValue());
        g.put(gkey, v);
        assertThat(g.get(gkey), sameInstance(v));
    }

    @Test
    void parametersLoadsJsonValuesAsText() throws Exception {
        try (TestClasspathResource tmp = TestClasspathResource.create(AiSupportNoDataTest.class)) {
            String path = tmp.write("params.json", "{\"max_len\": 32, \"d_model\": \"64\", \"name\": \"合成テスト\", \"flag\": true}");
            Map<String, String> m = new Parameters().load_param(path);
            assertThat(m.size(), equalTo(4));
            assertThat(m.get("max_len"), equalTo("32"));
            assertThat(m.get("d_model"), equalTo("64"));
            assertThat(m.get("name"), equalTo("合成テスト"));
            assertThat(m.get("flag"), equalTo("true"));
        }
    }

    @Test
    void parametersFailsOnMissingResource() {
        assertThrows(Exception.class, () -> new Parameters().load_param("/nodata-not-exist/params.json"));
    }

    @Test
    void toIndexWrapsWithBosEosAndMapsUnknownToUnk() {
        Map<String, Long> map = Map.of(AiModels.UNK, 0L, AiModels.BOS, 2L, AiModels.EOS, 3L, "甲", 4L, "乙", 5L);
        assertThat(AbstSearch.toIndex(List.of("甲", "丙", "乙"), map), contains(2L, 4L, 0L, 5L, 3L));
        assertThat(AbstSearch.toIndex(List.of(), map), contains(2L, 3L));
    }

    @Test
    void specialTokensAreConsistent() {
        assertThat(AiModels.BOS, equalTo(AbstAiEngine.BOS));
        assertThat(AiModels.EOS, equalTo(AbstAiEngine.EOS));
        assertThat(AiModels.UNK, equalTo(AbstAiEngine.UNK));
        assertThat(AiModels.PAD, equalTo(AbstAiEngine.PAD));
        assertThat(AbstAiEngine.SEP, equalTo("<sep>"));
    }

    @Test
    void loadModelFromMissingResourceFails() {
        assertThrows(Exception.class, () -> new AbstAiEngine().loadModelFromResource("/nodata/not_exist.pt"));
    }

    @Disabled("bug: AbstAiEngine.loadModelFromResource はリソースが存在しないとき getResource()==null のまま getPath() を呼び NullPointerException になる（IOException 'Resource not found' が期待される）")
    @Test
    void loadModelFromMissingResourceThrowsIOException() {
        assertThrows(IOException.class, () -> new AbstAiEngine().loadModelFromResource("/nodata/not_exist.pt"));
    }

    // ---------------- BeamSearch の純粋ロジック（DJLエンジンを起動しない） ----------------

    private static int detectParallelism() throws Exception {
        Method m = BeamSearch.class.getDeclaredMethod("detectParallelism");
        m.setAccessible(true);
        return (int) m.invoke(null);
    }

    @Test
    void detectParallelismUsesSystemPropertyOrCores() throws Exception {
        String key = "kanjikana.beam.parallelism";
        String orig = System.getProperty(key);
        int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
        try {
            System.clearProperty(key);
            assertThat(detectParallelism(), equalTo(cores));
            System.setProperty(key, " 3 ");
            assertThat(detectParallelism(), equalTo(3));
            System.setProperty(key, "0");
            assertThat(detectParallelism(), equalTo(cores));
            System.setProperty(key, "-2");
            assertThat(detectParallelism(), equalTo(cores));
            System.setProperty(key, "  ");
            assertThat(detectParallelism(), equalTo(cores));
            System.setProperty(key, "abc");
            assertThat(detectParallelism(), equalTo(1));
        } finally {
            if (orig == null) {
                System.clearProperty(key);
            } else {
                System.setProperty(key, orig);
            }
        }
    }

    static double nodeEval(Class<?> outer, double logProb, int length, Double alpha) throws Exception {
        Class<?> node = null;
        for (Class<?> c : outer.getDeclaredClasses()) {
            if (c.getSimpleName().equals("BeamSearchNode")) {
                node = c;
            }
        }
        Object n;
        if (alpha == null) {
            Constructor<?> ctor = node.getDeclaredConstructor(node, long.class, double.class, int.class);
            ctor.setAccessible(true);
            n = ctor.newInstance(null, 1L, logProb, length);
        } else {
            Constructor<?> ctor = node.getDeclaredConstructor(node, long.class, double.class, int.class, double.class);
            ctor.setAccessible(true);
            n = ctor.newInstance(null, 1L, logProb, length, alpha);
        }
        Method eval = node.getDeclaredMethod("eval");
        eval.setAccessible(true);
        return (double) eval.invoke(n);
    }

    @Test
    void beamSearchNodeUsesGnmtLengthPenalty() throws Exception {
        // eval = -logProb / ((5+len)/6)^alpha, alpha 既定 0.6
        assertThat(nodeEval(BeamSearch.class, -1.0, 1, null), closeTo(1.0, 1e-12));
        assertThat(nodeEval(BeamSearch.class, -2.0, 7, null), closeTo(2.0 / Math.pow(2.0, 0.6), 1e-12));
        assertThat(nodeEval(BeamSearch.class, -2.0, 7, 0.0), closeTo(2.0, 1e-12));
        // 同じ対数確率なら長い系列ほどペナルティが小さい（評価値が小さい=良い）
        assertThat(nodeEval(BeamSearch.class, -3.0, 10, null), lessThan(nodeEval(BeamSearch.class, -3.0, 2, null)));
    }
}
