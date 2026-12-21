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

package jp.go.digital.kanjikana.core.executor.match.strategy.impl;

import jp.go.digital.kanjikana.core.executor.match.strategy.AbstStrategy;
import jp.go.digital.kanjikana.core.executor.match.strategy.StrategyIF;
import jp.go.digital.kanjikana.core.model.ModelData;
import jp.go.digital.kanjikana.core.model.ModelIF;
import jp.go.digital.kanjikana.core.model.ModelStatus;
import jp.go.digital.kanjikana.core.model.TestStubs.FixedModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;

/**
 * strategy/impl のストラテジ構成と判定ロジックを、辞書・AIモデルを読み込まずに確認するテスト。
 * <p>
 * 各ストラテジの getModelList() は辞書・AIモデルを即時ロードするモデルを生成するため直接呼ばない。
 * 代わりに各ストラテジのシングルトン(static sb)をスタブに差し替え、アンサンブル系ストラテジの
 * 構成(どのストラテジのモデルをどの順で組み込むか)と isModelOk の判定を確認する。
 * 差し替えたシングルトンは各テスト後に元へ戻す。
 */
@Tag("nodata")
class StrategyImplNoDataTest {

    /** 固定のモデルリストを返し、getModelList の呼び出し回数を記録するストラテジ */
    static final class ListStrategy implements StrategyIF {
        private final List<ModelIF> list;
        int called = 0;

        ListStrategy(ModelIF... models) {
            this.list = List.of(models);
        }

        @Override
        public boolean modelCheck(ModelData modelData, String kanji, String kana) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ModelIF> getModelList() {
            called++;
            return list;
        }
    }

    /** StrategyBasic のモデル生成部分だけ差し替えたサブクラス */
    static final class StubBasic extends StrategyBasic {
        private static List<ModelIF> next;

        private StubBasic() throws Exception {
            super();
        }

        static StubBasic of(ModelIF... models) throws Exception {
            next = List.of(models);
            return new StubBasic();
        }

        @Override
        public List<ModelIF> getModelList() {
            return next;
        }
    }

    private static final List<Class<?>> SINGLETONS = List.of(
            StrategyBasic.class, StrategyOnlyDict.class, StrategyOnlyStatistics.class, StrategyOnlyAi.class,
            StrategyOnlyAiClassify.class, StrategyOnlyAiGenerate.class, StrategyEnsemble.class,
            StrategyClassifyEnsemble.class, StrategyGenerateEnsemble.class, StrategyUnReliable.class);

    private final Map<Class<?>, Object> saved = new LinkedHashMap<>();

    private static Field sbField(Class<?> cls) throws Exception {
        Field f = cls.getDeclaredField("sb");
        f.setAccessible(true);
        return f;
    }

    private static void setSingleton(Class<?> cls, StrategyIF s) throws Exception {
        sbField(cls).set(null, s);
    }

    @BeforeEach
    void saveSingletons() throws Exception {
        for (Class<?> c : SINGLETONS) {
            saved.put(c, sbField(c).get(null));
            sbField(c).set(null, null);
        }
    }

    @AfterEach
    void restoreSingletons() throws Exception {
        for (Map.Entry<Class<?>, Object> e : saved.entrySet()) {
            sbField(e.getKey()).set(null, e.getValue());
        }
    }

    @SuppressWarnings("unchecked")
    private static List<ModelIF> reliable(StrategyIF s) throws Exception {
        Field f = AbstStrategy.class.getDeclaredField("models");
        f.setAccessible(true);
        return (List<ModelIF>) f.get(s);
    }

    @SuppressWarnings("unchecked")
    private static List<List<ModelIF>> unreliable(StrategyIF s) throws Exception {
        Field f = AbstStrategy.class.getDeclaredField("UnReliableModels");
        f.setAccessible(true);
        return (List<List<ModelIF>>) f.get(s);
    }

    private static int okcnt(StrategyIF s) throws Exception {
        Field f = s.getClass().getSuperclass().getDeclaredField("okcnt");
        f.setAccessible(true);
        return f.getInt(s);
    }

    // ---------------- StrategyBasic ----------------

    @Test
    void basicUsesValidModelsInOrderAndStopsAtFirstOk() throws Exception {
        FixedModel invalid = new FixedModel(true, false, 0.0, false);
        FixedModel ng = FixedModel.dict(false);
        FixedModel ok = FixedModel.dict(true);
        FixedModel after = FixedModel.dict(true);
        StubBasic s = StubBasic.of(invalid, ng, ok, after);
        assertThat(reliable(s), contains(ng, ok, after));

        ModelData md = new ModelData("甲山　乙子", "コウヤマ　オツコ");
        assertThat(s.modelCheck(md, "甲山　乙子", "コウヤマ　オツコ"), is(true));
        assertThat(md.getModel(), equalTo("FixedModel"));
        assertThat(invalid.calledKanji, is(empty()));
        assertThat(ng.calledKanji, contains("甲山　乙子"));
        assertThat(after.calledKanji, is(empty()));
    }

    @Test
    void basicReturnsFalseWhenAllNg() throws Exception {
        StubBasic s = StubBasic.of(FixedModel.dict(false), FixedModel.dict(false));
        ModelData md = new ModelData("甲山", "コウヤマ");
        assertThat(s.modelCheck(md, "甲山", "コウヤマ"), is(false));
        assertThat(md.getStatus(), equalTo(ModelStatus.NG));
    }

    @Test
    void basicNewInstanceReturnsCachedSingleton() throws Exception {
        StrategyIF stub = new ListStrategy();
        setSingleton(StrategyBasic.class, stub);
        assertThat(StrategyBasic.newInstance(), sameInstance(stub));
        assertThat(StrategyBasic.newInstance(), sameInstance(stub));
    }

    // ---------------- StrategyEnsemble ----------------

    @Test
    void ensembleComposesBasicDictStatisticsAndAi() throws Exception {
        FixedModel r = FixedModel.dict(false);
        FixedModel d1 = FixedModel.dict(false);
        FixedModel d2 = FixedModel.dict(true);
        FixedModel st = FixedModel.dict(false);
        FixedModel ai = FixedModel.ai(true, 0.8);
        ListStrategy classify = new ListStrategy(FixedModel.ai(true, 1.0));
        ListStrategy generate = new ListStrategy(FixedModel.ai(true, 1.0));
        setSingleton(StrategyBasic.class, new ListStrategy(r));
        setSingleton(StrategyOnlyDict.class, new ListStrategy(d1, d2));
        setSingleton(StrategyOnlyStatistics.class, new ListStrategy(st));
        setSingleton(StrategyOnlyAi.class, new ListStrategy(ai));
        setSingleton(StrategyOnlyAiClassify.class, classify);
        setSingleton(StrategyOnlyAiGenerate.class, generate);

        StrategyIF s = StrategyEnsemble.newInstance();
        assertThat(StrategyEnsemble.newInstance(), sameInstance(s));
        assertThat(s.getModelList(), is(empty()));
        assertThat(reliable(s), contains(r));
        assertThat(unreliable(s), contains(List.of(d1, d2), List.of(st), List.of(ai)));
        assertThat(classify.called, equalTo(0));
        assertThat(generate.called, equalTo(0));

        // 1.0(辞書) / 0.0(統計) / 0.8(AI) の平均 0.6 >= 0.5 なのでOK
        ModelData md = new ModelData("甲山", "コウヤマ");
        assertThat(s.modelCheck(md, "甲山", "コウヤマ"), is(true));
        assertThat(md.getStatus(), equalTo(ModelStatus.OK));
        assertThat(md.getModelProbability(), closeTo(0.6, 1e-12));
        assertThat(md.getEnsembleResults().size(), equalTo(3));
        assertThat(okcnt(s), equalTo(2));
    }

    @Test
    void ensembleIsNgWhenAverageBelowLimit() throws Exception {
        setSingleton(StrategyBasic.class, new ListStrategy(FixedModel.dict(false)));
        setSingleton(StrategyOnlyDict.class, new ListStrategy(FixedModel.dict(true)));
        setSingleton(StrategyOnlyStatistics.class, new ListStrategy(FixedModel.dict(false)));
        setSingleton(StrategyOnlyAi.class, new ListStrategy(FixedModel.ai(false, 0.4)));

        StrategyIF s = StrategyEnsemble.newInstance();
        ModelData md = new ModelData("甲山", "コウヤマ");
        // (1.0 + 0.0 + 0.4) / 3 < 0.5
        assertThat(s.modelCheck(md, "甲山", "コウヤマ"), is(false));
        assertThat(md.getStatus(), equalTo(ModelStatus.NG));
    }

    @Test
    void ensembleReturnsTrueByReliableModelWithoutEnsemble() throws Exception {
        FixedModel d = FixedModel.dict(true);
        setSingleton(StrategyBasic.class, new ListStrategy(FixedModel.dict(true)));
        setSingleton(StrategyOnlyDict.class, new ListStrategy(d));
        setSingleton(StrategyOnlyStatistics.class, new ListStrategy(FixedModel.dict(true)));
        setSingleton(StrategyOnlyAi.class, new ListStrategy(FixedModel.ai(true, 0.9)));

        ModelData md = new ModelData("甲山", "コウヤマ");
        assertThat(StrategyEnsemble.newInstance().modelCheck(md, "甲山", "コウヤマ"), is(true));
        assertThat(md.isEnsembleResultEmpty(), is(true));
        assertThat(d.calledKanji, is(empty()));
    }

    // ---------------- StrategyClassifyEnsemble ----------------

    @Test
    void classifyEnsembleUsesClassifyInsteadOfGenerativeAi() throws Exception {
        FixedModel r = FixedModel.dict(false);
        FixedModel d = FixedModel.dict(false);
        FixedModel st = FixedModel.dict(false);
        FixedModel c = FixedModel.ai(true, 0.9);
        ListStrategy onlyAi = new ListStrategy(FixedModel.ai(true, 1.0));
        setSingleton(StrategyBasic.class, new ListStrategy(r));
        setSingleton(StrategyOnlyDict.class, new ListStrategy(d));
        setSingleton(StrategyOnlyStatistics.class, new ListStrategy(st));
        setSingleton(StrategyOnlyAi.class, onlyAi);
        setSingleton(StrategyOnlyAiClassify.class, new ListStrategy(c));

        StrategyIF s = StrategyClassifyEnsemble.newInstance();
        assertThat(StrategyClassifyEnsemble.newInstance(), sameInstance(s));
        assertThat(s.getModelList(), is(empty()));
        assertThat(reliable(s), contains(r));
        assertThat(unreliable(s), contains(List.of(d), List.of(st), List.of(c)));
        assertThat(onlyAi.called, equalTo(0));

        // (0 + 0 + 0.9) / 3 = 0.3 < 0.5
        ModelData md = new ModelData("甲山", "コウヤマ");
        assertThat(s.modelCheck(md, "甲山", "コウヤマ"), is(false));
        assertThat(okcnt(s), equalTo(1));
    }

    @Test
    void classifyEnsembleOkByAverageStatus() throws Exception {
        setSingleton(StrategyBasic.class, new ListStrategy(FixedModel.dict(false)));
        setSingleton(StrategyOnlyDict.class, new ListStrategy(FixedModel.dict(true)));
        setSingleton(StrategyOnlyStatistics.class, new ListStrategy(FixedModel.dict(false)));
        setSingleton(StrategyOnlyAiClassify.class, new ListStrategy(FixedModel.ai(true, 0.5)));
        ModelData md = new ModelData("甲山", "コウヤマ");
        // (1 + 0 + 0.5) / 3 = 0.5 >= 0.5
        assertThat(StrategyClassifyEnsemble.newInstance().modelCheck(md, "甲山", "コウヤマ"), is(true));
        assertThat(md.getStatus(), equalTo(ModelStatus.OK));
    }

    // ---------------- StrategyGenerateEnsemble ----------------

    @Test
    void generateEnsembleComposesAndJudgesByOkCount() throws Exception {
        FixedModel r = FixedModel.dict(false);
        FixedModel d = FixedModel.ai(false, 0.5);
        FixedModel st = FixedModel.ai(false, 0.5);
        FixedModel g = FixedModel.dict(false);
        ListStrategy onlyAi = new ListStrategy(FixedModel.ai(true, 1.0));
        setSingleton(StrategyBasic.class, new ListStrategy(r));
        setSingleton(StrategyOnlyDict.class, new ListStrategy(d));
        setSingleton(StrategyOnlyStatistics.class, new ListStrategy(st));
        setSingleton(StrategyOnlyAi.class, onlyAi);
        setSingleton(StrategyOnlyAiGenerate.class, new ListStrategy(g));

        StrategyIF s = StrategyGenerateEnsemble.newInstance();
        assertThat(StrategyGenerateEnsemble.newInstance(), sameInstance(s));
        assertThat(s.getModelList(), is(empty()));
        assertThat(reliable(s), contains(r));
        assertThat(unreliable(s), contains(List.of(d), List.of(st), List.of(g)));
        assertThat(onlyAi.called, equalTo(0));

        // 確率平均は (0.5+0.5+0)/3 < 0.5 で一旦NGになるが、OK数 2/3 >= 0.5 なのでOKに上書きされる
        ModelData md = new ModelData("甲山", "コウヤマ");
        assertThat(s.modelCheck(md, "甲山", "コウヤマ"), is(true));
        assertThat(okcnt(s), equalTo(2));
        assertThat(md.getModelProbability(), closeTo(1.0 / 3.0, 1e-12));
        assertThat(md.getStatus(), equalTo(ModelStatus.OK));
    }

    @Test
    void generateEnsembleNgWhenOkCountBelowLimit() throws Exception {
        setSingleton(StrategyBasic.class, new ListStrategy(FixedModel.dict(false)));
        setSingleton(StrategyOnlyDict.class, new ListStrategy(FixedModel.dict(true)));
        setSingleton(StrategyOnlyStatistics.class, new ListStrategy(FixedModel.dict(false)));
        setSingleton(StrategyOnlyAiGenerate.class, new ListStrategy(FixedModel.dict(false)));
        ModelData md = new ModelData("甲山", "コウヤマ");
        assertThat(StrategyGenerateEnsemble.newInstance().modelCheck(md, "甲山", "コウヤマ"), is(false));
        assertThat(md.getStatus(), equalTo(ModelStatus.NG));
    }

    @Test
    void generateEnsembleDropsGroupsWithoutValidModels() throws Exception {
        setSingleton(StrategyBasic.class, new ListStrategy(FixedModel.dict(false)));
        setSingleton(StrategyOnlyDict.class, new ListStrategy(FixedModel.dict(true)));
        setSingleton(StrategyOnlyStatistics.class, new ListStrategy(new FixedModel(true, false, 0.0, false)));
        setSingleton(StrategyOnlyAiGenerate.class, new ListStrategy(FixedModel.dict(false)));
        StrategyIF s = StrategyGenerateEnsemble.newInstance();
        assertThat(unreliable(s).size(), equalTo(2));
        // OK数 1/2 = 0.5 >= 0.5
        ModelData md = new ModelData("甲山", "コウヤマ");
        assertThat(s.modelCheck(md, "甲山", "コウヤマ"), is(true));
        assertThat(md.getStatus(), equalTo(ModelStatus.OK));
    }

    // ---------------- StrategyUnReliable ----------------

    @Test
    void unReliableHasNoReliableModelsAndSkipsSimpleCheck() throws Exception {
        ListStrategy basic = new ListStrategy(FixedModel.dict(true));
        FixedModel d = FixedModel.dict(true);
        FixedModel st = FixedModel.dict(false);
        FixedModel g = FixedModel.ai(true, 0.9);
        setSingleton(StrategyBasic.class, basic);
        setSingleton(StrategyOnlyDict.class, new ListStrategy(d));
        setSingleton(StrategyOnlyStatistics.class, new ListStrategy(st));
        setSingleton(StrategyOnlyAiGenerate.class, new ListStrategy(g));

        StrategyIF s = StrategyUnReliable.newInstance();
        assertThat(StrategyUnReliable.newInstance(), sameInstance(s));
        assertThat(basic.called, equalTo(0));
        assertThat(s.getModelList(), is(empty()));
        assertThat(reliable(s), is(empty()));
        assertThat(unreliable(s), contains(List.of(d), List.of(st), List.of(g)));
        assertThat(((AbstStrategy) s).simpleModelCheck(new ModelData("甲山", "コウヤマ"), "甲山", "コウヤマ"), is(false));

        ModelData md = new ModelData("甲山", "コウヤマ");
        assertThat(s.modelCheck(md, "甲山", "コウヤマ"), is(true));
        assertThat(okcnt(s), equalTo(2));
        assertThat(md.getStatus(), equalTo(ModelStatus.OK));
    }

    @Test
    void unReliableNgWhenMajorityNg() throws Exception {
        setSingleton(StrategyOnlyDict.class, new ListStrategy(FixedModel.dict(false)));
        setSingleton(StrategyOnlyStatistics.class, new ListStrategy(FixedModel.dict(false)));
        setSingleton(StrategyOnlyAiGenerate.class, new ListStrategy(FixedModel.ai(true, 0.9)));
        ModelData md = new ModelData("甲山", "コウヤマ");
        assertThat(StrategyUnReliable.newInstance().modelCheck(md, "甲山", "コウヤマ"), is(false));
    }
}
