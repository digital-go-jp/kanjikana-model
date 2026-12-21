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

package jp.go.digital.kanjikana.api;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 辞書・モデルに依存しないエンドポイント（/version, /health, /）のHTTP契約を固定するテスト。
 */
@Tag("nodata")
@SpringBootTest
@AutoConfigureMockMvc
class SystemEndpointsContractTest {

    /** /health の date。SimpleDateFormat("yyyy-MM-dd ??:mm:ss.SSS z") の出力形式 */
    private static final String HEALTH_DATE_REGEX = "\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3} \\S+";

    @Autowired
    private MockMvc mvc;

    @Test
    void versionReturnsExactJsonBody() throws Exception {
        mvc.perform(get("/version"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string(
                        "{\"response\":\"OK\",\"result\":{\"status\":\"OK\"},\"version\":\"" + ApiContractSupport.VERSION + "\"}"));
    }

    @Test
    void versionIgnoresUnknownQueryParameters() throws Exception {
        mvc.perform(get("/version").param("key", "dummy"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response").value("OK"))
                .andExpect(jsonPath("$.result.status").value("OK"));
    }

    @Test
    void healthReturnsStatusAndServerDate() throws Exception {
        mvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string(matchesPattern(ApiContractSupport.envelope("OK"))))
                .andExpect(jsonPath("$.response").value("OK"))
                .andExpect(jsonPath("$.version").value(ApiContractSupport.VERSION))
                .andExpect(jsonPath("$.result", aMapWithSize(2)))
                .andExpect(jsonPath("$.result.status").value("OK"))
                .andExpect(jsonPath("$.result.date", matchesPattern(HEALTH_DATE_REGEX)));
    }

    @Test
    void healthUses24HourClock() {
        java.util.TimeZone original = java.util.TimeZone.getDefault();
        java.time.ZonedDateTime utc = java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC);
        int utcMinutes = utc.getHour() * 60 + utc.getMinute();
        int offsetMinutes = Math.floorMod(18 * 60 + 30 - utcMinutes + 720, 1440) - 720;
        try {
            java.util.TimeZone.setDefault(new java.util.SimpleTimeZone(offsetMinutes * 60_000, "test"));
            jp.go.digital.kanjikana.core.executor.Output output =
                    (jp.go.digital.kanjikana.core.executor.Output) new HealthController().health();
            String date = (String) output.result.getAdditionalProperties().get("date");
            org.junit.jupiter.api.Assertions.assertEquals("18", date.substring(11, 13));
        } finally {
            java.util.TimeZone.setDefault(original);
        }
    }

    @Test
    void rootReturnsEmptyTextBody() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string(""));
    }
}
