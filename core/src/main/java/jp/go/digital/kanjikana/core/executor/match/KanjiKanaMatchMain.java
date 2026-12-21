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

import jp.go.digital.kanjikana.core.executor.Params;
import jp.go.digital.kanjikana.core.utils.FileReader;
import net.sourceforge.argparse4j.ArgumentParsers;
import net.sourceforge.argparse4j.inf.ArgumentParser;
import net.sourceforge.argparse4j.inf.Namespace;
import org.apache.commons.collections4.ListUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * CSVまたはTSVから氏名を読み込み、漢字カナ突合の結果を出力する。
 *
 * <pre>{@code
 * java -Xmx8192M -cp path/to/core.jar \
 *   jp.go.digital.kanjikana.core.executor.match.KanjiKanaMatchMain \
 *   --infile input.txt --outfile output.txt --kanji_idx 1 --kana_idx 2 \
 *   --has_header true --strategy BASIC
 * }</pre>
 *
 * <p>列番号は0始まりである。{@code --strategy} を省略した場合は {@code ONLY_DICT} を用いる。</p>
 */
public class KanjiKanaMatchMain {
    private static final Logger logger = LogManager.getLogger(KanjiKanaMatchMain.class);

    public static void main(String[] args) throws Exception{

        ArgumentParser parser = ArgumentParsers.newFor("kanjikana").build().defaultHelp(true).description("漢字カナ突合");

        parser.addArgument("--infile").setDefault("input.txt").help("入力CSVファイル");
        parser.addArgument("--outfile").setDefault("output.txt").help("出力CSVファイル");
        parser.addArgument("--kanji_idx").setDefault(1).help("漢字，アルファベット表記のフィールド番号 (先頭を0としたときの)");
        parser.addArgument("--kana_idx").setDefault(2).help("カタカナ表記のフィールド番号");
        parser.addArgument("--sep").choices("csv","tsv").setDefault("csv").help("入力行のセパレータ");
        parser.addArgument("--thread_num").type(Integer.class).setDefault(1).help("スレッド数");
        parser.addArgument("--has_header").type(Boolean.class).setDefault(true).help("ヘッダがあるかどうか");
        parser.addArgument("--strategy").choices(Arrays.asList(KanjiKanaMatchRunner.Strategy.BASIC.getVal(),KanjiKanaMatchRunner.Strategy.ONLY_AI_CLASSIFY.getVal(),KanjiKanaMatchRunner.Strategy.ONLY_AI_GENERATE.getVal(), KanjiKanaMatchRunner.Strategy.ONLY_DICT.getVal(),KanjiKanaMatchRunner.Strategy.ONLY_STAT.getVal(), KanjiKanaMatchRunner.Strategy.ENSEMBLE.getVal(), KanjiKanaMatchRunner.Strategy.GENERATE_ENSEMBLE.getVal(), KanjiKanaMatchRunner.Strategy.CLASSIFY_ENSEMBLE.getVal(),KanjiKanaMatchRunner.Strategy.UNRELIABLE.getVal())).setDefault(KanjiKanaMatchRunner.Strategy.ONLY_DICT.getVal()).help("モデル");

        Namespace ns = parser.parseArgs(args);

        String infile = ns.getString("infile");
        String outfile = ns.getString("outfile");
        int kanji_idx= Integer.parseInt(ns.getString("kanji_idx"));
        int kana_idx= Integer.parseInt(ns.getString("kana_idx"));
        String sep = ns.getString("sep");
        boolean has_header = ns.getBoolean("has_header");
        Path currRelativePath = Paths.get("");
        String currAbsolutePathString = currRelativePath.toAbsolutePath().toString();
        int thread_num = ns.getInt("thread_num");
        KanjiKanaMatchRunner.Strategy strategy = KanjiKanaMatchRunner.Strategy.getType(ns.getString("strategy"));

        logger.debug("Current absolute path is - " + currAbsolutePathString);

        FileReader fr = new FileReader(has_header);

        List<String> lines = fr.getFileText(infile);
        Params.Separator separator = Params.Separator.TSV;
        if(sep.equals("csv")){
            separator = Params.Separator.CSV;
        }

        String header = fr.getHeader(infile);

        if(thread_num>1 && lines.size()>thread_num){
            // https://www.techiedelight.com/ja/split-list-into-sub-lists-java/
            // リストをthread_num分割する
            int n= lines.size()/thread_num+1;
            List<List<String>> newlines = ListUtils.partition(lines, n);

            // https://java.keicode.com/lang/multithreading-executor.php
            // thread pool
            ExecutorService pool = Executors.newFixedThreadPool(thread_num);
            try {
                List<Future<?>> tasks = new ArrayList<>();
                for(int i=0;i<newlines.size();i++){
                    Params params = new Params(header, kanji_idx,kana_idx,separator,newlines.get(i) );
                    tasks.add(pool.submit(new KanjiKanaMatchRunner(params,newlines.get(i), header,outfile+"."+i, strategy)));
                }
                for (Future<?> task : tasks) {
                    task.get();
                }
            } catch (InterruptedException e) {
                pool.shutdownNow();
                Thread.currentThread().interrupt();
                throw e;
            } finally {
                pool.shutdown();
            }
        }else{
            Params params = new Params(header,kanji_idx,kana_idx,separator,lines );
            KanjiKanaMatchRunner ch = new KanjiKanaMatchRunner(params,lines, header,outfile, strategy);
            ch.run();
        }
    }
}
