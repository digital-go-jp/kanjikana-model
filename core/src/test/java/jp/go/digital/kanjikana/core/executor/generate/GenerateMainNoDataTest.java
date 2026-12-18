package jp.go.digital.kanjikana.core.executor.generate;

import net.sourceforge.argparse4j.inf.ArgumentParserException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 推計バッチ（Kanji2KanaMain / Kana2KanjiMain）の引数・入力ファイル処理のうち、AIモデルを読む前に終わる経路を検証する
 */
@Tag("nodata")
class GenerateMainNoDataTest {

    interface ThrowingRunnable {
        void run() throws Exception;
    }

    /** argparse4j のエラー出力を抑止して実行する */
    private static <T extends Throwable> T quietThrows(Class<T> expected, ThrowingRunnable r) {
        PrintStream origErr = System.err;
        PrintStream origOut = System.out;
        System.setErr(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
        System.setOut(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
        try {
            return assertThrows(expected, r::run);
        } finally {
            System.setErr(origErr);
            System.setOut(origOut);
        }
    }

    // 注意: 既定の --infile は input.txt（カレントに存在するとモデル読込まで進む）ため、
    // 引数解析が成功しうるケースでは必ず存在しない --infile を指定すること。
    // なお --has_header は Boolean.valueOf 相当で、"yes" 等は例外にならず false になる。

    @Test
    void kanji2KanaRejectsInvalidArguments() {
        quietThrows(ArgumentParserException.class, () -> Kanji2KanaMain.main(new String[]{"--sep", "ssv"}));
        quietThrows(ArgumentParserException.class, () -> Kanji2KanaMain.main(new String[]{"--kana_idx", "2"}));
        quietThrows(ArgumentParserException.class, () -> Kanji2KanaMain.main(new String[]{"--infile"}));
    }

    @Test
    void kana2KanjiRejectsInvalidArguments() {
        quietThrows(ArgumentParserException.class, () -> Kana2KanjiMain.main(new String[]{"--sep", "psv"}));
        quietThrows(ArgumentParserException.class, () -> Kana2KanjiMain.main(new String[]{"--kanji_idx", "1"}));
    }

    @Test
    void nonNumericIndexesAreRejectedBeforeReadingInput(@TempDir Path dir) {
        String none = dir.resolve("none.csv").toString();
        quietThrows(NumberFormatException.class, () -> Kanji2KanaMain.main(new String[]{"--infile", none, "--n_best", "x"}));
        quietThrows(NumberFormatException.class, () -> Kanji2KanaMain.main(new String[]{"--infile", none, "--kanji_idx", "-"}));
        quietThrows(NumberFormatException.class, () -> Kana2KanjiMain.main(new String[]{"--infile", none, "--n_best", "2.0"}));
        quietThrows(NumberFormatException.class, () -> Kana2KanjiMain.main(new String[]{"--infile", none, "--kana_idx", ""}));
    }

    @Test
    void missingInputFileFailsWithoutCreatingOutput(@TempDir Path dir) {
        Path out = dir.resolve("out.csv");
        for (String sep : new String[]{"csv", "tsv"}) {
            quietThrows(FileNotFoundException.class, () -> Kanji2KanaMain.main(new String[]{
                    "--infile", dir.resolve("none." + sep).toString(), "--outfile", out.toString(), "--sep", sep}));
            quietThrows(FileNotFoundException.class, () -> Kana2KanjiMain.main(new String[]{
                    "--infile", dir.resolve("none." + sep).toString(), "--outfile", out.toString(), "--sep", sep,
                    "--has_header", "false"}));
        }
        quietThrows(FileNotFoundException.class, () -> Kanji2KanaMain.main(new String[]{
                "--infile", dir.resolve("none.csv.gz").toString(), "--outfile", out.toString()}));
        assertThat(Files.exists(out), is(false));
    }

    @Test
    void emptyFileWithHeaderFailsBeforeModelLoad(@TempDir Path dir) throws Exception {
        Path in = dir.resolve("empty.csv");
        Files.writeString(in, "", StandardCharsets.UTF_8);
        Path out = dir.resolve("out.csv");
        quietThrows(IndexOutOfBoundsException.class, () -> Kanji2KanaMain.main(new String[]{
                "--infile", in.toString(), "--outfile", out.toString(), "--has_header", "true"}));
        quietThrows(IndexOutOfBoundsException.class, () -> Kana2KanjiMain.main(new String[]{
                "--infile", in.toString(), "--outfile", out.toString()}));
        assertThat(Files.exists(out), is(false));
    }

    @Test
    void invalidGzipFileFails(@TempDir Path dir) throws Exception {
        Path in = dir.resolve("broken.csv.gz");
        Files.writeString(in, "not gzip", StandardCharsets.UTF_8);
        quietThrows(java.util.zip.ZipException.class, () -> Kana2KanjiMain.main(new String[]{
                "--infile", in.toString(), "--outfile", dir.resolve("o.csv").toString()}));
    }
}
