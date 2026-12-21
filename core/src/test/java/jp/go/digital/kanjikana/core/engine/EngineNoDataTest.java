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

package jp.go.digital.kanjikana.core.engine;

import jp.go.digital.kanjikana.core.engine.dict.DictIF;
import jp.go.digital.kanjikana.core.engine.dict.impl.DictAsIs;
import jp.go.digital.kanjikana.core.engine.dict.impl.DictAsIsNormalized;
import jp.go.digital.kanjikana.core.engine.dict.impl.DictItaijiDummy;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;

/**
 * {@link ResultAttr}, {@link ResultEngineParts}, {@link AbstEngine}, {@link FWordEngine} のテスト（辞書不要）
 */
@Tag("nodata")
class EngineNoDataTest {

    /** protectedメソッドを呼ぶためのエンジン */
    static final class HelperEngine extends AbstEngine {
        @Override
        public ResultEngineParts check(String kanji_part, String kana_part) {
            return null;
        }

        @Override
        public boolean isValidEngine() {
            return true;
        }
    }

    @Test
    void resultAttrDefaults() {
        ResultAttr attr = new ResultAttr();
        assertThat(attr.getProb(), closeTo(0.0, 1e-12));
        assertThat(attr.getDictNames().isEmpty(), is(true));
        assertThat(attr.toText(), equalTo("0.0:/;"));
        assertThat(attr.toString(), equalTo(attr.toText()));
    }

    @Test
    void resultAttrSortsDictNamesAndKeepsRemarks() {
        List<String> names = new ArrayList<>(Arrays.asList("skk", "canna", "Abc"));
        ResultAttr attr = new ResultAttr(0.5, names, "rank:1");
        assertThat(attr.toText(), equalTo("0.5:/Abc/canna/skk/;rank:1"));
        names.add("zzz"); // コンストラクタでコピーされている
        assertThat(attr.getDictNames(), contains("skk", "canna", "Abc"));
        attr.setProb(0.25);
        attr.setRemarks("0000000");
        assertThat(attr.toText(), equalTo("0.25:/Abc/canna/skk/;0000000"));
    }

    @Test
    void resultAttrNullRemarksAndNullProb() {
        assertThat(new ResultAttr(0.1, null, null).toText(), equalTo("0.1:/;"));
        assertThat(new ResultAttr(null, null, "x").toText(), equalTo("null:/;x"));
    }

    @Test
    void resultEnginePartsConstructors() {
        HelperEngine engine = new HelperEngine();
        ResultEngineParts p = new ResultEngineParts(ResultEngineParts.Type.OK, "山田", "ヤマダ", new ResultAttr(), engine, null);
        assertThat(p.isOk(), is(true));
        assertThat(p.getKanji_orig(), equalTo("山田"));
        assertThat(p.getKanji_begin_idx(), equalTo(0));
        assertThat(p.getKanji_end_idx(), equalTo(2));
        assertThat(p.getKana_end_idx(), equalTo(3));
        assertThat(p.toString(), equalTo("山田,ヤマダ,0.0:/;,HelperEngine,"));

        ResultEngineParts nf = new ResultEngineParts("山田", "ヤマダ");
        assertThat(nf.isOk(), is(false));
        assertThat(nf.getType(), equalTo(ResultEngineParts.Type.NOT_FOUND));
        assertThat(nf.getEngine(), nullValue());
        assertThat(nf.toString(), equalTo("山田,ヤマダ,0.0:/;,,"));
    }

    @Test
    void resultEnginePartsSetCharParams() {
        ResultEngineParts p = new ResultEngineParts("山", "ヤマ");
        p.setCharParams("山田", 0, 1, "ヤマダ", 0, 2);
        assertThat(p.getKanji_orig(), equalTo("山田"));
        assertThat(p.getKanji_end_idx(), equalTo(1));
        assertThat(p.getKana_orig(), equalTo("ヤマダ"));
        assertThat(p.getKana_end_idx(), equalTo(2));
    }

    @Test
    void resultEnginePartsCopyConstructorSharesLinks() {
        ResultEngineParts a = new ResultEngineParts("山田", "ヤマダ");
        ResultEngineParts b = new ResultEngineParts("太郎", "タロウ");
        a.setNextResult(b);
        b.setPrevResult(a);
        ResultEngineParts copy = new ResultEngineParts(a);
        assertThat(copy.getKanji(), equalTo("山田"));
        assertThat(copy.getKana(), equalTo("ヤマダ"));
        assertThat(copy.getAttr(), sameInstance(a.getAttr()));
        assertThat(copy.getNextResult(), sameInstance(b));
        assertThat(new ResultEngineParts(b).getPrevResult(), sameInstance(a));

        ResultEngineParts empty = new ResultEngineParts((ResultEngineParts) null);
        assertThat(empty.getKanji(), equalTo(""));
        assertThat(empty.getType(), nullValue());
    }

    @Test
    void normStringDependsOnDictionary() throws Exception {
        HelperEngine e = new HelperEngine();
        assertThat(e.norm_string("ﾔﾏﾀﾞ", DictAsIs.newInstance()), equalTo("ﾔﾏﾀﾞ"));
        assertThat(e.norm_string("やまだ", DictAsIsNormalized.newInstance()), equalTo("ヤマダ"));
    }

    @Test
    void replaceItaijiWithDummyKeepsString() throws Exception {
        HelperEngine e = new HelperEngine();
        assertThat(e.replace_itaiji("髙橋𠮷田", DictItaijiDummy.newInstance()), equalTo("髙橋𠮷田"));
    }

    @Test
    void omitInvalidDictRemovesEmptyDictionaries() throws Exception {
        HelperEngine e = new HelperEngine();
        DictIF asis = DictAsIs.newInstance();
        List<DictIF> res = e.omitInvalidDict(List.of(asis, DictItaijiDummy.newInstance()));
        assertThat(res.size(), equalTo(1));
        assertThat(res.get(0), sameInstance(asis));
    }

    @Test
    void wordEngineChecksAsIsBeyondOtherDictionaryLengths() throws Exception {
        DictIF asis = DictAsIsNormalized.newInstance();
        DictIF shortDict = NandokuEngineNoDataTest.MapDict.of("synthetic", "甲", "コウ");
        WordEngine engine = new WordEngine(List.of(asis, shortDict), false);

        assertThat(engine.check("アア", "アア").isOk(), is(true));
        assertThat(engine.check("アア", "アア").getDict(), sameInstance(asis));
        assertThat(engine.check("アア", "アイ").isOk(), is(false));
    }

    @Test
    void fWordEngineProbabilityFromForeignerCode() throws Exception {
        FWordEngine engine = new FWordEngine();
        assertThat(engine.isValidEngine(), is(true));

        ResultEngineParts ok = engine.check("ＴＡＮＡＫＡ", "タナカ");
        assertThat(ok.isOk(), is(true));
        assertThat(ok.getAttr().getProb(), closeTo(0.9, 1e-12));
        assertThat(ok.getAttr().toText(), equalTo("0.9:/;0000000"));
        assertThat(ok.getEngine(), sameInstance(engine));

        // 姓名逆順: 0が6個 → 0.5+0.4*6/7
        ResultEngineParts reversed = engine.check("ＴＡＮＡＫＡ　ＨＡＮＡＫＯ", "ハナコ　タナカ");
        assertThat(reversed.isOk(), is(true));
        assertThat(reversed.getAttr().getProb(), closeTo(0.5 + 0.4 * 6 / 7, 1e-12));

        // 対応がとれない: 0が6個 → 0.5*6/7
        ResultEngineParts ng = engine.check("ＴＡＮＡＫＡ", "ヤマダ");
        assertThat(ng.isOk(), is(false));
        assertThat(ng.getAttr().getProb(), closeTo(0.5 * 6 / 7, 1e-12));

        ResultEngineParts kanji = engine.check("山田", "ヤマダ");
        assertThat(kanji.isOk(), is(false));
        assertThat(kanji.getAttr().toText(), equalTo("0.0:/;1111111"));
    }
}
