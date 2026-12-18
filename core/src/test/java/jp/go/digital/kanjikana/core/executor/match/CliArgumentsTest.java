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

package jp.go.digital.kanjikana.core.executor.match;

import jp.go.digital.kanjikana.core.executor.generate.Kana2KanjiMain;
import jp.go.digital.kanjikana.core.executor.generate.Kanji2KanaMain;
import jp.go.digital.kanjikana.core.model.ModelMain;
import net.sourceforge.argparse4j.inf.ArgumentParserException;
import net.sourceforge.argparse4j.helper.HelpScreenException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * コマンドラインの引数定義（既定値・選択肢）のテスト。辞書・モデルを読む前に終わる範囲だけを確認する
 */
@Tag("nodata")
class CliArgumentsTest {

    /** 例外を投げうる処理 */
    interface ThrowingRunnable {
        void run() throws Exception;
    }

    /** 標準出力を取り込みながら実行し、出力を返す */
    private static String captureStdout(ThrowingRunnable r, Class<? extends Exception> expected) throws Exception {
        PrintStream orig = System.out;
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        System.setOut(new PrintStream(bos, true, StandardCharsets.UTF_8));
        try {
            if (expected != null) {
                assertThrows(expected, r::run);
            } else {
                r.run();
            }
        } finally {
            System.setOut(orig);
        }
        return bos.toString(StandardCharsets.UTF_8);
    }

    @Test
    void kanjiKanaMatchMainHelpShowsDefaults() throws Exception {
        String help = captureStdout(() -> KanjiKanaMatchMain.main(new String[]{"--help"}), HelpScreenException.class);
        assertThat(help, containsString("--sep {csv,tsv}"));
        assertThat(help, containsString("(default: csv)"));
        assertThat(help, containsString("(default: ONLY_DICT)"));
        assertThat(help, containsString("(default: true)"));
        assertThat(help, containsString("(default: input.txt)"));
        assertThat(help, containsString("(default: output.txt)"));
        assertThat(help, containsString("BASIC,ONLY_AI_CLASSIFY,ONLY_AI_GENERATE,ONLY_DICT,ONLY_STAT,ENSEMBLE,GENERATE_ENSEMBLE,CLASSIFY_ENSEMBLE,UNRELIABLE"));
        assertThat(help, not(containsString("ONLY_AI,")));
    }

    @Test
    void kanjiKanaMatchMainRejectsInvalidChoices() {
        PrintStream origErr = System.err;
        System.setErr(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
        try {
            assertThrows(ArgumentParserException.class, () -> KanjiKanaMatchMain.main(new String[]{"--sep", "ssv"}));
            assertThrows(ArgumentParserException.class, () -> KanjiKanaMatchMain.main(new String[]{"--strategy", "ONLY_AI"}));
            assertThrows(ArgumentParserException.class, () -> KanjiKanaMatchMain.main(new String[]{"--thread_num", "x"}));
            assertThrows(ArgumentParserException.class, () -> KanjiKanaMatchMain.main(new String[]{"--unknown"}));
        } finally {
            System.setErr(origErr);
        }
    }

    @Test
    void generateMainsHelpShowsDefaults() throws Exception {
        String k2k = captureStdout(() -> Kanji2KanaMain.main(new String[]{"--help"}), HelpScreenException.class);
        assertThat(k2k, containsString("--n_best"));
        assertThat(k2k, containsString("(default: 5)"));
        assertThat(k2k, containsString("--kanji_idx"));
        assertThat(k2k, containsString("(default: csv)"));

        String k2kj = captureStdout(() -> Kana2KanjiMain.main(new String[]{"--help"}), HelpScreenException.class);
        assertThat(k2kj, containsString("--kana_idx"));
        assertThat(k2kj, containsString("(default: 2)"));
        assertThat(k2kj, containsString("(default: true)"));
    }

    @Test
    void strategyLookup() {
        assertThat(KanjiKanaMatchRunner.Strategy.getType("ONLY_DICT"), equalTo(KanjiKanaMatchRunner.Strategy.ONLY_DICT));
        assertThat(KanjiKanaMatchRunner.Strategy.getType("ENSEMBLE"), equalTo(KanjiKanaMatchRunner.Strategy.ENSEMBLE));
        assertThat(KanjiKanaMatchRunner.Strategy.getType("only_dict"), nullValue());
        assertThat(KanjiKanaMatchRunner.Strategy.values().length, equalTo(10));
    }

    @Test
    void modelMainRunsAsIsWordModel(@TempDir Path dir) throws Exception {
        Path in = dir.resolve("in.csv");
        Path out = dir.resolve("out.csv");
        Files.writeString(in, "ヤマダ,ヤマダ\nﾔﾏﾀﾞ,やまだ\n山田,ヤマダ\n", StandardCharsets.UTF_8);
        captureStdout(() -> ModelMain.main(new String[]{"--infile", in.toString(), "--outfile", out.toString(), "--model", "AsIsWordModel"}), null);
        List<String> lines = Files.readAllLines(out, StandardCharsets.UTF_8);
        // 1行目はヘッダ行のため、データ行のみ確認する
        assertThat(lines.subList(1, lines.size()), contains("ヤマダ,ヤマダ,true", "ﾔﾏﾀﾞ,やまだ,true", "山田,ヤマダ,false"));
    }

    @Test
    void modelMainWithHeaderAndTsv(@TempDir Path dir) throws Exception {
        Path in = dir.resolve("in.tsv");
        Path out = dir.resolve("out.tsv");
        Files.writeString(in, "kanji\tkana\nヤマダ\tヤマダ\n", StandardCharsets.UTF_8);
        captureStdout(() -> ModelMain.main(new String[]{"--infile", in.toString(), "--outfile", out.toString(),
                "--model", "AsIsWordModel", "--sep", "tsv", "--has_header", "true"}), null);
        assertThat(Files.readAllLines(out, StandardCharsets.UTF_8), contains("kanji\tkana,result", "ヤマダ\tヤマダ,true"));
    }
}
