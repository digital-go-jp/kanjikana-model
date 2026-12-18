package jp.go.digital.kanjikana.core.executor.etc;

import jp.go.digital.kanjikana.core.Resources;
import jp.go.digital.kanjikana.core.executor.Output;
import jp.go.digital.kanjikana.core.executor.Response;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.anEmptyMap;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.sameInstance;

/**
 * バージョン応答（KanjiKanaVersion）のテスト。辞書・モデル不要
 */
@Tag("nodata")
class KanjiKanaVersionNoDataTest {

    @Test
    void execReturnsOkWithConfiguredVersion() {
        Output o = new KanjiKanaVersion().exec();
        assertThat(o.response, equalTo(Response.OK));
        assertThat(o.version, equalTo(Resources.getProperty(Resources.PropKey.VERSION)));
        assertThat(o.version, not(emptyOrNullString()));
        assertThat(o.result, notNullValue());
        assertThat(o.result.getAdditionalProperties(), anEmptyMap());
        assertThat(o.getAdditionalProperties(), anEmptyMap());
    }

    @Test
    void execReturnsNewOutputEachTime() {
        KanjiKanaVersion v = new KanjiKanaVersion();
        assertThat(v.exec(), not(sameInstance(v.exec())));
    }
}
