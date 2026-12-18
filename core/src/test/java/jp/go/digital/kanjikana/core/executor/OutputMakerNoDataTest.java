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

package jp.go.digital.kanjikana.core.executor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jp.go.digital.kanjikana.core.engine.ai.generate.SearchResult;
import jp.go.digital.kanjikana.core.model.ModelData;
import jp.go.digital.kanjikana.core.model.ModelStatus;
import jp.go.digital.kanjikana.core.model.TestStubs.FixedModel;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;

/**
 * {@link Output}, {@link OutputMaker} と応答・ステータス列挙のテスト（辞書・モデル不要）
 */
@Tag("nodata")
class OutputMakerNoDataTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static Object status(Output o) {
        return o.result.getAdditionalProperties().get(OutputMaker.ADDITIONAL_KEY_STATUS);
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        Iterator<String> it = node.fieldNames();
        it.forEachRemaining(names::add);
        return names;
    }

    @Test
    void responseValuesAndLookup() {
        assertThat(Response.OK.getVal(), equalTo("OK"));
        assertThat(Response.E001.getVal(), equalTo("kanji not set"));
        assertThat(Response.E002.getVal(), equalTo("kana not set"));
        assertThat(Response.E101.getVal(), equalTo("timeout error"));
        assertThat(Response.getType("internal error"), equalTo(Response.E100));
        assertThat(Response.getType("E100"), nullValue());
    }

    @Test
    void statusMatchThreshold() {
        assertThat(StatusMatch.THRESHOLD, equalTo(50));
        assertThat(StatusMatch.OK.toValue(), equalTo(90));
        assertThat(StatusMatch.NG.toValue(), equalTo(0));
        assertThat(StatusMatch.isOk(new StatusMatch(50)), is(true));
        assertThat(StatusMatch.isOk(new StatusMatch(49)), is(false));
        assertThat(StatusMatch.isOk(StatusMatch.OK), is(true));
        assertThat(StatusMatch.isOk(StatusMatch.NG), is(false));
        assertThat(StatusMatch.isOk(null), is(false));
        assertThat(new StatusMatch(73).toString(), equalTo("73"));
    }

    @Test
    void statusGenAndJudgement() throws Exception {
        assertThat(StatusGen.isOk(StatusGen.OK), is(true));
        assertThat(StatusGen.isOk(StatusGen.NG), is(false));
        assertThat(MAPPER.writeValueAsString(StatusGen.NG), equalTo("\"NG\""));
        assertThat(MAPPER.writeValueAsString(JudgementMatch.OK), equalTo("\"OK\""));
        assertThat(MAPPER.writeValueAsString(new StatusMatch(82)), equalTo("82"));
    }

    @Test
    void outputDefaultsAndJsonOrder() throws Exception {
        Output o = new Output();
        assertThat(o.response, equalTo(Response.OK));
        assertThat(o.version, equalTo("2.0o"));
        o.result.setAdditionalProperty("status", StatusMatch.OK);
        o.result.setAdditionalProperty("notes", "x");
        String json = MAPPER.writeValueAsString(o);
        JsonNode node = MAPPER.readTree(json);
        assertThat(fieldNames(node), contains("response", "result", "version"));
        assertThat(node.get("response").asText(), equalTo("OK"));
        assertThat(node.get("result").get("status").isInt(), is(true));
        assertThat(node.get("result").get("status").asInt(), equalTo(90));
        assertThat(node.get("result").get("notes").asText(), equalTo("x"));
        assertThat(node.get("version").asText(), equalTo("2.0o"));
    }

    @Test
    void outputOmitsNullFieldsAndSerializesErrorCodeByName() throws Exception {
        Output o = new Output();
        o.response = Response.E001;
        o.version = null;
        assertThat(MAPPER.writeValueAsString(o), equalTo("{\"response\":\"E001\",\"result\":{}}"));
    }

    @Test
    void outputAdditionalPropertiesAreFlattened() throws Exception {
        Output o = new Output();
        o.setAdditionalProperty("extra", 1);
        JsonNode node = MAPPER.readTree(MAPPER.writeValueAsString(o));
        assertThat(node.get("extra").asInt(), equalTo(1));
    }

    @Test
    void outputCanBeDeserialized() throws Exception {
        Output o = MAPPER.readValue("{\"response\":\"E002\",\"result\":{\"status\":0},\"version\":\"x\"}", Output.class);
        assertThat(o.response, equalTo(Response.E002));
        assertThat(o.version, equalTo("x"));
        assertThat(o.result.getAdditionalProperties().get("status"), equalTo(0));
    }

    @Test
    void execOkModelData() throws Exception {
        ModelData md = FixedModel.ai(true, 0.8).run(new ModelData("山田", "ヤマダ"));
        Output o = OutputMaker.exec(md);
        assertThat(o.response, equalTo(Response.OK));
        assertThat(status(o), sameInstance(StatusMatch.OK));
        assertThat(o.result.getAdditionalProperties().get(OutputMaker.ADDITIONAL_KEY_NOTES), equalTo(md.getResult()));
    }

    @Test
    void execNgModelData() throws Exception {
        ModelData md = FixedModel.dict(false).run(new ModelData("山田", "ヤマダ"));
        Output o = OutputMaker.exec(md);
        assertThat(o.response, equalTo(Response.OK));
        assertThat(status(o), sameInstance(StatusMatch.NG));
    }

    @Test
    void execErrorStatusesMapToResponseCodes() throws Exception {
        ModelStatus[] statuses = {ModelStatus.E001, ModelStatus.E002, ModelStatus.E100};
        Response[] responses = {Response.E001, Response.E002, Response.E100};
        for (int i = 0; i < statuses.length; i++) {
            ModelData md = new ModelData("山田", null);
            md.setStatus(statuses[i]);
            Output o = OutputMaker.exec(md);
            assertThat(o.response, equalTo(responses[i]));
            assertThat(status(o), sameInstance(StatusMatch.NG));
            assertThat(o.result.getAdditionalProperties().get(OutputMaker.ADDITIONAL_KEY_NOTES), equalTo(""));
        }
    }

    @Test
    void execEnsembleUsesPercentClampedToMax() throws Exception {
        ModelData top = FixedModel.dict(false).run(new ModelData("山田", "ヤマダ"));
        top.addEnsembleResult(FixedModel.ai(true, 1.0).run(new ModelData("山田", "ヤマダ")));
        Output o = OutputMaker.exec(top);
        assertThat(((StatusMatch) status(o)).toValue(), equalTo(90));

        top.addEnsembleResult(FixedModel.ai(true, 0.25).run(new ModelData("山田", "ヤマダ")));
        o = OutputMaker.exec(top); // (1.0+0.25)/2=0.625
        assertThat(((StatusMatch) status(o)).toValue(), equalTo(62));
        assertThat(StatusMatch.isOk((StatusMatch) status(o)), is(true));
    }

    @Test
    void execGenerateEmptyIsNg() throws Exception {
        Output o = OutputMaker.exec(Collections.emptyList(), OutputMaker.GenKey.KANJI);
        assertThat(status(o), equalTo(StatusGen.NG));
        assertThat(o.result.getAdditionalProperties().size(), equalTo(1));
        assertThat(status(OutputMaker.exec(null, OutputMaker.GenKey.KANA)), equalTo(StatusGen.NG));
    }

    @Test
    void execGenerateListsPredictionsAndProbabilities() throws Exception {
        List<SearchResult> res = List.of(new SearchResult("ヤマダ", 0.75), new SearchResult("ヤマタ", 0.2));
        Output o = OutputMaker.exec(res, OutputMaker.GenKey.KANA);
        JsonNode node = MAPPER.readTree(MAPPER.writeValueAsString(o)).get("result");
        assertThat(node.get("status").asText(), equalTo("OK"));
        assertThat(node.get("kana").get(0).asText(), equalTo("ヤマダ"));
        assertThat(node.get("kana").get(1).asText(), equalTo("ヤマタ"));
        assertThat(node.get("probability").get(0).asDouble(), equalTo(0.75));
        assertThat(node.get("probability").get(1).asDouble(), equalTo(0.2));
        assertThat(node.has("kanji"), is(false));

        Output k = OutputMaker.exec(List.of(new SearchResult("山田", 0.5)), OutputMaker.GenKey.KANJI);
        assertThat(k.result.getAdditionalProperties().get("kanji"), equalTo(List.of("山田")));
    }
}
