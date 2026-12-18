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

package jp.go.digital.kanjikana.api;

import jp.go.digital.kanjikana.core.Resources;
import jp.go.digital.kanjikana.core.executor.match.strategy.impl.StrategyBasic;
import jp.go.digital.kanjikana.core.executor.match.strategy.impl.StrategyEnsemble;
import jp.go.digital.kanjikana.core.executor.match.strategy.impl.StrategyOnlyAi;

import java.util.regex.Pattern;

/**
 * API契約テストの共通定義。
 * レスポンスの外形（キー順序・版番号）と、辞書・モデルの有無の判定を提供する。
 */
public final class ApiContractSupport {

    /** core の kanjikana.properties に定義された版番号。レスポンスの version に入る */
    public static final String VERSION = Resources.getProperty(Resources.PropKey.VERSION);

    private ApiContractSupport() {
    }

    /**
     * 共通エンベロープ {"response":...,"result":{...},"version":...} を、キー順序込みで照合する正規表現を返す。
     *
     * @param responseCodeRegex response に期待する値の正規表現
     * @return 本文全体に一致させる正規表現
     */
    public static Pattern envelope(String responseCodeRegex) {
        return Pattern.compile("^\\{\"response\":\"(" + responseCodeRegex + ")\",\"result\":\\{.*\\},\"version\":\""
                + Pattern.quote(VERSION) + "\"\\}$", Pattern.DOTALL);
    }

    /**
     * 指定したエンドポイントが使う判定ストラテジ（辞書・モデル）をロードできるかを返す。
     * ロードできない環境（辞書・モデル未配置）ではコントローラが E100 を返す。
     *
     * @param path /simple, /detail, /ai のいずれか
     * @return ロードできれば true
     */
    public static boolean matchModelsAvailable(String path) {
        if (!path.equals("/simple") && !path.equals("/detail") && !path.equals("/ai")) {
            throw new IllegalArgumentException("unknown path: " + path);
        }
        try {
            switch (path) {
                case "/simple" -> StrategyBasic.newInstance();
                case "/detail" -> StrategyEnsemble.newInstance();
                default -> StrategyOnlyAi.newInstance();
            }
            return true;
        } catch (Throwable e) {
            return false;
        }
    }
}
