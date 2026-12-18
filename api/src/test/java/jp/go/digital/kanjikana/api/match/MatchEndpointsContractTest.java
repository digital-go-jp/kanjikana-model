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

package jp.go.digital.kanjikana.api.match;

import com.jayway.jsonpath.JsonPath;
import jp.go.digital.kanjikana.api.ApiContractSupport;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 判定系エンドポイント（/simple, /detail, /ai）のHTTP契約テスト。
 * 業務結果は辞書・モデルの有無で変わるため、データ非依存の外形を常に検証し、
 * データ依存の期待値は Assumptions で分岐する。
 */
@Tag("nodata")
@SpringBootTest
@AutoConfigureMockMvc
class MatchEndpointsContractTest {

    @Autowired
    private MockMvc mvc;

    @ParameterizedTest
    @ValueSource(strings = {"/simple", "/detail", "/ai"})
    void responseEnvelopeIsStable(String path) throws Exception {
        MvcResult result = mvc.perform(get(path).param("kanji", "山田　太郎").param("kana", "ヤマダ　タロウ"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string(matchesPattern(ApiContractSupport.envelope("OK|E\\d{3}"))))
                .andExpect(jsonPath("$.version").value(ApiContractSupport.VERSION))
                .andReturn();

        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        if ("OK".equals(JsonPath.read(body, "$.response"))) {
            Map<String, Object> res = JsonPath.read(body, "$.result");
            assertEquals(1, res.size(), "debug未指定時は result.status のみ: " + body);
            assertThat(res.get("status"), instanceOf(Integer.class));
            assertThat((Integer) res.get("status"), allOf(greaterThanOrEqualTo(0), lessThanOrEqualTo(90)));
        } else {
            assertEquals(Map.of(), JsonPath.read(body, "$.result"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/simple", "/detail", "/ai"})
    void returnsE100WithEmptyResultWhenModelsAreUnavailable(String path) throws Exception {
        assumeFalse(ApiContractSupport.matchModelsAvailable(path), "辞書・モデルが配置されている環境では対象外");
        mvc.perform(get(path).param("kanji", "山田　太郎").param("kana", "ヤマダ　タロウ"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response").value("E100"))
                .andExpect(jsonPath("$.result", aMapWithSize(0)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/simple", "/detail", "/ai"})
    void missingKanjiReturnsE001(String path) throws Exception {
        assumeTrue(ApiContractSupport.matchModelsAvailable(path), "辞書・モデル未配置のため入力検証まで到達しない");
        mvc.perform(get(path).param("kana", "ヤマダ　タロウ"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response").value("E001"));
        mvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response").value("E001"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/simple", "/detail", "/ai"})
    void missingKanaReturnsE002(String path) throws Exception {
        assumeTrue(ApiContractSupport.matchModelsAvailable(path), "辞書・モデル未配置のため入力検証まで到達しない");
        mvc.perform(get(path).param("kanji", "山田　太郎"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response").value("E002"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/simple", "/detail", "/ai"})
    void debugParameterKeepsNotes(String path) throws Exception {
        assumeTrue(ApiContractSupport.matchModelsAvailable(path), "辞書・モデル未配置のため判定結果が得られない");
        MvcResult result = mvc.perform(get(path).param("kanji", "山田　太郎").param("kana", "ヤマダ　タロウ").param("debug", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response").value("OK"))
                .andReturn();
        Map<String, Object> res = JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.result");
        assertThat(res.get("notes"), instanceOf(String.class));
        assertFalse(res.containsKey("probability"));
    }
}
