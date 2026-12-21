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

import jp.go.digital.kanjikana.core.engine.ai.TestClasspathResource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * engine/ai/generate の推計補助ロジック（DJLモデル不要な部分）のテスト。
 * WordIndex/SearchParam/SearchResult は {@link GenerateSupportTest} で確認済み。
 */
@Tag("nodata")
class GenerateSearchNoDataTest {

    @Test
    void cachesAreSingletonsAndStoreResults() {
        BeamCache b = BeamCache.newInstance();
        assertThat(BeamCache.newInstance(), sameInstance(b));
        String key = "nodata-gbeam-" + System.nanoTime();
        assertThat(b.get(key), nullValue());
        List<SearchResult> v = List.of(new SearchResult("オツ", 0.2));
        b.put(key, v);
        assertThat(b.get(key), sameInstance(v));

        GreedyCache g = GreedyCache.newInstance();
        assertThat(GreedyCache.newInstance(), sameInstance(g));
        String gkey = "nodata-ggreedy-" + System.nanoTime();
        assertThat(g.get(gkey), nullValue());
        g.put(gkey, v);
        assertThat(g.get(gkey), sameInstance(v));
    }

    @Test
    void parametersLoadsJsonValuesAsText() throws Exception {
        try (TestClasspathResource tmp = TestClasspathResource.create(GenerateSearchNoDataTest.class)) {
            String path = tmp.write("params.json", "{\"max_len\": 32, \"name\": \"合成テスト\"}");
            Map<String, String> m = new Parameters().load_param(path);
            assertThat(m.get("max_len"), equalTo("32"));
            assertThat(m.get("name"), equalTo("合成テスト"));
        }
        assertThrows(Exception.class, () -> new Parameters().load_param("/nodata-not-exist/params.json"));
    }

    @Test
    void toIndexWrapsWithBosEosAndMapsUnknownToUnk() {
        Map<String, Long> map = Map.of(GenerateEngine.UNK, 0L, GenerateEngine.BOS, 2L, GenerateEngine.EOS, 3L, "コ", 7L);
        assertThat(AbstSearch.toIndex(List.of("コ", "ウ"), map), contains(2L, 7L, 0L, 3L));
    }

    private static double nodeEval(double logProb, int length, Double alpha) throws Exception {
        Class<?> node = null;
        for (Class<?> c : BeamSearch.class.getDeclaredClasses()) {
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
        assertThat(nodeEval(-1.0, 1, null), closeTo(1.0, 1e-12));
        assertThat(nodeEval(-2.0, 7, null), closeTo(2.0 / Math.pow(2.0, 0.6), 1e-12));
        assertThat(nodeEval(-2.0, 7, 1.0), closeTo(1.0, 1e-12));
    }
}
