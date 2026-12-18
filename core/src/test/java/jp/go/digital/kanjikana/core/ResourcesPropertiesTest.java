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

package jp.go.digital.kanjikana.core;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;

/**
 * kanjikana.properties の業務上重要な設定値のテスト
 */
@Tag("nodata")
class ResourcesPropertiesTest {

    @Test
    void probabilityAndThresholdSettings() {
        assertThat(Resources.getProperty(Resources.PropKey.PROB_MAX), equalTo("0.9"));
        assertThat(Resources.getProperty(Resources.PropKey.PROB_MIN), equalTo("0.0"));
        assertThat(Resources.getProperty(Resources.PropKey.MODEL_DEFAULT), equalTo("1"));
        assertThat(Resources.getProperty(Resources.PropKey.STRATEGY_EnsembleOkUnderLimit), equalTo("0.5"));
    }

    @Test
    void runtimeSettings() {
        assertThat(Resources.getProperty(Resources.PropKey.VERSION), equalTo("2.0o"));
        assertThat(Resources.getProperty(Resources.PropKey.TIMEOUT_SECOND), equalTo("1200"));
        assertThat(Resources.getProperty(Resources.PropKey.FOREIGNER_DIC), equalTo("/foreigner/ja_en.dic"));
        assertThat(Resources.getProperty(Resources.PropKey.DIC_STATISTICS_MINFREQ), equalTo("4"));
        assertThat(Resources.getProperty(Resources.PropKey.DIC_STATISTICS_MAXFREQ), equalTo("103"));
    }

    @Test
    void searchParameters() {
        assertThat(Resources.getProperty(Resources.PropKey.AI_PM_NBEST), equalTo("5"));
        assertThat(Resources.getProperty(Resources.PropKey.AI_PM_BEAMWIDTH), equalTo("5"));
        assertThat(Resources.getProperty(Resources.PropKey.AI_PM_MAXLEN), equalTo("100"));
        assertThat(Resources.getProperty(Resources.PropKey.AI_PM_PARALLELISM), equalTo("0"));
    }

    @Test
    void modelWeightFallsBackToDefault() {
        assertThat(Resources.getModelProperty("FWordModel"), equalTo("1"));
        assertThat(Resources.getModelProperty("UnknownModel"), equalTo("1"));
    }

    @Test
    void commentedOutModelKeysAreUndefined() {
        assertThat(Resources.getProperty(Resources.PropKey.MODEL_AICHAR), nullValue());
    }
}
