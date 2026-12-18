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

package jp.go.digital.kanjikana.api.generate;

import jp.go.digital.kanjikana.api.ApiContractSupport;
import jp.go.digital.kanjikana.core.engine.ai.generate.SearchResult;
import jp.go.digital.kanjikana.core.executor.Output;
import jp.go.digital.kanjikana.core.executor.OutputMaker;
import jp.go.digital.kanjikana.core.executor.generate.Kana2Kanji;
import jp.go.digital.kanjikana.core.executor.generate.Kanji2Kana;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.matchesPattern;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 生成系コントローラ（/kana, /kanji）の振る舞いを、core の生成クラスをモックして固定するテスト。
 * パラメータの受け渡し（max の既定値 5 を含む）と、候補一覧の JSON 形式を、辞書・モデルなしで検証する。
 */
@Tag("nodata")
@SpringBootTest
@AutoConfigureMockMvc
class GenerateControllersWithMockedGeneratorTest {

    @Autowired
    private MockMvc mvc;

    private static Output candidates(OutputMaker.GenKey key, String... predicts) throws Exception {
        List<SearchResult> res = new ArrayList<>();
        double prob = 0.5;
        for (String p : predicts) {
            res.add(new SearchResult(p, prob));
            prob /= 2;
        }
        return OutputMaker.exec(res, key);
    }

    @Test
    void kanaReturnsCandidatesWithDefaultMax5() throws Exception {
        try (MockedConstruction<Kanji2Kana> mocked = Mockito.mockConstruction(Kanji2Kana.class, (m, ctx) ->
                when(m.exec(anyString(), anyInt())).thenReturn(candidates(OutputMaker.GenKey.KANA, "ヤマダタロウ", "ヤマダタイロウ")))) {
            mvc.perform(get("/kana").param("kanji", "山田　太郎"))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(content().string(matchesPattern(ApiContractSupport.envelope("OK"))))
                    .andExpect(jsonPath("$.result", aMapWithSize(3)))
                    .andExpect(jsonPath("$.result.status").value("OK"))
                    .andExpect(jsonPath("$.result.kana", contains("ヤマダタロウ", "ヤマダタイロウ")))
                    .andExpect(jsonPath("$.result.probability", contains(0.5, 0.25)));
            assertEquals(1, mocked.constructed().size());
            verify(mocked.constructed().get(0)).exec("山田　太郎", 5);
        }
    }

    @Test
    void kanjiReturnsCandidatesWithDefaultMax5() throws Exception {
        try (MockedConstruction<Kana2Kanji> mocked = Mockito.mockConstruction(Kana2Kanji.class, (m, ctx) ->
                when(m.exec(anyString(), anyInt())).thenReturn(candidates(OutputMaker.GenKey.KANJI, "山田太郎", "山田太朗")))) {
            mvc.perform(get("/kanji").param("kana", "ヤマダ　タロウ"))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(content().string(matchesPattern(ApiContractSupport.envelope("OK"))))
                    .andExpect(jsonPath("$.result", aMapWithSize(3)))
                    .andExpect(jsonPath("$.result.status").value("OK"))
                    .andExpect(jsonPath("$.result.kanji", contains("山田太郎", "山田太朗")))
                    .andExpect(jsonPath("$.result.probability", contains(0.5, 0.25)));
            verify(mocked.constructed().get(0)).exec("ヤマダ　タロウ", 5);
        }
    }

    @Test
    void maxParameterIsPassedAsInteger() throws Exception {
        try (MockedConstruction<Kanji2Kana> kana = Mockito.mockConstruction(Kanji2Kana.class, (m, ctx) ->
                when(m.exec(anyString(), anyInt())).thenReturn(candidates(OutputMaker.GenKey.KANA)));
             MockedConstruction<Kana2Kanji> kanji = Mockito.mockConstruction(Kana2Kanji.class, (m, ctx) ->
                     when(m.exec(anyString(), anyInt())).thenReturn(candidates(OutputMaker.GenKey.KANJI)))) {
            mvc.perform(get("/kana").param("kanji", "山田").param("max", "10")).andExpect(status().isOk());
            mvc.perform(get("/kanji").param("kana", "ヤマダ").param("max", "1")).andExpect(status().isOk());
            verify(kana.constructed().get(0)).exec("山田", 10);
            verify(kanji.constructed().get(0)).exec("ヤマダ", 1);
        }
    }

    @Test
    void noCandidatesReturnsStatusNg() throws Exception {
        try (MockedConstruction<Kanji2Kana> mocked = Mockito.mockConstruction(Kanji2Kana.class, (m, ctx) ->
                when(m.exec(anyString(), anyInt())).thenReturn(candidates(OutputMaker.GenKey.KANA)))) {
            mvc.perform(get("/kana").param("kanji", "山田"))
                    .andExpect(status().isOk())
                    .andExpect(content().string("{\"response\":\"OK\",\"result\":{\"status\":\"NG\"},\"version\":\""
                            + ApiContractSupport.VERSION + "\"}"));
        }
    }

    @Test
    void generatorExceptionReturnsE100() throws Exception {
        String e100 = "{\"response\":\"E100\",\"result\":{},\"version\":\"" + ApiContractSupport.VERSION + "\"}";
        try (MockedConstruction<Kanji2Kana> kana = Mockito.mockConstruction(Kanji2Kana.class, (m, ctx) ->
                when(m.exec(anyString(), anyInt())).thenThrow(new IllegalStateException("model not found")));
             MockedConstruction<Kana2Kanji> kanji = Mockito.mockConstruction(Kana2Kanji.class, (m, ctx) ->
                     when(m.exec(anyString(), anyInt())).thenThrow(new IllegalStateException("model not found")))) {
            mvc.perform(get("/kana").param("kanji", "山田"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(e100));
            mvc.perform(get("/kanji").param("kana", "ヤマダ"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(e100));
        }
    }
}
