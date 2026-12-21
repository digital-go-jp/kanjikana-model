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

package jp.go.digital.kanjikana.api.match;

import jp.go.digital.kanjikana.api.ApiContractSupport;
import jp.go.digital.kanjikana.core.executor.match.strategy.StrategyIF;
import jp.go.digital.kanjikana.core.executor.match.strategy.impl.StrategyBasic;
import jp.go.digital.kanjikana.core.executor.match.strategy.impl.StrategyEnsemble;
import jp.go.digital.kanjikana.core.executor.match.strategy.impl.StrategyOnlyAi;
import jp.go.digital.kanjikana.core.model.ModelData;
import jp.go.digital.kanjikana.core.model.ModelStatus;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.stream.Stream;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 判定系コントローラ（/simple, /detail, /ai）の振る舞いを、判定ストラテジをモックして固定するテスト。
 * 辞書・モデルの有無に関わらず同じ結果になるため、入力検証（E001/E002）、debug による notes の扱い、
 * result.status の数値形式、ストラテジ初期化失敗時の E100 を検証できる。
 */
@Tag("nodata")
@SpringBootTest
@AutoConfigureMockMvc
class MatchControllersWithMockedStrategyTest {

    private static final String KANJI = "山田　太郎";
    private static final String KANA = "ヤマダ　タロウ";

    @Autowired
    private MockMvc mvc;

    static Stream<Arguments> endpoints() {
        return Stream.of(
                Arguments.of("/simple", StrategyBasic.class, (MockedStatic.Verification) StrategyBasic::newInstance),
                Arguments.of("/detail", StrategyEnsemble.class, (MockedStatic.Verification) StrategyEnsemble::newInstance),
                Arguments.of("/ai", StrategyOnlyAi.class, (MockedStatic.Verification) StrategyOnlyAi::newInstance));
    }

    private static String body(String response, String result) {
        return "{\"response\":\"" + response + "\",\"result\":" + result + ",\"version\":\"" + ApiContractSupport.VERSION + "\"}";
    }

    /** modelCheck で一致（OK）または不一致（NG、ModelData の既定値）を返すストラテジのモック */
    private static StrategyIF strategy(boolean matched) throws Exception {
        StrategyIF strategy = mock(StrategyIF.class);
        when(strategy.modelCheck(any(ModelData.class), anyString(), anyString())).thenAnswer(inv -> {
            if (matched) {
                inv.getArgument(0, ModelData.class).setStatus(ModelStatus.OK);
            }
            return matched;
        });
        return strategy;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("endpoints")
    void matchedReturnsStatus90WithoutNotes(String path, Class<?> cls, MockedStatic.Verification newInstance) throws Exception {
        StrategyIF strategy = strategy(true);
        try (MockedStatic<?> mocked = Mockito.mockStatic(cls)) {
            mocked.when(newInstance).thenReturn(strategy);
            mvc.perform(get(path).param("kanji", KANJI).param("kana", KANA))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(content().string(body("OK", "{\"status\":90}")));
        }
        // クエリの全角文字・全角スペースが UTF-8 で正しく復号されてコアに渡ること
        ArgumentCaptor<ModelData> captor = ArgumentCaptor.forClass(ModelData.class);
        verify(strategy, atLeastOnce()).modelCheck(captor.capture(), anyString(), anyString());
        assertEquals(KANJI, captor.getValue().getKanji());
        assertEquals(KANA, captor.getValue().getKana());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("endpoints")
    void unmatchedReturnsStatus0(String path, Class<?> cls, MockedStatic.Verification newInstance) throws Exception {
        StrategyIF strategy = strategy(false);
        try (MockedStatic<?> mocked = Mockito.mockStatic(cls)) {
            mocked.when(newInstance).thenReturn(strategy);
            mvc.perform(get(path).param("kanji", KANJI).param("kana", KANA))
                    .andExpect(status().isOk())
                    .andExpect(content().string(body("OK", "{\"status\":0}")));
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("endpoints")
    void anyNonEmptyDebugValueKeepsNotes(String path, Class<?> cls, MockedStatic.Verification newInstance) throws Exception {
        StrategyIF strategy = strategy(true);
        try (MockedStatic<?> mocked = Mockito.mockStatic(cls)) {
            mocked.when(newInstance).thenReturn(strategy);
            for (String debug : new String[]{"1", "0", "false"}) {
                mvc.perform(get(path).param("kanji", KANJI).param("kana", KANA).param("debug", debug))
                        .andExpect(status().isOk())
                        .andExpect(content().string(matchesPattern(ApiContractSupport.envelope("OK"))))
                        .andExpect(jsonPath("$.result", aMapWithSize(2)))
                        .andExpect(jsonPath("$.result.status").value(90))
                        .andExpect(jsonPath("$.result.notes").value(""));
            }
            mvc.perform(get(path).param("kanji", KANJI).param("kana", KANA).param("debug", ""))
                    .andExpect(status().isOk())
                    .andExpect(content().string(body("OK", "{\"status\":90}")));
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("endpoints")
    void missingKanjiReturnsE001BeforeMatching(String path, Class<?> cls, MockedStatic.Verification newInstance) throws Exception {
        StrategyIF strategy = strategy(true);
        try (MockedStatic<?> mocked = Mockito.mockStatic(cls)) {
            mocked.when(newInstance).thenReturn(strategy);
            mvc.perform(get(path).param("kana", KANA))
                    .andExpect(status().isOk())
                    .andExpect(content().string(body("E001", "{}")));
            mvc.perform(get(path).param("kanji", "").param("kana", ""))
                    .andExpect(status().isOk())
                    .andExpect(content().string(body("E001", "{}")));
            mocked.verifyNoInteractions();
        }
        verifyNoInteractions(strategy);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("endpoints")
    void missingKanaReturnsE002BeforeMatching(String path, Class<?> cls, MockedStatic.Verification newInstance) throws Exception {
        StrategyIF strategy = strategy(true);
        try (MockedStatic<?> mocked = Mockito.mockStatic(cls)) {
            mocked.when(newInstance).thenReturn(strategy);
            mvc.perform(get(path).param("kanji", KANJI).param("debug", "1"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(body("E002", "{}")));
            mocked.verifyNoInteractions();
        }
        verifyNoInteractions(strategy);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("endpoints")
    void strategyInitializationFailureReturnsE100(String path, Class<?> cls, MockedStatic.Verification newInstance) throws Exception {
        try (MockedStatic<?> mocked = Mockito.mockStatic(cls)) {
            mocked.when(newInstance).thenThrow(new IllegalStateException("model not found"));
            mvc.perform(get(path).param("kanji", KANJI).param("kana", KANA))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(content().string(body("E100", "{}")));
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("endpoints")
    void matchingExceptionReturnsE100(String path, Class<?> cls, MockedStatic.Verification newInstance) throws Exception {
        StrategyIF strategy = mock(StrategyIF.class);
        when(strategy.modelCheck(any(ModelData.class), anyString(), anyString())).thenThrow(new IllegalStateException("broken"));
        try (MockedStatic<?> mocked = Mockito.mockStatic(cls)) {
            mocked.when(newInstance).thenReturn(strategy);
            mvc.perform(get(path).param("kanji", KANJI).param("kana", KANA))
                    .andExpect(status().isOk())
                    .andExpect(content().string(body("E100", "{}")));
        }
    }
}
