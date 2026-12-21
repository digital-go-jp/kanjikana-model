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

import java.io.FileNotFoundException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 語彙ファイルを読み込むWordIndexのテスト。モデルファイルは不要である。
 */
@Tag("nodata")
class WordIndexTest {

    @TempDir
    Path tempDir;

    private Path writeVocab(List<String> lines) throws Exception {
        Path file = tempDir.resolve("vocab.txt");
        Files.write(file, lines, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    void assignsLineNumbersAsIndexesInBothDirections() throws Exception {
        Path file = writeVocab(List.of(AiModels.UNK, AiModels.PAD, AiModels.BOS, AiModels.EOS, "a", "b"));

        WordIndex index = new WordIndex(file.toString());

        Map<String, Long> w2i = index.getWord2Index();
        Map<Long, String> i2w = index.getIndex2Word();
        assertEquals(6, w2i.size());
        assertEquals(6, i2w.size());
        assertEquals(0L, w2i.get(AiModels.UNK));
        assertEquals(1L, w2i.get(AiModels.PAD));
        assertEquals(2L, w2i.get(AiModels.BOS));
        assertEquals(3L, w2i.get(AiModels.EOS));
        assertEquals(5L, w2i.get("b"));
        for (Map.Entry<String, Long> e : w2i.entrySet()) {
            assertEquals(e.getKey(), i2w.get(e.getValue()));
        }
    }

    @Test
    void readsNonAsciiTokensAsUtf8() throws Exception {
        Path file = writeVocab(List.of(AiModels.UNK, "漢", "カナ", "é"));

        WordIndex index = new WordIndex(file.toString());

        assertEquals(1L, index.getWord2Index().get("漢"));
        assertEquals(2L, index.getWord2Index().get("カナ"));
        assertEquals(3L, index.getWord2Index().get("é"));
        assertEquals("カナ", index.getIndex2Word().get(2L));
    }

    @Test
    void handlesCrlfLineEndings() throws Exception {
        Path file = tempDir.resolve("crlf.txt");
        Files.writeString(file, "<unk>\r\nx\r\ny\r\n", StandardCharsets.UTF_8);

        WordIndex index = new WordIndex(file.toString());

        assertEquals(3, index.getWord2Index().size());
        assertEquals(2L, index.getWord2Index().get("y"));
        assertTrue(index.getIndex2Word().values().stream().noneMatch(s -> s.contains("\r")));
    }

    @Test
    void emptyFileYieldsEmptyMaps() throws Exception {
        Path file = writeVocab(List.of());

        WordIndex index = new WordIndex(file.toString());

        assertTrue(index.getWord2Index().isEmpty());
        assertTrue(index.getIndex2Word().isEmpty());
    }

    @Test
    void missingFileThrows() {
        String missing = tempDir.resolve("no_such_vocab.txt").toString();
        assertThrows(FileNotFoundException.class, () -> new WordIndex(missing));
    }
}
