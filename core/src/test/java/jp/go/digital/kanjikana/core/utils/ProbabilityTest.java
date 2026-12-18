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

import jp.go.digital.kanjikana.core.engine.AbstEngine;
import jp.go.digital.kanjikana.core.engine.ResultAttr;
import jp.go.digital.kanjikana.core.engine.ResultEngineParts;
import jp.go.digital.kanjikana.core.model.AbstModel;
import jp.go.digital.kanjikana.core.model.ModelData;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link Probability} の確率計算のテスト
 */
@Tag("nodata")
class ProbabilityTest {

    /** テスト用のエンジン */
    static final class StubEngine extends AbstEngine {
        @Override
        public ResultEngineParts check(String kanji_part, String kana_part) {
            return null;
        }

        @Override
        public boolean isValidEngine() {
            return true;
        }
    }

    /** テスト用のモデル */
    static final class StubModel extends AbstModel {
        private final boolean ai;

        StubModel(boolean ai) {
            super(new StubEngine());
            this.ai = ai;
        }

        @Override
        public ModelData run(ModelData modelData) {
            return modelData;
        }

        @Override
        public ModelData run(String kanji, String kana, ModelData modelData) {
            return modelData;
        }

        @Override
        protected ModelData exec(String kanji_item, String kana_item, ModelData modelData) {
            return modelData;
        }

        @Override
        protected ResultEngineParts run_sub(String kanji_str, String kana_str) {
            return null;
        }

        @Override
        public boolean isAiModel() {
            return ai;
        }
    }

    @Test
    void staticParametersFollowProperties() {
        assertThat(Probability.maxProb, closeTo(0.9, 1e-12));
        assertThat(Probability.minProb, closeTo(0.0, 1e-12));
        assertThat(Probability.model_default_min_prob, closeTo(0.0, 1e-12));
    }

    @Test
    void meanOfReturnsDefaultForNullOrEmpty() {
        assertThat(Probability.meanOf(null), closeTo(0.0, 1e-12));
        assertThat(Probability.meanOf(Collections.emptyList()), closeTo(0.0, 1e-12));
    }

    @Test
    void meanOfAveragesPositiveValues() {
        assertThat(Probability.meanOf(Arrays.asList(0.2, 0.4, 0.9)), closeTo(0.5, 1e-12));
    }

    @Test
    void meanOfRejectsNonPositiveValues() {
        assertThrows(IllegalArgumentException.class, () -> Probability.meanOf(Arrays.asList(0.5, 0.0)));
        assertThrows(IllegalArgumentException.class, () -> Probability.meanOf(Arrays.asList(-0.1)));
    }

    @Test
    void modifyProbIntClampsToPercentRange() {
        assertThat(Probability.modifyProb(95), equalTo(90));
        assertThat(Probability.modifyProb(90), equalTo(90));
        assertThat(Probability.modifyProb(42), equalTo(42));
        assertThat(Probability.modifyProb(0), equalTo(0));
        assertThat(Probability.modifyProb(-5), equalTo(0));
    }

    @Test
    void modifyProbDoubleClampsToRange() {
        assertThat(Probability.modifyProb(1.0), closeTo(0.9, 1e-12));
        assertThat(Probability.modifyProb(0.42), closeTo(0.42, 1e-12));
        assertThat(Probability.modifyProb(-0.1), closeTo(0.0, 1e-12));
    }

    @Test
    void dictionaryModelNgPartIsZero() {
        ResultEngineParts ng = new ResultEngineParts(ResultEngineParts.Type.NOT_FOUND, "山田", "ヤマダ", new ResultAttr(), new StubEngine(), null);
        assertThat(Probability.getModelProbability(new StubModel(false), ng), closeTo(0.0, 1e-12));
    }

    @Test
    void dictionaryModelOkPartIsAtLeastMax() {
        ResultEngineParts ok = new ResultEngineParts(ResultEngineParts.Type.OK, "山田", "ヤマダ", new ResultAttr(), new StubEngine(), null);
        assertThat(Probability.getModelProbability(new StubModel(false), ok), greaterThanOrEqualTo(Probability.maxProb));
    }

    @Test
    void dictionaryModelWithoutEngineIsZero() {
        ResultEngineParts ok = new ResultEngineParts(ResultEngineParts.Type.OK, "山田", "ヤマダ", new ResultAttr(), null, null);
        assertThat(Probability.getModelProbability(new StubModel(false), ok), closeTo(0.0, 1e-12));
    }

    @Test
    void aiModelUsesProbabilityOfAttr() {
        ResultEngineParts part = new ResultEngineParts(ResultEngineParts.Type.OK, "山田", "ヤマダ", new ResultAttr(0.73, null, null), new StubEngine(), null);
        assertThat(Probability.getModelProbability(new StubModel(true), part), closeTo(0.73, 1e-12));
    }
}
