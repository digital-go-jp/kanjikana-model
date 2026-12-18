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

package jp.go.digital.kanjikana.core.engine.dict.impl;

import jp.go.digital.kanjikana.core.engine.dict.DictIF;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;

/**
 * ファイルを使わない辞書（そのまま比較・異体字ダミー）のテスト
 */
@Tag("nodata")
class DictAsIsTest {

    @Test
    void asIsComparesExactly() throws Exception {
        DictIF d = DictAsIs.newInstance();
        assertThat(DictAsIs.newInstance(), sameInstance(d));
        assertThat(d.isNormalized(), is(false));
        assertThat(d.containsKey("何でも"), is(true));
        assertThat(d.containsValueKey("ヤマダ", "ヤマダ"), is(true));
        assertThat(d.containsValueKey("やまだ", "ヤマダ"), is(false));
        assertThat(d.getValue("ヤマダ"), contains("ヤマダ"));
        assertThat(d.getAttr("a", "b").toText(), equalTo("0.0:/;"));
        assertThat(d.getMaxKeyLen(), equalTo(Integer.MAX_VALUE));
        assertThat(d.getMaxValLen(), equalTo(Integer.MAX_VALUE));
    }

    @Test
    void asIsNormalizedComparesAfterNormalization() throws Exception {
        DictIF d = DictAsIsNormalized.newInstance();
        assertThat(DictAsIsNormalized.newInstance(), sameInstance(d));
        assertThat(d, not(sameInstance(DictAsIs.newInstance())));
        assertThat(d.isNormalized(), is(true));
        assertThat(d.containsKey("x"), is(true));
        assertThat(d.containsValueKey("やまだ", "ﾔﾏﾀﾞ"), is(true));
        assertThat(d.containsValueKey("ジョウ", "ジヨウ"), is(true));
        assertThat(d.containsValueKey("山田", "ヤマダ"), is(false));
        assertThat(d.getValue("やまだ"), contains("やまだ", "ヤマダ"));
        assertThat(d.getValue("ﾔﾏﾀﾞ"), contains("ﾔﾏﾀﾞ", "ヤマダ"));
        assertThat(d.getValue("abc"), contains("abc", "ＡＢＣ"));
        assertThat(d.getValue("山田").isEmpty(), is(true));
    }

    @Test
    void itaijiDummyMatchesNothing() throws Exception {
        DictIF d = DictItaijiDummy.newInstance();
        assertThat(DictItaijiDummy.newInstance(), sameInstance(d));
        assertThat(d.containsKey("髙"), is(false));
        assertThat(d.containsValueKey("髙", "高"), is(false));
        assertThat(d.getValue("髙"), nullValue());
        assertThat(d.getMaxKeyLen(), equalTo(0));
        assertThat(d.getMaxValLen(), equalTo(0));
        assertThat(d.isNormalized(), is(false));
    }
}
