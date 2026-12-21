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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class KanjiKanaMatchRunnerTest {
    @Test
    public void test() throws Exception{
        List<String> lines = Arrays.asList("北野　晴香,キタノ　ゴロウ");
        Params params = new Params("",0,1,Params.Separator.CSV,lines );
        KanjiKanaMatchRunner ch = new KanjiKanaMatchRunner(params,lines, null,null, KanjiKanaMatchRunner.Strategy.ENSEMBLE);
        ch.run();
    }

    @Test
    public void test1() throws Exception{
        List<String> lines = Arrays.asList("ＨＥ　ＪＵＮ＿何　俊,カ　シユン");
        Params params = new Params("",0,1,Params.Separator.CSV,lines );
        KanjiKanaMatchRunner ch = new KanjiKanaMatchRunner(params,lines, null,null, KanjiKanaMatchRunner.Strategy.ENSEMBLE);
        ch.run();
    }

    @Test
    public void test1a() throws Exception{
        List<String> lines = Arrays.asList("ＨＥ　ＪＵＮ＿何　俊,カ　シユン");
        Params params = new Params(
                "",0,1,Params.Separator.CSV,lines );
        KanjiKanaMatchRunner ch = new KanjiKanaMatchRunner(params,lines, null,null,  KanjiKanaMatchRunner.Strategy.BASIC);
        ch.run();
    }

    @Test
    public void test2() throws Exception{
        List<String> lines = Arrays.asList("ＹＡＨＩＡ　ＳＡＡＤＥＬＤＩＮ　ＡＢＤＵＬＭＯＮＡＭ　ＳＡＹＥＤ　ＡＢＤＥＬＧＡＷＡＤ,ＳＡＡＤＥＬＤＩＮ　ＡＢＤＵＬＭＯＮＡＭ　ＳＡＹＥＤ　ＡＢＤＵＬＧＡＷＡＤ");
        Params params = new Params(
                "",0,1,Params.Separator.CSV,lines );
        KanjiKanaMatchRunner ch = new KanjiKanaMatchRunner(params,lines, null,null,  KanjiKanaMatchRunner.Strategy.CLASSIFY_ENSEMBLE);
        ch.run();
    }

    @Test
    public void partitionsWithDistributedDictionary(@TempDir Path dir) throws Exception {
        Path in = dir.resolve("in.csv");
        Path out = dir.resolve("out.csv");
        List<String> input = new ArrayList<>();
        input.add("id,kanji,kana");
        for (int i = 0; i < 5; i++) {
            input.add(i + ",漢字,カンジ");
        }
        Files.write(in, input, StandardCharsets.UTF_8);

        KanjiKanaMatchMain.main(new String[]{
                "--infile", in.toString(), "--outfile", out.toString(),
                "--kanji_idx", "1", "--kana_idx", "2", "--thread_num", "4"
        });

        List<String> rows = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            List<String> result = Files.readAllLines(dir.resolve("out.csv." + i), StandardCharsets.UTF_8);
            assertEquals("id,kanji,kana,ok,status,notes,start_date,end_date", result.get(0));
            rows.addAll(result.subList(1, result.size()));
        }
        assertEquals(5, rows.size());
        for (int i = 0; i < rows.size(); i++) {
            assertTrue(rows.get(i).startsWith(i + ",漢字,カンジ,"));
        }
        assertTrue(Files.notExists(dir.resolve("out.csv.3")));
    }
}