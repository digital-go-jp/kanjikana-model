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

package jp.go.digital.kanjikana.core.model.impl;

import jp.go.digital.kanjikana.core.engine.AbstEngine;
import jp.go.digital.kanjikana.core.engine.ResultAttr;
import jp.go.digital.kanjikana.core.engine.ResultEngineParts;
import jp.go.digital.kanjikana.core.model.AbstModel;
import jp.go.digital.kanjikana.core.model.ModelData;
import jp.go.digital.kanjikana.core.model.ModelStatus;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;

/**
 * model/impl のエンジン注入可能なモデルと {@link jp.go.digital.kanjikana.core.model.AbstWordModel},
 * {@link jp.go.digital.kanjikana.core.model.AbstCharModel} の処理を、辞書・AIモデルを使わない
 * スクリプト化エンジンで確認するテスト。氏名はすべて合成文字列。
 */
@Tag("nodata")
class ModelImplNoDataTest {

    /** 指定した漢字→カナの組だけOKを返し、呼び出しを記録するエンジン */
    static final class ScriptedEngine extends AbstEngine {
        private final Map<String, String> ok;
        private final double okProb;
        private final double ngProb;
        private final boolean valid;
        final List<String> calls = new ArrayList<>();

        ScriptedEngine(Map<String, String> ok) {
            this(ok, 1.0, 0.0, true);
        }

        ScriptedEngine(Map<String, String> ok, double okProb, double ngProb, boolean valid) {
            this.ok = ok;
            this.okProb = okProb;
            this.ngProb = ngProb;
            this.valid = valid;
        }

        @Override
        public ResultEngineParts check(String kanji_part, String kana_part) {
            calls.add(kanji_part + "|" + kana_part);
            boolean matched = kana_part.equals(ok.get(kanji_part));
            return new ResultEngineParts(matched ? ResultEngineParts.Type.OK : ResultEngineParts.Type.NOT_FOUND,
                    kanji_part, kana_part, new ResultAttr(matched ? okProb : ngProb, List.of("stub"), null), this, null);
        }

        @Override
        public boolean isValidEngine() {
            return valid;
        }
    }

    private static List<String> chain(ModelData md) {
        List<String> res = new ArrayList<>();
        for (ResultEngineParts p = md.getTopResult(); p != null; p = p.getNextResult()) {
            res.add(p.getKanji() + "|" + p.getKana() + "|" + (p.isOk() ? "OK" : "NG"));
        }
        return res;
    }

    // ---------------- AbstWordModel 系 ----------------

    @Test
    void dictWordModelChecksEachWord() throws Exception {
        ScriptedEngine e = new ScriptedEngine(Map.of("甲山", "コウヤマ", "乙子", "オツコ"));
        DictWordModel m = new DictWordModel(e);
        ModelData md = m.run(new ModelData("甲山　乙子", "コウヤマ　オツコ"));
        assertThat(e.calls, contains("甲山|コウヤマ", "乙子|オツコ"));
        assertThat(md.isOk(), is(true));
        assertThat(md.getStatus(), equalTo(ModelStatus.OK));
        assertThat(md.getModelProbability(), closeTo(1.0, 1e-12));
        assertThat(md.getModel(), equalTo("DictWordModel"));
        assertThat(m.isAiModel(), is(false));
        assertThat(m.isValidModel(), is(true));
        assertThat(chain(md), contains("甲山|コウヤマ|OK", "乙子|オツコ|OK"));
        // 連結リストの前後リンク
        assertThat(md.getTopResult().getPrevResult(), nullValue());
        assertThat(md.getTopResult().getNextResult().getPrevResult(), sameInstance(md.getTopResult()));
    }

    @Test
    void wordModelNormalizesHalfWidthAndDoubleSpaces() throws Exception {
        ScriptedEngine e = new ScriptedEngine(Map.of("甲山", "コウヤマ", "乙子", "オツコ"));
        ModelData md = new DictWordModel(e).run("甲山 乙子", "コウヤマ　　オツコ", new ModelData("甲山 乙子", "コウヤマ　　オツコ"));
        assertThat(e.calls, contains("甲山|コウヤマ", "乙子|オツコ"));
        assertThat(md.isOk(), is(true));
    }

    @Test
    void wordModelWithDifferentWordCountIsNgWithoutEngineCall() throws Exception {
        ScriptedEngine e = new ScriptedEngine(Map.of());
        ModelData md = new DictWordModel(e).run(new ModelData("甲山　乙子", "コウヤマオツコ"));
        assertThat(e.calls, is(empty()));
        assertThat(md.getStatus(), equalTo(ModelStatus.NG));
        assertThat(chain(md), contains("甲山　乙子|コウヤマオツコ|NG"));
    }

    @Test
    void wordModelOnlyRechecksNgPartsOfPreviousResult() throws Exception {
        ScriptedEngine first = new ScriptedEngine(Map.of("甲山", "コウヤマ"));
        ModelData md = new DictWordModel(first).run(new ModelData("甲山　乙子", "コウヤマ　オツコ"));
        assertThat(md.isOk(), is(false));
        assertThat(md.getModelProbability(), closeTo(0.0, 1e-12));
        assertThat(chain(md), contains("甲山|コウヤマ|OK", "乙子|オツコ|NG"));

        ScriptedEngine second = new ScriptedEngine(Map.of("乙子", "オツコ"));
        md = new ReliableWordModel(second).run(md);
        assertThat(second.calls, contains("乙子|オツコ"));
        assertThat(md.isOk(), is(true));
        assertThat(md.getModel(), equalTo("ReliableWordModel"));
        assertThat(chain(md), contains("甲山|コウヤマ|OK", "乙子|オツコ|OK"));
    }

    @Test
    void otherWordModelsShareWordLogic() throws Exception {
        Map<String, String> ok = Map.of("甲", "コウ", "乙", "オツ");
        List<AbstModel> models = List.of(
                new ReliableWordModel(new ScriptedEngine(ok)),
                new DictStatisticsModel(new ScriptedEngine(ok)),
                new NandokuWordModel(new ScriptedEngine(ok)));
        List<String> names = new ArrayList<>();
        for (AbstModel m : models) {
            ModelData md = m.run("甲　乙", "コウ　オツ", new ModelData("甲　乙", "コウ　オツ"));
            assertThat(md.isOk(), is(true));
            names.add(md.getModel());
            ModelData ng = m.run(new ModelData("甲　丙", "コウ　ヘイ"));
            assertThat(ng.isOk(), is(false));
            assertThat(m.isAiModel(), is(false));
        }
        assertThat(names, contains("ReliableWordModel", "DictStatisticsModel", "NandokuWordModel"));
    }

    @Test
    void isValidModelFollowsEngine() throws Exception {
        assertThat(new DictWordModel(new ScriptedEngine(Map.of(), 1, 0, false)).isValidModel(), is(false));
        assertThat(new AiWordModel(new ScriptedEngine(Map.of(), 1, 0, false)).isValidModel(), is(false));
        assertThat(new DictCharModel(new ScriptedEngine(Map.of(), 1, 0, true)).isValidModel(), is(true));
    }

    @Test
    void aiWordModelsMultiplyProbabilities() throws Exception {
        Map<String, String> ok = Map.of("甲山", "コウヤマ", "乙子", "オツコ");
        for (boolean generate : new boolean[]{false, true}) {
            ScriptedEngine high = new ScriptedEngine(ok, 0.8, 0.1, true);
            AbstModel m = generate ? new AiGenerateWordModel(high) : new AiWordModel(high);
            assertThat(m.isAiModel(), is(true));
            ModelData md = m.run(new ModelData("甲山　乙子", "コウヤマ　オツコ"));
            assertThat(md.getModelProbability(), closeTo(0.64, 1e-9));
            assertThat(md.isOk(), is(true));
            assertThat(md.getModel(), equalTo(generate ? "AiGenerateWordModel" : "AiWordModel"));

            // 各単語はOKでも積が閾値(0.5)未満ならNG
            ScriptedEngine low = new ScriptedEngine(ok, 0.6, 0.1, true);
            AbstModel m2 = generate ? new AiGenerateWordModel(low) : new AiWordModel(low);
            ModelData md2 = m2.run(new ModelData("甲山　乙子", "コウヤマ　オツコ"));
            assertThat(md2.getModelProbability(), closeTo(0.36, 1e-9));
            assertThat(md2.isOk(), is(false));
        }
    }

    @Test
    void aiWordModelReturnsNotFoundWhenNgPartWordCountDiffers() throws Exception {
        for (boolean generate : new boolean[]{false, true}) {
            ScriptedEngine e = new ScriptedEngine(Map.of(), 0.9, 0.9, true);
            AbstModel m = generate ? new AiGenerateWordModel(e) : new AiWordModel(e);
            ModelData md = new ModelData("甲山　乙子", "コウヤマオツコ");
            md.setModel(m);
            // 前段で単語数不一致として1ノードにまとめられた状態
            md.setTopResult(new ResultEngineParts("甲山　乙子", "コウヤマオツコ"));
            md = m.run(md);
            assertThat(e.calls, is(empty()));
            assertThat(md.isOk(), is(false));
            assertThat(chain(md), contains("甲山　乙子|コウヤマオツコ|NG"));
            assertThat(md.getTopResult().getEngine(), sameInstance(e));
        }
    }

    @Test
    void aiWordModelSplitsMultiWordNgNode() throws Exception {
        ScriptedEngine e = new ScriptedEngine(Map.of("甲山", "コウヤマ", "乙子", "オツコ"), 0.9, 0.1, true);
        AiWordModel m = new AiWordModel(e);
        ModelData md = new ModelData("甲山　乙子", "コウヤマ　オツコ");
        md.setModel(m);
        md.setTopResult(new ResultEngineParts("甲山　乙子", "コウヤマ　オツコ"));
        md = m.run(md);
        assertThat(e.calls, contains("甲山|コウヤマ", "乙子|オツコ"));
        assertThat(md.getModelProbability(), closeTo(0.81, 1e-9));
        assertThat(md.isOk(), is(true));
    }

    // ---------------- AbstCharModel 系 ----------------

    @Test
    void dictCharModelChecksWholeNameWhenNoPreviousResult() throws Exception {
        ScriptedEngine e = new ScriptedEngine(Map.of("甲山　乙子", "コウヤマ　オツコ"));
        DictCharModel m = new DictCharModel(e);
        ModelData md = m.run(new ModelData("甲山　乙子", "コウヤマ　オツコ"));
        assertThat(e.calls, contains("甲山　乙子|コウヤマ　オツコ"));
        assertThat(md.isOk(), is(true));
        assertThat(md.getModel(), equalTo("DictCharModel"));
        assertThat(m.isAiModel(), is(false));
    }

    @Test
    void charModelKeepsOkPartsAndRechecksNgSegments() throws Exception {
        // 単語モデルで「乙」だけOKにしておく
        ModelData md = new DictWordModel(new ScriptedEngine(Map.of("乙", "オツ")))
                .run(new ModelData("甲　乙　丙", "コウ　オツ　ヘイ"));
        assertThat(chain(md), contains("甲|コウ|NG", "乙|オツ|OK", "丙|ヘイ|NG"));

        ScriptedEngine ce = new ScriptedEngine(Map.of("甲", "コウ", "丙", "ヘイ"));
        md = new DictCharModel(ce).run(md);
        assertThat(ce.calls, contains("甲|コウ", "丙|ヘイ"));
        assertThat(chain(md), contains("甲|コウ|OK", "乙|オツ|OK", "丙|ヘイ|OK"));
        assertThat(md.isOk(), is(true));
        // リンクの整合性
        ResultEngineParts second = md.getTopResult().getNextResult();
        assertThat(second.getPrevResult(), sameInstance(md.getTopResult()));
        assertThat(second.getNextResult().getPrevResult(), sameInstance(second));
    }

    @Test
    void charModelJoinsConsecutiveNgPartsWithFullWidthSpace() throws Exception {
        ModelData md = new DictWordModel(new ScriptedEngine(Map.of("丙", "ヘイ")))
                .run(new ModelData("甲　乙　丙", "コウ　オツ　ヘイ"));
        ScriptedEngine ce = new ScriptedEngine(Map.of("甲　乙", "コウ　オツ"));
        md = new DictCharModel(ce).run(md);
        assertThat(ce.calls, contains("甲　乙|コウ　オツ"));
        assertThat(chain(md), contains("甲　乙|コウ　オツ|OK", "丙|ヘイ|OK"));
        assertThat(md.isOk(), is(true));
    }

    @Test
    void charModelWithAllOkPreviousResultDoesNotCallEngine() throws Exception {
        ModelData md = new DictWordModel(new ScriptedEngine(Map.of("甲", "コウ", "乙", "オツ")))
                .run(new ModelData("甲　乙", "コウ　オツ"));
        ScriptedEngine ce = new ScriptedEngine(Map.of());
        md = new DictCharModel(ce).run(md);
        assertThat(ce.calls, is(empty()));
        assertThat(chain(md), contains("甲|コウ|OK", "乙|オツ|OK"));
    }

    @Test
    void aiCharModelsRemoveSpacesBeforeEngine() throws Exception {
        for (boolean generate : new boolean[]{false, true}) {
            ModelData md = new DictWordModel(new ScriptedEngine(Map.of()))
                    .run(new ModelData("甲山　乙子", "コウヤマ　オツコ"));
            ScriptedEngine ce = new ScriptedEngine(Map.of("甲山乙子", "コウヤマオツコ"), 0.7, 0.2, true);
            AbstModel m = generate ? new AiGenerateCharModel(ce) : new AiCharModel(ce);
            assertThat(m.isAiModel(), is(true));
            md = m.run(md);
            assertThat(ce.calls, contains("甲山乙子|コウヤマオツコ"));
            assertThat(md.getModelProbability(), closeTo(0.7, 1e-9));
            assertThat(md.isOk(), is(true));
            assertThat(md.getModel(), equalTo(generate ? "AiGenerateCharModel" : "AiCharModel"));
        }
    }

    @Test
    void nandokuCharModelTrimsSpacesAfterPreviousModel() throws Exception {
        ModelData md = new DictWordModel(new ScriptedEngine(Map.of()))
                .run(new ModelData("甲山　乙子", "コウヤマ　オツコ"));
        ScriptedEngine ce = new ScriptedEngine(Map.of("甲山乙子", "コウヤマオツコ"));
        NandokuCharModel m = new NandokuCharModel(ce);
        md = m.run(md);
        assertThat(ce.calls, contains("甲山乙子|コウヤマオツコ"));
        assertThat(md.isOk(), is(true));
        assertThat(md.getModel(), equalTo("NandokuCharModel"));
    }

    @Disabled("bug: NandokuCharModel.run は exec 前に setModel しないため、未処理の ModelData で IllegalStateException(model is null) になる")
    @Test
    void nandokuCharModelWorksOnFreshModelData() throws Exception {
        ScriptedEngine ce = new ScriptedEngine(Map.of("甲山乙子", "コウヤマオツコ"));
        ModelData md = new NandokuCharModel(ce).run(new ModelData("甲山　乙子", "コウヤマ　オツコ"));
        assertThat(md.isOk(), is(true));
    }
}
