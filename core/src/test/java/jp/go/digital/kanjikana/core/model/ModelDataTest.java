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

import jp.go.digital.kanjikana.core.engine.ResultAttr;
import jp.go.digital.kanjikana.core.engine.ResultEngineParts;
import jp.go.digital.kanjikana.core.model.TestStubs.FixedModel;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link ModelData}, {@link ModelStatus}, {@link ResultNoteMaker} のテスト（スタブモデル使用）
 */
@Tag("nodata")
class ModelDataTest {

    private static ResultEngineParts aiPart(String kanji, String kana, double prob) {
        return new ResultEngineParts(ResultEngineParts.Type.OK, kanji, kana, new ResultAttr(prob, null, null), null, null);
    }

    @Test
    void setTopResultRejectsNullOrEmpty() {
        ModelData md = new ModelData("山田", "ヤマダ");
        md.setModel(FixedModel.dict(true));
        assertThrows(IllegalStateException.class, () -> md.setTopResult(null));
        assertThrows(IllegalStateException.class, () -> md.setTopResult(new ResultEngineParts("", "ヤマダ")));
        assertThrows(IllegalStateException.class, () -> md.setTopResult(new ResultEngineParts("山田", "")));
    }

    @Test
    void setTopResultRequiresModel() {
        ModelData md = new ModelData("山田", "ヤマダ");
        assertThrows(IllegalStateException.class, () -> md.setTopResult(new ResultEngineParts("山田", "ヤマダ")));
    }

    @Test
    void initialStateIsNg() {
        ModelData md = new ModelData("山田", "ヤマダ");
        assertThat(md.getStatus(), equalTo(ModelStatus.NG));
        assertThat(md.isOk(), is(false));
        assertThat(md.isEnsembleResultEmpty(), is(true));
        assertThat(md.getTopResult(), nullValue());
        assertThrows(NullPointerException.class, () -> md.setStatus(null));
    }

    @Test
    void probabilityIsProductOfLinkedPartsForAiModel() throws Exception {
        ModelData md = new ModelData("山田太郎", "ヤマダタロウ");
        md.setModel(FixedModel.ai(true, 0.0));
        ResultEngineParts p1 = aiPart("山田", "ヤマダ", 0.8);
        ResultEngineParts p2 = aiPart("太郎", "タロウ", 0.5);
        p1.setNextResult(p2);
        p2.setPrevResult(p1);
        md.setTopResult(p1);
        assertThat(md.getModelProbability(), closeTo(0.4, 1e-12));
        assertThat(p1.getAttr().getProb(), closeTo(0.8, 1e-12));
        assertThat(p2.getAttr().getProb(), closeTo(0.5, 1e-12));
    }

    @Test
    void setProbabilityUsesEnsembleThreshold() throws Exception {
        ModelData ok = new ModelData("山田", "ヤマダ");
        ok.setModel(FixedModel.ai(true, 0.0));
        ok.setTopResult(aiPart("山田", "ヤマダ", 0.5));
        ok.setProbability();
        assertThat(ok.getStatus(), equalTo(ModelStatus.OK));

        ModelData ng = new ModelData("山田", "ヤマダ");
        ng.setModel(FixedModel.ai(true, 0.0));
        ng.setTopResult(aiPart("山田", "ヤマダ", 0.49));
        ng.setProbability();
        assertThat(ng.getStatus(), equalTo(ModelStatus.NG));
    }

    @Test
    void setProbabilityKeepsErrorStatus() throws Exception {
        ModelData md = new ModelData("山田", "ヤマダ");
        md.setModel(FixedModel.ai(true, 0.0));
        md.setTopResult(aiPart("山田", "ヤマダ", 0.9));
        md.setStatus(ModelStatus.E100);
        md.setProbability();
        assertThat(md.getStatus(), equalTo(ModelStatus.E100));
    }

    @Test
    void dictionaryModelOkAndNg() throws Exception {
        ModelData ok = FixedModel.dict(true).run(new ModelData("山田", "ヤマダ"));
        assertThat(ok.isOk(), is(true));
        ModelData ng = FixedModel.dict(false).run(new ModelData("山田", "ヤマダ"));
        assertThat(ng.isOk(), is(false));
        assertThat(ng.getModelProbability(), closeTo(0.0, 1e-12));
    }

    @Test
    void addEnsembleResultAveragesProbabilities() throws Exception {
        ModelData top = new ModelData("山田", "ヤマダ");
        top.addEnsembleResult(FixedModel.ai(true, 0.9).run(new ModelData("山田", "ヤマダ")));
        top.addEnsembleResult(FixedModel.ai(false, 0.0).run(new ModelData("山田", "ヤマダ")));
        assertThat(top.getModelProbability(), closeTo(0.45, 1e-12));
        assertThat(top.getStatus(), equalTo(ModelStatus.NG));

        top.addEnsembleResult(FixedModel.ai(true, 0.3).run(new ModelData("山田", "ヤマダ")));
        assertThat(top.getModelProbability(), closeTo(0.4, 1e-12));

        top.addEnsembleResult(FixedModel.ai(true, 1.0).run(new ModelData("山田", "ヤマダ")));
        assertThat(top.getModelProbability(), closeTo(0.55, 1e-12));
        assertThat(top.getStatus(), equalTo(ModelStatus.OK));
        assertThat(top.getEnsembleResults().size(), equalTo(4));

        top.resetEnsembleResult();
        assertThat(top.isEnsembleResultEmpty(), is(true));
    }

    @Test
    void resultNotesFormat() throws Exception {
        ModelData md = FixedModel.ai(true, 0.7).run(new ModelData("山田", "ヤマダ"));
        assertThat(md.getResult(), equalTo("{true;山田;ヤマダ;StubEngine;;0.7:/stub/;}"));
        assertThat(md.getModel(), equalTo("FixedModel"));
    }

    @Test
    void resultNotesIncludeEnsembleResults() throws Exception {
        ModelData top = FixedModel.dict(false).run(new ModelData("山田", "ヤマダ"));
        top.addEnsembleResult(FixedModel.ai(true, 0.7).run(new ModelData("山田", "ヤマダ")));
        assertThat(top.getResult(), equalTo(
                "{false;山田;ヤマダ;StubEngine;;0.0:/stub/;}"
                        + "[<|FixedModel|{true;山田;ヤマダ;StubEngine;;0.7:/stub/;}>]"));
    }

    @Test
    void copyCreatesIndependentInstance() throws Exception {
        ModelData md = FixedModel.dict(true).run(new ModelData("山田", "ヤマダ"));
        md.addEnsembleResult(FixedModel.ai(true, 0.8).run(new ModelData("山田", "ヤマダ")));
        ModelData cp = md.copy();
        assertThat(cp, not(sameInstance(md)));
        assertThat(cp.getKanji(), equalTo("山田"));
        assertThat(cp.getKana(), equalTo("ヤマダ"));
        assertThat(cp.getStatus(), equalTo(md.getStatus()));
        assertThat(cp.getModelProbability(), closeTo(md.getModelProbability(), 1e-12));
        assertThat(cp.getTopResult(), not(sameInstance(md.getTopResult())));
        assertThat(cp.getResult(), equalTo(md.getResult()));

        cp.resetEnsembleResult();
        cp.resetTopResult();
        assertThat(md.isEnsembleResultEmpty(), is(false));
        assertThat(md.getTopResult(), not(nullValue()));
        assertThat(cp.getTopResult(), nullValue());
    }

    @Test
    void modelStatusLookupAndErrorFlag() {
        assertThat(ModelStatus.getType("ok"), equalTo(ModelStatus.OK));
        assertThat(ModelStatus.getType("kanji_index is not valid value"), equalTo(ModelStatus.E001));
        assertThat(ModelStatus.getType("unknown"), nullValue());
        assertThat(ModelStatus.isError(ModelStatus.OK), is(false));
        assertThat(ModelStatus.isError(ModelStatus.NG), is(false));
        for (ModelStatus s : List.of(ModelStatus.E001, ModelStatus.E002, ModelStatus.E100)) {
            assertThat(ModelStatus.isError(s), is(true));
        }
    }

    @Test
    void resultNoteMakerHandlesNull() throws Exception {
        assertThat(ResultNoteMaker.basename(null), equalTo(""));
        assertThat(ResultNoteMaker.basename(String.class), equalTo("String"));
        assertThat(ResultNoteMaker.getText(null), equalTo(""));
    }
}
