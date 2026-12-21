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

package jp.go.digital.kanjikana.core.executor.match.strategy;

import jp.go.digital.kanjikana.core.executor.Output;
import jp.go.digital.kanjikana.core.executor.OutputMaker;
import jp.go.digital.kanjikana.core.executor.Response;
import jp.go.digital.kanjikana.core.executor.StatusMatch;
import jp.go.digital.kanjikana.core.executor.match.KanjiKanaMatch;
import jp.go.digital.kanjikana.core.model.ModelData;
import jp.go.digital.kanjikana.core.model.ModelIF;
import jp.go.digital.kanjikana.core.model.ModelStatus;
import jp.go.digital.kanjikana.core.model.TestStubs.FixedModel;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;

/**
 * {@link StrategyExecutor}, {@link AbstStrategy}, {@link AbstStrategyEnsemble}, {@link KanjiKanaMatch}
 * の処理の流れをスタブモデルで確認するテスト
 */
@Tag("nodata")
class StrategyExecutorStubTest {

    /** 渡された漢字・カナを記録し、指定した漢字でtrueを返すストラテジ */
    static final class RecordingStrategy implements StrategyIF {
        final List<String> calls = new ArrayList<>();
        private final String okKanji;

        RecordingStrategy(String okKanji) {
            this.okKanji = okKanji;
        }

        @Override
        public boolean modelCheck(ModelData modelData, String kanji, String kana) {
            calls.add(kanji + "|" + kana);
            return kanji.equals(okKanji);
        }

        @Override
        public List<ModelIF> getModelList() {
            return List.of();
        }
    }

    /** 簡易モデルのみのストラテジ */
    static final class SimpleStrategy extends AbstStrategy {
        SimpleStrategy(List<ModelIF> models) {
            setReliableModels(models);
        }

        @Override
        public boolean modelCheck(ModelData modelData, String kanji, String kana) throws Exception {
            return simpleModelCheck(modelData, kanji, kana);
        }

        @Override
        public List<ModelIF> getModelList() {
            return models;
        }
    }

    /** アンサンブルのストラテジ */
    static final class EnsembleStrategy extends AbstStrategyEnsemble {
        EnsembleStrategy(List<ModelIF> reliable, List<List<ModelIF>> unreliable) {
            setReliableModels(reliable);
            for (List<ModelIF> u : unreliable) {
                setUnReliableModels(u);
            }
        }

        @Override
        protected boolean isModelOk(ModelData modelData) {
            boolean ok = okcnt / (double) getUnReliableModels().size() >= getEnsembleOkUnderLimit();
            modelData.setStatus(ok ? ModelStatus.OK : ModelStatus.NG);
            return ok;
        }

        @Override
        public List<ModelIF> getModelList() {
            return models;
        }
    }

    @Test
    void runNormalizesAndSplitsKanji() throws Exception {
        RecordingStrategy s = new RecordingStrategy("");
        ModelData md = new StrategyExecutor(s).run("日本［東京］　花子", "にほん　はなこ");
        assertThat(s.calls, contains("日本　花子|ニホン　ハナコ", "東京　花子|ニホン　ハナコ"));
        assertThat(md.getKanji(), equalTo("日本［東京］　花子"));
        assertThat(md.getKana(), equalTo("にほん　はなこ"));
    }

    @Test
    void runStopsAtFirstMatchedName() throws Exception {
        RecordingStrategy s = new RecordingStrategy("日本　花子");
        new StrategyExecutor(s).run("日本［東京］　花子", "ニホン　ハナコ");
        assertThat(s.calls, contains("日本　花子|ニホン　ハナコ"));
    }

    @Test
    void runSkipsEmptySplitNames() throws Exception {
        RecordingStrategy s = new RecordingStrategy("");
        new StrategyExecutor(s).run("＿日本", "ニホン");
        assertThat(s.calls, contains("日本|ニホン"));
    }

    @Test
    void runLineWithInvalidIndexesReturnsErrors() throws Exception {
        RecordingStrategy s = new RecordingStrategy("");
        StrategyExecutor ex = new StrategyExecutor(s);
        assertThat(ex.run("山田,ヤマダ", 2, 1, ",").getStatus(), equalTo(ModelStatus.E001));
        assertThat(ex.run("山田,ヤマダ", -1, 1, ",").getStatus(), equalTo(ModelStatus.E001));
        assertThat(ex.run("山田,ヤマダ", 0, 2, ",").getStatus(), equalTo(ModelStatus.E002));
        assertThat(ex.run("山田,ヤマダ", 0, -1, ",").getStatus(), equalTo(ModelStatus.E002));
        assertThat(s.calls, is(empty()));

        assertThat(ex.exec("山田,ヤマダ", 2, 1, ",").response, equalTo(Response.E001));
        assertThat(ex.exec("山田\tヤマダ", 0, 1, "\t").response, equalTo(Response.OK));
        assertThat(s.calls, contains("山田|ヤマダ"));
    }

    @Test
    void simpleModelCheckStopsAtFirstOkModelAndSkipsInvalidModels() throws Exception {
        FixedModel invalid = new FixedModel(true, false, 0.0, false);
        FixedModel ng = FixedModel.dict(false);
        FixedModel ok = FixedModel.dict(true);
        FixedModel notCalled = FixedModel.dict(true);
        SimpleStrategy s = new SimpleStrategy(List.of(invalid, ng, ok, notCalled));
        assertThat(s.getModelList().size(), equalTo(3));

        ModelData md = new ModelData("山田", "ヤマダ");
        assertThat(s.modelCheck(md, "山田", "ヤマダ"), is(true));
        assertThat(md.isOk(), is(true));
        assertThat(invalid.calledKanji, is(empty()));
        assertThat(ng.calledKanji, contains("山田"));
        assertThat(ok.calledKanji, contains("山田"));
        assertThat(notCalled.calledKanji, is(empty()));
    }

    @Test
    void simpleModelCheckReturnsFalseWhenAllNg() throws Exception {
        SimpleStrategy s = new SimpleStrategy(List.of(FixedModel.dict(false), FixedModel.dict(false)));
        ModelData md = new ModelData("山田", "ヤマダ");
        assertThat(s.modelCheck(md, "山田", "ヤマダ"), is(false));
        assertThat(md.isOk(), is(false));
    }

    @Test
    void ensembleIsSkippedWhenReliableModelMatches() throws Exception {
        FixedModel unreliable = FixedModel.ai(true, 0.8);
        EnsembleStrategy s = new EnsembleStrategy(List.of(FixedModel.dict(true)), List.of(List.of(unreliable)));
        ModelData md = new ModelData("山田", "ヤマダ");
        assertThat(s.modelCheck(md, "山田", "ヤマダ"), is(true));
        assertThat(unreliable.calledKanji, is(empty()));
        assertThat(md.isEnsembleResultEmpty(), is(true));
    }

    @Test
    void ensembleAveragesGroupResults() throws Exception {
        FixedModel g2ng = FixedModel.ai(false, 0.1);
        FixedModel g2ok = FixedModel.ai(true, 0.6);
        EnsembleStrategy s = new EnsembleStrategy(List.of(FixedModel.dict(false)),
                List.of(List.of(FixedModel.ai(true, 0.8)), List.of(g2ng, g2ok), List.of(new FixedModel(true, true, 1.0, false))));
        assertThat(s.getUnReliableModels().size(), equalTo(2));

        ModelData md = new ModelData("山田", "ヤマダ");
        assertThat(s.modelCheck(md, "山田", "ヤマダ"), is(true));
        assertThat(s.okcnt, equalTo(2));
        assertThat(md.getEnsembleResults().size(), equalTo(2));
        assertThat(md.getModelProbability(), closeTo(0.7, 1e-12));
        assertThat(g2ng.calledKanji, contains("山田"));
        assertThat(g2ok.calledKanji, contains("山田"));

        Output o = OutputMaker.exec(md);
        assertThat(((StatusMatch) o.result.getAdditionalProperties().get(OutputMaker.ADDITIONAL_KEY_STATUS)).toValue(), equalTo(70));
    }

    @Test
    void ensembleRetriesGroupFromScratchWhenNg() throws Exception {
        FixedModel g1 = FixedModel.ai(false, 0.2);
        EnsembleStrategy s = new EnsembleStrategy(List.of(FixedModel.dict(false)), List.of(List.of(g1)));
        ModelData md = new ModelData("山田", "ヤマダ");
        assertThat(s.modelCheck(md, "山田", "ヤマダ"), is(false));
        assertThat(s.okcnt, equalTo(0));
        assertThat(g1.calledKanji, contains("山田", "山田"));
        assertThat(md.getModelProbability(), closeTo(0.2, 1e-12));
        assertThat(s.getEnsembleOkUnderLimit(), closeTo(0.5, 1e-12));
    }

    @Test
    void concurrentEnsembleCallsKeepIndependentOkCounts() throws Exception {
        CountDownLatch secondGroupStarted = new CountDownLatch(1);
        CountDownLatch releaseSecondGroup = new CountDownLatch(1);
        AtomicBoolean firstWait = new AtomicBoolean(true);
        ModelIF aOk = new StatusModel(true, null, null, firstWait);
        ModelIF aWait = new StatusModel(false, secondGroupStarted, releaseSecondGroup, firstWait);
        EnsembleStrategy s = new EnsembleStrategy(List.of(),
                List.of(List.of(aOk), List.of(aWait)));

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> a = executor.submit(() ->
                    s.modelCheck(new ModelData("A", "A"), "A", "A"));
            assertThat(secondGroupStarted.await(5, TimeUnit.SECONDS), is(true));

            Future<Boolean> b = executor.submit(() ->
                    s.modelCheck(new ModelData("B", "B"), "B", "B"));
            assertThat(b.get(5, TimeUnit.SECONDS), is(false));
            releaseSecondGroup.countDown();
            assertThat(a.get(5, TimeUnit.SECONDS), is(true));
        } finally {
            releaseSecondGroup.countDown();
            executor.shutdownNow();
        }
    }

    private static final class StatusModel implements ModelIF {
        private final boolean ok;
        private final CountDownLatch started;
        private final CountDownLatch release;
        private final AtomicBoolean firstWait;

        private StatusModel(boolean ok, CountDownLatch started, CountDownLatch release, AtomicBoolean firstWait) {
            this.ok = ok;
            this.started = started;
            this.release = release;
            this.firstWait = firstWait;
        }

        @Override
        public ModelData run(ModelData modelData) {
            return run(modelData.getKanji(), modelData.getKana(), modelData);
        }

        @Override
        public ModelData run(String kanji, String kana, ModelData modelData) {
            if (started != null && firstWait.compareAndSet(true, false)) {
                started.countDown();
                try {
                    if (!release.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to release concurrent model");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted while waiting for concurrent model", e);
                }
            }
            modelData.setStatus(ok && "A".equals(kanji) ? ModelStatus.OK : ModelStatus.NG);
            return modelData;
        }

        @Override
        public boolean isValidModel() {
            return true;
        }

        @Override
        public boolean isAiModel() {
            return false;
        }
    }

    @Test
    void kanjiKanaMatchValidatesInput() throws Exception {
        KanjiKanaMatch m = new KanjiKanaMatch(new RecordingStrategy(""));
        assertThat(m.exec(null, "ヤマダ").response, equalTo(Response.E001));
        assertThat(m.exec("", "ヤマダ").response, equalTo(Response.E001));
        assertThat(m.exec("山田", null).response, equalTo(Response.E002));
        assertThat(m.exec("山田", "").response, equalTo(Response.E002));
    }

    @Test
    void kanjiKanaMatchRunsStrategy() throws Exception {
        KanjiKanaMatch m = new KanjiKanaMatch(new SimpleStrategy(List.of(FixedModel.dict(true))));
        Output o = m.exec("山田", "やまだ");
        assertThat(o.response, equalTo(Response.OK));
        assertThat(o.result.getAdditionalProperties().get(OutputMaker.ADDITIONAL_KEY_STATUS), sameInstance(StatusMatch.OK));

        Output ng = new KanjiKanaMatch(new SimpleStrategy(List.of(FixedModel.dict(false)))).exec("山田", "ヤマダ");
        assertThat(ng.result.getAdditionalProperties().get(OutputMaker.ADDITIONAL_KEY_STATUS), sameInstance(StatusMatch.NG));
    }
}
