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

package jp.go.digital.kanjikana.core.engine.ai.classify;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;

/**
 * engine/ai/classify のモデル不要な部分のテスト
 */
@Tag("nodata")
class ClassifyNoDataTest {

    @Test
    void classifyResultThresholdIsHalf() {
        ClassifyResult ok = new ClassifyResult("甲山", "コウヤマ", 0.5f);
        assertThat(ok.isOk(), is(true));
        assertThat(ok.getProbability(), closeTo(0.5, 1e-7));
        assertThat(ok.getKanji(), equalTo("甲山"));
        assertThat(ok.getKana(), equalTo("コウヤマ"));

        assertThat(new ClassifyResult("甲山", "コウヤマ", 0.4999f).isOk(), is(false));
        assertThat(new ClassifyResult("甲山", "コウヤマ", 1.0f).isOk(), is(true));
        assertThat(new ClassifyResult("甲山", "コウヤマ", 0.0f).isOk(), is(false));
    }

    @Test
    void aiClassifyReturnsZeroForBlankKanjiOrKanaWithoutModel() throws Exception {
        // 漢字またはカナが空のときはモデルを呼ばずに確率0を返す
        AiClassify c = new AiClassify(null);
        ClassifyResult r1 = c.run("", "コウヤマ");
        assertThat(r1.getProbability(), closeTo(0.0, 0.0));
        assertThat(r1.isOk(), is(false));
        assertThat(r1.getKana(), equalTo("コウヤマ"));

        ClassifyResult r2 = c.run("甲山", "");
        assertThat(r2.getProbability(), closeTo(0.0, 0.0));
        assertThat(r2.isOk(), is(false));
        assertThat(r2.getKanji(), equalTo("甲山"));

        assertThat(c.run("", "").isOk(), is(false));
    }
}
