/*
 * MIT License
 *
 * Copyright (c) 2025 デジタル庁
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
package jp.go.digital.sample;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * params.jsonを読み込むParametersのテスト。モデルファイルは不要である。
 */
@Tag("nodata")
class ParametersTest {

    @TempDir
    Path tempDir;

    private Path writeJson(String json) throws Exception {
        Path file = tempDir.resolve("params.json");
        Files.writeString(file, json, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    void loadsScalarValuesAsStrings() throws Exception {
        Path file = writeJson("{\"emb_size\": 512, \"nhead\": 8, \"dropout\": 0.1,"
                + " \"name\": \"transformer\", \"share\": true}");

        Map<String, String> params = new Parameters().load_param(file.toString());

        assertEquals(Map.of(
                "emb_size", "512",
                "nhead", "8",
                "dropout", "0.1",
                "name", "transformer",
                "share", "true"), params);
    }

    @Test
    void preservesNonAsciiKeysAndValues() throws Exception {
        Path file = writeJson("{\"漢字\": \"カナ\"}");

        Map<String, String> params = new Parameters().load_param(file.toString());

        assertEquals("カナ", params.get("漢字"));
    }

    @Test
    void emptyObjectYieldsEmptyMap() throws Exception {
        Path file = writeJson("{}");

        assertTrue(new Parameters().load_param(file.toString()).isEmpty());
    }

    @Test
    void invalidJsonThrows() throws Exception {
        Path file = writeJson("{not json");

        assertThrows(Exception.class, () -> new Parameters().load_param(file.toString()));
    }

    @Test
    void missingFileThrows() {
        String missing = tempDir.resolve("missing.json").toString();
        assertThrows(Exception.class, () -> new Parameters().load_param(missing));
    }
}
