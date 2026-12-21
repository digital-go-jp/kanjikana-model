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

package jp.go.digital.kanjikana.core.utils;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

/**
 * {@link LRUCache}, {@link FJClassify}, {@link FileReader}, {@link FileWriter} のテスト
 */
@Tag("nodata")
class UtilsMiscTest {

    @Test
    void lruCacheEvictsLeastRecentlyUsed() {
        LRUCache<String, Integer> cache = new LRUCache<>(2);
        cache.put("a", 1);
        cache.put("b", 2);
        assertThat(cache.get("a"), equalTo(1)); // aを最近使用に
        cache.put("c", 3); // bが追い出される
        assertThat(cache.get("b"), nullValue());
        assertThat(cache.get("a"), equalTo(1));
        assertThat(cache.get("c"), equalTo(3));
    }

    @Test
    void lruCacheUpdatesExistingKeyWithoutEviction() {
        LRUCache<String, Integer> cache = new LRUCache<>(2);
        cache.put("a", 1);
        cache.put("b", 2);
        cache.put("a", 10);
        cache.put("c", 3); // aは更新で最近使用になったため、bが追い出される
        assertThat(cache.get("a"), equalTo(10));
        assertThat(cache.get("b"), nullValue());
        assertThat(cache.get("missing"), nullValue());
    }

    @Test
    void fjClassifyDetectsAlphabetOnlyNames() {
        assertThat(FJClassify.isForeigner("ＴＡＮＡＫＡ"), is(true));
        assertThat(FJClassify.isForeigner("tanaka"), is(true));
        assertThat(FJClassify.isForeigner("ＴＡＮＡＫＡ　ＨＡＮＡＫＯ"), is(false));
        assertThat(FJClassify.isForeigner("田中"), is(false));
        assertThat(FJClassify.isForeigner(""), is(false));
        assertThat(FJClassify.isForeigner(null), is(false));
    }

    @Test
    void fileReaderReadsPlainTextWithHeader(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("in.csv");
        Files.writeString(f, "id,kanji,kana\n1,山田,ヤマダ  \n2,𠮷田,ヨシダ\n", StandardCharsets.UTF_8);
        FileReader fr = new FileReader(true);
        assertThat(fr.getHeader(f.toString()), equalTo("id,kanji,kana"));
        assertThat(fr.getFileText(f.toString()), contains("1,山田,ヤマダ", "2,𠮷田,ヨシダ"));
    }

    @Test
    void fileReaderWithoutHeader(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("in.csv");
        Files.writeString(f, "1,山田,ヤマダ\n", StandardCharsets.UTF_8);
        FileReader fr = new FileReader(false);
        assertThat(fr.getHeader(f.toString()), nullValue());
        assertThat(fr.getFileText(f.toString()), contains("1,山田,ヤマダ"));
    }

    @Test
    void fileReaderReadsGzip(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("in.csv.gz");
        try (Writer w = new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(f)), StandardCharsets.UTF_8)) {
            w.write("h1,h2\n 山田,ヤマダ \n");
        }
        FileReader fr = new FileReader(true);
        assertThat(fr.getHeader(f.toString()), equalTo("h1,h2"));
        assertThat(fr.getFileText(f.toString()), contains("山田,ヤマダ"));
    }

    @Test
    void fileWriterOverwritesAndAppends(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("out.txt");
        Files.writeString(f, "old\n", StandardCharsets.UTF_8);
        FileWriter fw = new FileWriter(f.toString()); // 既存ファイルは削除される
        assertThat(Files.exists(f), is(false));
        fw.write(Arrays.asList("a", "漢字"));
        fw.write("b", true);
        List<String> lines = Files.readAllLines(f, StandardCharsets.UTF_8);
        assertThat(lines, contains("a", "漢字", "b"));
        fw.write("c", false);
        assertThat(Files.readAllLines(f, StandardCharsets.UTF_8), contains("c"));
    }

    @Test
    void fileWriterIgnoresEmptyFileName() throws Exception {
        FileWriter fw = new FileWriter("");
        fw.write("x", true);
        fw.write(List.of("y"));
        FileWriter nullWriter = new FileWriter(null);
        nullWriter.write("x", true);
    }
}
