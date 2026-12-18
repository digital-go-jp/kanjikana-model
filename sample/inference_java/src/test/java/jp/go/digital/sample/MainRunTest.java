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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static jp.go.digital.sample.StubModels.BOS;
import static jp.go.digital.sample.StubModels.CAT;
import static jp.go.digital.sample.StubModels.EOS;
import static jp.go.digital.sample.StubModels.THE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Main.run（JSONL読込→探索→TSV出力）をスタブモデルで検証する（モデルファイル不要）。
 */
@Tag("nodata")
class MainRunTest {

    private static final String HEADER = "no\tsearch\tsrc\ttgt\tpred\tprob";

    @TempDir
    Path tempDir;

    @BeforeEach
    void requireEngine() {
        assumeTrue(StubModels.engineAvailable(), StubModels::skipReason);
    }

    /** BOS→the(0.6)/cat(0.4), the→EOS, cat→EOS */
    private static double[][] table() {
        double[][] t = StubModels.emptyTable();
        t[BOS][THE] = 0.6;
        t[BOS][CAT] = 0.4;
        t[THE][EOS] = 1.0;
        t[CAT][EOS] = 1.0;
        return t;
    }

    private Main newMain(String sourceLang, String targetLang, int nBest, int beamWidth) throws Exception {
        Main main = StubModels.allocate(Main.class);
        StubModels.set(main, "models", StubModels.create(tempDir, table(), new StubModels.Recorder()));
        StubModels.set(main, "search_param", new SearchParam(10, beamWidth, nBest));
        StubModels.set(main, "source_lang", sourceLang);
        StubModels.set(main, "target_lang", targetLang);
        return main;
    }

    private Path jsonl(String... lines) throws Exception {
        Path p = tempDir.resolve("test.jsonl");
        Files.write(p, List.of(lines), StandardCharsets.UTF_8);
        return p;
    }

    private static String line(String eng, String fra) {
        return "{\"translation\":{\"eng\":\"" + eng + "\",\"fra\":\"" + fra + "\"}}";
    }

    private List<String> runMain(Main main, Path in, String searchType) throws Exception {
        Path out = tempDir.resolve("out.tsv");
        main.run(in.toString(), out.toString(), searchType);
        return Files.readAllLines(out, StandardCharsets.UTF_8);
    }

    private static String[] cols(String l) {
        return l.split("\t", -1);
    }

    @Test
    void greedyFraToEngWritesOneRowPerInput() throws Exception {
        List<String> out = runMain(newMain("fra", "eng", 5, 5),
                jsonl(line("the cat", "le chat"), line("a dog", "un chien")), "greedy");

        assertEquals(3, out.size());
        assertEquals(HEADER, out.get(0));
        String[] r0 = cols(out.get(1));
        assertEquals("0", r0[0]);
        assertEquals("greedy", r0[1]);
        assertEquals("le chat", r0[2]);
        assertEquals("the cat", r0[3]);
        assertEquals("the", r0[4]);
        assertEquals(Math.log(0.6), Double.parseDouble(r0[5]), 1e-3);
        assertEquals("1", cols(out.get(2))[0]);
        assertEquals("un chien", cols(out.get(2))[2]);
    }

    @Test
    void beamEngToFraNumbersCandidates() throws Exception {
        List<String> out = runMain(newMain("eng", "fra", 2, 2), jsonl(line("the cat", "le chat")), "beam");

        assertEquals(3, out.size());
        String[] r0 = cols(out.get(1));
        String[] r1 = cols(out.get(2));
        assertEquals("beam0", r0[1]);
        assertEquals("beam1", r1[1]);
        assertEquals("the cat", r0[2]);
        assertEquals("le chat", r0[3]);
        assertEquals("the", r0[4]);
        assertEquals("cat", r1[4]);
        assertEquals("0", r1[0]);
    }

    @Test
    void unknownSearchTypeFallsBackToGreedy() throws Exception {
        List<String> out = runMain(newMain("fra", "eng", 5, 5), jsonl(line("the cat", "le chat")), "other");

        assertEquals(2, out.size());
        // 現状挙動: run_lineは"beam"以外を貪欲法で処理するが，search列はSearchType.getTypeがnullのため
        // "beam0"と出力される（CLIはchoicesで制限されるため，API直接呼出し時のみ発生）
        assertEquals("beam0", cols(out.get(1))[1]);
        assertEquals("the", cols(out.get(1))[4]);
    }

    @Test
    void emptySourceProducesHeaderOnly() throws Exception {
        List<String> out = runMain(newMain("fra", "eng", 5, 5), jsonl(line("", "")), "greedy");
        assertEquals(List.of(HEADER), out);
    }

    @Test
    void emptyInputFileProducesHeaderOnly() throws Exception {
        Path in = tempDir.resolve("empty.jsonl");
        Files.write(in, new byte[0]);
        assertEquals(List.of(HEADER), runMain(newMain("fra", "eng", 5, 5), in, "greedy"));
    }

    @Test
    void malformedJsonLineFails() throws Exception {
        Main main = newMain("fra", "eng", 5, 5);
        Path in = jsonl("{broken");
        assertThrows(com.fasterxml.jackson.core.JsonProcessingException.class,
                () -> main.run(in.toString(), tempDir.resolve("out.tsv").toString(), "greedy"));
    }

    @Test
    void missingInputFileFails() throws Exception {
        Main main = newMain("fra", "eng", 5, 5);
        assertThrows(java.io.FileNotFoundException.class,
                () -> main.run(tempDir.resolve("none.jsonl").toString(),
                        tempDir.resolve("out.tsv").toString(), "greedy"));
    }

    @Test
    @Disabled("bug(疑い): Main.fileReaderが空行もJSONとして解析するため，末尾に空行があるJSONLで"
            + "MismatchedInputException(No content)となり処理全体が失敗する。修正後に有効化する")
    void trailingBlankLineIsIgnored() throws Exception {
        List<String> out = runMain(newMain("fra", "eng", 5, 5), jsonl(line("the cat", "le chat"), ""), "greedy");
        assertEquals(2, out.size());
    }
}
