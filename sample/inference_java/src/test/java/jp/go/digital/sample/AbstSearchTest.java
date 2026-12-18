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

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * AbstSearchのうち，DJLのエンジンやモデルを必要としない静的処理のテスト。
 */
@Tag("nodata")
class AbstSearchTest {

    private static final Map<String, Long> VOCAB = Map.of(
            AiModels.UNK, 0L,
            AiModels.PAD, 1L,
            AiModels.BOS, 2L,
            AiModels.EOS, 3L,
            "le", 4L,
            "chat", 5L);

    @Test
    void wrapsTokensWithBosAndEos() {
        assertEquals(List.of(2L, 4L, 5L, 3L), AbstSearch.toIndex(List.of("le", "chat"), VOCAB));
    }

    @Test
    void unknownTokensBecomeUnk() {
        assertEquals(List.of(2L, 4L, 0L, 5L, 3L), AbstSearch.toIndex(List.of("le", "chien", "chat"), VOCAB));
    }

    @Test
    void emptyInputYieldsOnlyBosAndEos() {
        assertEquals(List.of(2L, 3L), AbstSearch.toIndex(List.of(), VOCAB));
    }
}
