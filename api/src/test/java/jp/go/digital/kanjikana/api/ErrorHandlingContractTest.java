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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CustomErrorController による /error 経由のエラー応答（E404, E500, E100）を固定するテスト。
 * MockMvc はサーブレットコンテナのエラーディスパッチを再現しないため、実サーバをランダムポートで起動し、
 * JDK 標準の HttpClient で呼び出す。
 */
@Tag("nodata")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ErrorHandlingContractTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    @Value("${local.server.port}")
    private int port;

    private HttpResponse<String> send(String method, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(30))
                .method(method, HttpRequest.BodyPublishers.noBody())
                .build();
        return CLIENT.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static String errorBody(String code) {
        return "{\"response\":\"" + code + "\",\"result\":{},\"version\":\"" + ApiContractSupport.VERSION + "\"}";
    }

    private static void assertJson(HttpResponse<String> res) {
        String contentType = res.headers().firstValue("Content-Type").orElse("");
        assertTrue(contentType.startsWith("application/json"), "Content-Type: " + contentType);
    }

    @Test
    void unknownPathReturns404WithE404() throws Exception {
        HttpResponse<String> res = send("GET", "/nonexistent");
        assertEquals(404, res.statusCode());
        assertJson(res);
        assertEquals(errorBody("E404"), res.body());
    }

    @Test
    void unknownNestedPathReturns404WithE404() throws Exception {
        HttpResponse<String> res = send("GET", "/v1/detail");
        assertEquals(404, res.statusCode());
        assertEquals(errorBody("E404"), res.body());
    }

    @Test
    void uncaughtExceptionReturns500WithE500() throws Exception {
        HttpResponse<String> res = send("GET", "/debug");
        assertEquals(500, res.statusCode());
        assertJson(res);
        assertEquals(errorBody("E500"), res.body());
    }

    @Test
    void unsupportedMethodOnMatchEndpointReturns405WithE100() throws Exception {
        HttpResponse<String> res = send("POST", "/detail");
        assertEquals(405, res.statusCode());
        assertJson(res);
        assertEquals(errorBody("E100"), res.body());
    }

    @Test
    void errorPathCalledDirectlyReturnsE100() throws Exception {
        HttpResponse<String> res = send("GET", "/error");
        assertJson(res);
        assertEquals(errorBody("E100"), res.body());
    }
}
