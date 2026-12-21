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

package jp.go.digital.kanjikana.core.model;

import jp.go.digital.kanjikana.core.engine.AbstEngine;
import jp.go.digital.kanjikana.core.engine.ResultAttr;
import jp.go.digital.kanjikana.core.engine.ResultEngineParts;

import java.util.ArrayList;
import java.util.List;

/**
 * 辞書・AIモデルを使わないテスト用のエンジン・モデルのスタブ集
 */
public final class TestStubs {
    private TestStubs() {
    }

    /** 常に固定の有効性を返すエンジン */
    public static final class StubEngine extends AbstEngine {
        private final boolean valid;

        public StubEngine(boolean valid) {
            this.valid = valid;
        }

        @Override
        public ResultEngineParts check(String kanji_part, String kana_part) {
            return new ResultEngineParts(kanji_part, kana_part);
        }

        @Override
        public boolean isValidEngine() {
            return valid;
        }
    }

    /**
     * 指定した判定(OK/NG)と確率を返すモデル。呼び出された漢字を記録する
     */
    public static final class FixedModel extends AbstModel {
        private final boolean ok;
        private final boolean ai;
        private final double prob;
        /** run(kanji,kana,modelData)で渡された漢字の履歴 */
        public final List<String> calledKanji = new ArrayList<>();

        public FixedModel(boolean ok, boolean ai, double prob, boolean valid) {
            super(new StubEngine(valid));
            this.ok = ok;
            this.ai = ai;
            this.prob = prob;
        }

        /** 辞書モデル(非AI)として振る舞う有効なモデル */
        public static FixedModel dict(boolean ok) {
            return new FixedModel(ok, false, 0.0, true);
        }

        /** AIモデルとして振る舞う有効なモデル */
        public static FixedModel ai(boolean ok, double prob) {
            return new FixedModel(ok, true, prob, true);
        }

        @Override
        public ModelData run(ModelData modelData) throws Exception {
            return run(modelData.getKanji(), modelData.getKana(), modelData);
        }

        @Override
        public ModelData run(String kanji, String kana, ModelData modelData) throws Exception {
            calledKanji.add(kanji);
            return exec(kanji, kana, modelData);
        }

        @Override
        protected ModelData exec(String kanji_item, String kana_item, ModelData modelData) throws Exception {
            modelData.setModel(this);
            modelData.setTopResult(run_sub(kanji_item, kana_item));
            setStatus(modelData);
            return modelData;
        }

        @Override
        protected ResultEngineParts run_sub(String kanji_str, String kana_str) {
            ResultEngineParts.Type type = ok ? ResultEngineParts.Type.OK : ResultEngineParts.Type.NOT_FOUND;
            return new ResultEngineParts(type, kanji_str, kana_str, new ResultAttr(prob, List.of("stub"), null), (AbstEngine) getEngine(), null);
        }

        @Override
        public boolean isAiModel() {
            return ai;
        }
    }
}
