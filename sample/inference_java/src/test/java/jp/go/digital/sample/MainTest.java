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

import net.sourceforge.argparse4j.inf.ArgumentParserException;
import net.sourceforge.argparse4j.helper.HelpScreenException;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Mainの列挙型とコマンドライン引数解析のテスト。
 * 引数解析の後に語彙ファイルの読み込みで失敗させ，DJLのモデル読み込みまで進まないようにしている。
 */
@Tag("nodata")
class MainTest {

    @TempDir
    Path tempDir;

    @Test
    void searchTypeLookup() {
        assertEquals(Main.SearchType.greedy, Main.SearchType.getType("greedy"));
        assertEquals(Main.SearchType.beam, Main.SearchType.getType("beam"));
        assertNull(Main.SearchType.getType("Beam"));
        assertNull(Main.SearchType.getType(null));
    }

    @Test
    void langLookup() {
        assertEquals(Main.Lang.eng, Main.Lang.getType("eng"));
        assertEquals(Main.Lang.fra, Main.Lang.getType("fra"));
        assertNull(Main.Lang.getType("jpn"));
        assertNull(Main.Lang.getType(null));
    }

    @Test
    void helpShowsDefaultValues() {
        // 長い既定値はヘルプ表示で折り返されるため，空白を除去して比較する
        String help = runHelp().replaceAll("\\s+", "");

        assertDefault(help, "--test_fileTEST_FILE", "../dataset/test.jsonl");
        assertDefault(help, "--model_scriptMODEL_SCRIPT", "../training/model/script.pt");
        assertDefault(help, "--model_encoderMODEL_ENCODER", "../training/model/encoder.pt");
        assertDefault(help, "--model_decoderMODEL_DECODER", "../training/model/decoder.pt");
        assertDefault(help, "--model_positional_encodingMODEL_POSITIONAL_ENCODING",
                "../training/model/positional_encoding.pt");
        assertDefault(help, "--model_generatorMODEL_GENERATOR", "../training/model/generator.pt");
        assertDefault(help, "--model_src_tok_embMODEL_SRC_TOK_EMB", "../training/model/src_tok_emb.pt");
        assertDefault(help, "--model_tgt_tok_embMODEL_TGT_TOK_EMB", "../training/model/tgt_tok_emb.pt");
        assertDefault(help, "--model_vocab_srcMODEL_VOCAB_SRC", "../training/model/vocab_src.txt");
        assertDefault(help, "--model_vocab_tgtMODEL_VOCAB_TGT", "../training/model/vocab_tgt.txt");
        assertDefault(help, "--model_paramsMODEL_PARAMS", "../training/model/params.json");
        assertDefault(help, "--out_fileOUT_FILE", "output.txt");
        assertDefault(help, "--n_bestN_BEST", "5");
        assertDefault(help, "--beam_widthBEAM_WIDTH", "5");
        assertDefault(help, "--max_lenMAX_LEN", "100");
        assertDefault(help, "--search_type{beam,greedy}", "greedy");
        assertDefault(help, "--source_lang{eng,fra}", "fra");
        assertDefault(help, "--target_lang{eng,fra}", "eng");
    }

    private static void assertDefault(String compactHelp, String option, String expectedDefault) {
        String expected = option + "(default:" + expectedDefault + ")";
        assertTrue(compactHelp.contains(expected), () -> expected + " not found in " + compactHelp);
    }

    @Test
    void defaultArgumentsPassParsingAndReachVocabLoading() {
        // 既定値の語彙ファイルは存在しないため，引数解析の後にファイル読み込みで失敗する
        assertThrows(FileNotFoundException.class,
                () -> Main.main(argsWithMissingVocab()));
    }

    @Test
    void validChoicesAreAccepted() {
        List<String> args = new ArrayList<>(List.of(argsWithMissingVocab()));
        args.addAll(List.of("--search_type", "beam", "--source_lang", "eng", "--target_lang", "eng",
                "--n_best", "3", "--beam_width", "4", "--max_len", "10"));

        assertThrows(FileNotFoundException.class, () -> Main.main(args.toArray(new String[0])));
    }

    @Test
    @Disabled("Main.mainの--target_langのchoicesにString\"fra\"ではなくLang.fra(enum)が渡されており，"
            + "\"fra\"が拒否される不具合がある。修正後に有効化する")
    void targetLangFraIsAccepted() {
        List<String> args = new ArrayList<>(List.of(argsWithMissingVocab()));
        args.addAll(List.of("--source_lang", "eng", "--target_lang", "fra"));

        assertThrows(FileNotFoundException.class, () -> Main.main(args.toArray(new String[0])));
    }

    @Test
    void invalidSearchTypeIsRejected() {
        assertThrows(ArgumentParserException.class,
                () -> Main.main(new String[]{"--search_type", "sampling"}));
    }

    @Test
    void invalidLangIsRejected() {
        assertThrows(ArgumentParserException.class,
                () -> Main.main(new String[]{"--source_lang", "jpn"}));
    }

    @Test
    void nonIntegerNumericOptionIsRejected() {
        assertThrows(ArgumentParserException.class,
                () -> Main.main(new String[]{"--n_best", "five"}));
    }

    @Test
    void unknownOptionIsRejected() {
        assertThrows(ArgumentParserException.class,
                () -> Main.main(new String[]{"--unknown_option", "x"}));
    }

    private String[] argsWithMissingVocab() {
        return new String[]{
                "--model_vocab_src", tempDir.resolve("missing_vocab_src.txt").toString(),
                "--model_vocab_tgt", tempDir.resolve("missing_vocab_tgt.txt").toString(),
                "--out_file", tempDir.resolve("output.txt").toString()};
    }

    private static String runHelp() {
        PrintStream original = System.out;
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        try (PrintStream capture = new PrintStream(buf, true, StandardCharsets.UTF_8)) {
            System.setOut(capture);
            assertThrows(HelpScreenException.class, () -> Main.main(new String[]{"--help"}));
        } finally {
            System.setOut(original);
        }
        return buf.toString(StandardCharsets.UTF_8);
    }
}
