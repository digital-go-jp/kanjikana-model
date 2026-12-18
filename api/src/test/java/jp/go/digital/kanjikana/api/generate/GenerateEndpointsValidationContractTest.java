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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 生成系エンドポイント（/kana, /kanji）の入力検証の契約テスト。
 * core はモデルをロードする前に入力を検証するため、辞書・モデルの有無に依存しない。
 */
@Tag("nodata")
@SpringBootTest
@AutoConfigureMockMvc
class GenerateEndpointsValidationContractTest {

    @Autowired
    private MockMvc mvc;

    private static String body(String response) {
        return "{\"response\":\"" + response + "\",\"result\":{},\"version\":\"" + ApiContractSupport.VERSION + "\"}";
    }

    @Test
    void kanaWithoutKanjiReturnsE001() throws Exception {
        mvc.perform(get("/kana"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string(body("E001")));
        mvc.perform(get("/kana").param("kanji", "").param("max", "3"))
                .andExpect(status().isOk())
                .andExpect(content().string(body("E001")));
    }

    @Test
    void kanjiWithoutKanaReturnsE002() throws Exception {
        mvc.perform(get("/kanji"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string(body("E002")));
        mvc.perform(get("/kanji").param("kana", "").param("max", "3"))
                .andExpect(status().isOk())
                .andExpect(content().string(body("E002")));
    }

    @ParameterizedTest(name = "{0}?max={3}")
    @CsvSource({
            "/kana,kanji,山田　太郎,0",
            "/kana,kanji,山田　太郎,11",
            "/kana,kanji,山田　太郎,-1",
            "/kanji,kana,ヤマダ　タロウ,0",
            "/kanji,kana,ヤマダ　タロウ,11",
            "/kanji,kana,ヤマダ　タロウ,-1",
    })
    void maxOutOfRangeReturnsE010(String path, String name, String value, String max) throws Exception {
        mvc.perform(get(path).param(name, value).param("max", max))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string(body("E010")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1.5", "99999999999"})
    void nonIntegerMaxReturnsE100(String max) throws Exception {
        mvc.perform(get("/kana").param("kanji", "山田　太郎").param("max", max))
                .andExpect(status().isOk())
                .andExpect(content().string(body("E100")));
        mvc.perform(get("/kanji").param("kana", "ヤマダ　タロウ").param("max", max))
                .andExpect(status().isOk())
                .andExpect(content().string(body("E100")));
    }

    @Test
    void missingNameIsCheckedBeforeMax() throws Exception {
        mvc.perform(get("/kana").param("max", "0"))
                .andExpect(content().string(body("E001")));
        mvc.perform(get("/kanji").param("max", "0"))
                .andExpect(content().string(body("E002")));
    }
}
