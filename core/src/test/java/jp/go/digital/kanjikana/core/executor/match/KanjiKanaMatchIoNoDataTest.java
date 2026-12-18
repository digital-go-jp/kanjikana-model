package jp.go.digital.kanjikana.core.executor.match;

import jp.go.digital.kanjikana.core.executor.Params;
import jp.go.digital.kanjikana.core.executor.match.strategy.StrategyIF;
import jp.go.digital.kanjikana.core.executor.match.strategy.impl.StrategyOnlyDict;
import jp.go.digital.kanjikana.core.model.ModelData;
import jp.go.digital.kanjikana.core.model.ModelIF;
import jp.go.digital.kanjikana.core.model.ModelStatus;
import jp.go.digital.kanjikana.core.utils.FileWriter;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.FileNotFoundException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.matchesPattern;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 漢字カナ突合バッチ（KanjiKanaMatchMain / KanjiKanaMatchRunner）の入出力処理を、辞書・モデルを使わずに検証する。
 * Runner の実ストラテジは辞書を読むため、run() の検証ではスタブストラテジを内部フィールドへ差し込む。
 */
@Tag("nodata")
class KanjiKanaMatchIoNoDataTest {

    /** 漢字とカナ（正規化後）が完全一致ならOKとするスタブ。呼び出しを記録する */
    static final class EqualsStrategy implements StrategyIF {
        final List<String> calls = new ArrayList<>();

        @Override
        public boolean modelCheck(ModelData modelData, String kanji, String kana) {
            calls.add(kanji + "/" + kana);
            boolean ok = kanji.equals(kana);
            modelData.setStatus(ok ? ModelStatus.OK : ModelStatus.NG);
            return ok;
        }

        @Override
        public List<ModelIF> getModelList() {
            return List.of();
        }
    }

    /** 辞書を読むコンストラクタを通さずに Runner を組み立てる */
    private static KanjiKanaMatchRunner newRunner(Params params, List<String> lines, String header, Path out,
                                                  StrategyIF strategy) throws Exception {
        Field uf = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        uf.setAccessible(true);
        Object unsafe = uf.get(null);
        KanjiKanaMatchRunner r = (KanjiKanaMatchRunner) unsafe.getClass()
                .getMethod("allocateInstance", Class.class).invoke(unsafe, KanjiKanaMatchRunner.class);
        set(r, "params", params);
        set(r, "lines", lines);
        set(r, "header", header);
        set(r, "outfile", new FileWriter(out.toString()));
        set(r, "strategyif", strategy);
        return r;
    }

    private static void set(Object o, String name, Object v) throws Exception {
        Field f = KanjiKanaMatchRunner.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(o, v);
    }

    private static final String DATE = "\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3} [+-]\\d{4}";

    @Test
    void runnerWritesHeaderAndOneLinePerInput(@TempDir Path dir) throws Exception {
        List<String> lines = List.of("1,ヤマダ,ヤマダ", "2,ヤマダ,カワダ", "3,ﾔﾏﾀﾞ,やまだ");
        Params params = new Params("id,kanji,kana", 1, 2, Params.Separator.CSV, lines);
        Path out = dir.resolve("out.csv");
        EqualsStrategy st = new EqualsStrategy();
        newRunner(params, lines, "id,kanji,kana", out, st).run();

        List<String> res = Files.readAllLines(out, StandardCharsets.UTF_8);
        assertThat(res, hasSize(4));
        assertThat(res.get(0), equalTo("id,kanji,kana,ok,status,notes,start_date,end_date"));
        assertThat(res.get(1), matchesPattern("1,ヤマダ,ヤマダ,true,90,," + DATE + "," + DATE));
        assertThat(res.get(2), matchesPattern("2,ヤマダ,カワダ,false,0,," + DATE + "," + DATE));
        // 入力は Moji.normalize_basic で正規化されてからストラテジに渡る
        assertThat(res.get(3), matchesPattern("3,ﾔﾏﾀﾞ,やまだ,true,90,," + DATE + "," + DATE));
        assertThat(st.calls, contains("ヤマダ/ヤマダ", "ヤマダ/カワダ", "ヤマダ/ヤマダ"));
    }

    @Test
    void runnerSkipsLinesWithMissingColumnsAndContinues(@TempDir Path dir) throws Exception {
        List<String> lines = List.of("1,ヤマダ", "2", "3,カワ,カワ");
        Params params = new Params("h", 1, 2, Params.Separator.CSV, lines);
        Path out = dir.resolve("out.csv");
        newRunner(params, lines, "h", out, new EqualsStrategy()).run();
        List<String> res = Files.readAllLines(out, StandardCharsets.UTF_8);
        assertThat(res, hasSize(2));
        assertThat(res.get(1).startsWith("3,カワ,カワ,true,90,"), is(true));
    }

    @Test
    void runnerReportsEmptyKanjiAsNg(@TempDir Path dir) throws Exception {
        List<String> lines = List.of("x,,ヤマダ");
        Params params = new Params("h", 1, 2, Params.Separator.CSV, lines);
        Path out = dir.resolve("out.csv");
        EqualsStrategy st = new EqualsStrategy();
        newRunner(params, lines, "h", out, st).run();
        List<String> res = Files.readAllLines(out, StandardCharsets.UTF_8);
        assertThat(res, hasSize(2));
        // 漢字が空のときは判定せず、状態は出力されない（null）
        assertThat(res.get(1).startsWith("x,,ヤマダ,false,null,null,"), is(true));
        assertThat(st.calls, hasSize(0));
    }

    @Test
    void runnerUsesTabForTsvResultColumns(@TempDir Path dir) throws Exception {
        List<String> lines = List.of("ヤマダ\tヤマダ");
        Params params = new Params("kanji\tkana", 0, 1, Params.Separator.TSV, lines);
        Path out = dir.resolve("out.tsv");
        newRunner(params, lines, "kanji\tkana", out, new EqualsStrategy()).run();
        List<String> res = Files.readAllLines(out, StandardCharsets.UTF_8);
        assertThat(res.get(0), equalTo("kanji\tkana\tok\tstatus\tnotes\tstart_date\tend_date"));
        assertThat(res.get(1), matchesPattern("ヤマダ\tヤマダ\ttrue\t90\t\t" + DATE + "\t" + DATE));
    }

    @Test
    void runnerWithEmptyInputWritesOnlyHeader(@TempDir Path dir) throws Exception {
        Params params = new Params("h", 0, 1, Params.Separator.CSV, List.of());
        Path out = dir.resolve("out.csv");
        newRunner(params, List.of(), "h", out, new EqualsStrategy()).run();
        assertThat(Files.readAllLines(out, StandardCharsets.UTF_8), contains("h,ok,status,notes,start_date,end_date"));
    }

    @Test
    void runnerHeaderColumnCountMatchesRows(@TempDir Path dir) throws Exception {
        List<String> lines = List.of("ヤマダ,ヤマダ");
        Params params = new Params("kanji,kana", 0, 1, Params.Separator.CSV, lines);
        Path out = dir.resolve("out.csv");
        newRunner(params, lines, "kanji,kana", out, new EqualsStrategy()).run();
        List<String> res = Files.readAllLines(out, StandardCharsets.UTF_8);
        assertThat(res.get(0).split(",", -1).length, equalTo(res.get(1).split(",", -1).length));
    }

    @Test
    void runnerWithNoHeaderDoesNotWriteNullHeader(@TempDir Path dir) throws Exception {
        List<String> lines = List.of("ヤマダ,ヤマダ");
        Params params = new Params(null, 0, 1, Params.Separator.CSV, lines);
        Path out = dir.resolve("out.csv");
        newRunner(params, lines, null, out, new EqualsStrategy()).run();
        List<String> res = Files.readAllLines(out, StandardCharsets.UTF_8);
        assertThat(res, hasSize(1));
        assertThat(res.get(0), matchesPattern("ヤマダ,ヤマダ,true,90,," + DATE + "," + DATE));
    }

    @Test
    void runnerWithEmptyHeaderlessInputCreatesEmptyFile(@TempDir Path dir) throws Exception {
        Params params = new Params(null, 0, 1, Params.Separator.CSV, List.of());
        Path out = dir.resolve("empty.csv");
        newRunner(params, List.of(), null, out, new EqualsStrategy()).run();
        assertThat(Files.readAllLines(out, StandardCharsets.UTF_8), hasSize(0));
    }

    @Test
    void runnerConstructorRejectsNullStrategyAfterClearingOutfile(@TempDir Path dir) throws Exception {
        Path out = dir.resolve("out.csv");
        Files.writeString(out, "old", StandardCharsets.UTF_8);
        Params params = new Params("h", 0, 1, Params.Separator.CSV, List.of());
        Exception e = assertThrows(Exception.class,
                () -> new KanjiKanaMatchRunner(params, List.of(), "h", out.toString(), null));
        assertThat(e.getMessage(), equalTo("strategy is invalid"));
        // FileWriter の生成時に既存出力は削除される
        assertThat(Files.exists(out), is(false));
    }

    @Test
    void strategyEnumValuesRoundTrip() {
        for (KanjiKanaMatchRunner.Strategy s : KanjiKanaMatchRunner.Strategy.values()) {
            assertThat(KanjiKanaMatchRunner.Strategy.getType(s.getVal()), equalTo(s));
            assertThat(s.getVal(), equalTo(s.name()));
        }
        assertThat(KanjiKanaMatchRunner.Strategy.getType(null) == null, is(true));
        assertThat(KanjiKanaMatchRunner.Strategy.getType("") == null, is(true));
    }

    // ---- KanjiKanaMatchMain（辞書を読む前に終わる経路のみ） ----

    @ParameterizedTest
    @CsvSource({"5,4,3", "6,4,3", "4,2,2", "3,3,1", "3,1,1"})
    void mainProcessesEveryPartition(int rows, int threads, int expectedFiles, @TempDir Path dir) throws Exception {
        Field singleton = StrategyOnlyDict.class.getDeclaredField("sb");
        singleton.setAccessible(true);
        Object previous = singleton.get(null);
        StrategyIF strategy = new StrategyIF() {
            @Override
            public boolean modelCheck(ModelData data, String kanji, String kana) {
                boolean matches = kanji.equals(kana);
                data.setStatus(matches ? ModelStatus.OK : ModelStatus.NG);
                return matches;
            }

            @Override
            public List<ModelIF> getModelList() {
                return List.of();
            }
        };
        Path in = dir.resolve("in.csv");
        Path out = dir.resolve("out.csv");
        List<String> input = new ArrayList<>();
        input.add("id,kanji,kana");
        for (int i = 0; i < rows; i++) {
            input.add(i + ",ア,ア");
        }
        Files.write(in, input, StandardCharsets.UTF_8);
        singleton.set(null, strategy);
        try {
            KanjiKanaMatchMain.main(new String[]{
                    "--infile", in.toString(), "--outfile", out.toString(),
                    "--kanji_idx", "1", "--kana_idx", "2",
                    "--thread_num", Integer.toString(threads)});
            List<String> output = new ArrayList<>();
            boolean partitioned = threads > 1 && rows > threads;
            for (int i = 0; i < expectedFiles; i++) {
                Path file = partitioned ? dir.resolve("out.csv." + i) : out;
                List<String> result = Files.readAllLines(file, StandardCharsets.UTF_8);
                assertThat(result.get(0), equalTo("id,kanji,kana,ok,status,notes,start_date,end_date"));
                output.addAll(result.subList(1, result.size()));
            }
            assertThat(output, hasSize(rows));
            for (int i = 0; i < rows; i++) {
                assertThat(output.get(i), matchesPattern(i + ",ア,ア,true,90,," + DATE + "," + DATE));
            }
            if (partitioned) {
                assertThat(Files.exists(dir.resolve("out.csv." + expectedFiles)), is(false));
            }
        } finally {
            singleton.set(null, previous);
        }
    }

    @Test
    void mainFailsForMissingInputFile(@TempDir Path dir) {
        Path out = dir.resolve("out.csv");
        assertThrows(FileNotFoundException.class, () -> KanjiKanaMatchMain.main(new String[]{
                "--infile", dir.resolve("none.csv").toString(), "--outfile", out.toString()}));
        assertThat(Files.exists(out), is(false));
    }

    @Test
    void mainFailsForMissingGzipInputFile(@TempDir Path dir) {
        assertThrows(FileNotFoundException.class, () -> KanjiKanaMatchMain.main(new String[]{
                "--infile", dir.resolve("none.csv.gz").toString(), "--outfile", dir.resolve("o").toString()}));
    }

    @Test
    void mainRejectsNonNumericColumnIndex(@TempDir Path dir) throws Exception {
        Path in = dir.resolve("in.csv");
        Files.writeString(in, "h\n", StandardCharsets.UTF_8);
        assertThrows(NumberFormatException.class, () -> KanjiKanaMatchMain.main(new String[]{
                "--infile", in.toString(), "--kanji_idx", "x"}));
        assertThrows(NumberFormatException.class, () -> KanjiKanaMatchMain.main(new String[]{
                "--infile", in.toString(), "--kana_idx", "1.5"}));
    }

    @Test
    void mainFailsForEmptyFileWithHeader(@TempDir Path dir) throws Exception {
        // ヘッダありで空ファイルの場合、ヘッダ取得で失敗する（辞書読込前）
        Path in = dir.resolve("empty.csv");
        Files.writeString(in, "", StandardCharsets.UTF_8);
        assertThrows(IndexOutOfBoundsException.class, () -> KanjiKanaMatchMain.main(new String[]{
                "--infile", in.toString(), "--outfile", dir.resolve("o.csv").toString(), "--has_header", "true"}));
    }
}
