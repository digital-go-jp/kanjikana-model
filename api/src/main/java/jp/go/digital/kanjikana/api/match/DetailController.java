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


import jp.go.digital.kanjikana.core.executor.Output;
import jp.go.digital.kanjikana.core.executor.OutputMaker;
import jp.go.digital.kanjikana.core.executor.Response;
import jp.go.digital.kanjikana.core.executor.match.KanjiKanaMatch;
import jp.go.digital.kanjikana.core.executor.match.strategy.impl.StrategyEnsemble;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 漢字姓名とカナ姓名がマッチしているかどうかを判定するインターフェース
 * 詳細モデル
 *
 * 簡易モデルで一致しなかった場合は、辞書・統計・AIモデルの結果を集約して一致度を算出する。
 *
 * <p>入力</p>
 * <pre>{@code
 * /detail?kana=ヤマダ　タロウ&kanji=山田　太郎
 * kana: 入力するカナ姓名
 * kanji: 入力する漢字姓名
 * }
 * </pre>
 * <p>出力</p>
 * <pre>{@code
 * {
 *     "response": "OK",
 *     "result": {
 *         "status": 90
 *     },
 *     "version": "1.1"
 *   }
 *
 *   response: OK or EXXX
 *   result.status: 漢字姓名とカナ姓名の一致度。本リポジトリの設定では0〜90で、50以上を一致と判定する。
 *   }
 * </pre>
 */
@RestController
public class DetailController {
    private static final Logger logger = LogManager.getLogger(DetailController.class);


    @RequestMapping(value = "/detail", method = RequestMethod.GET)
    @CrossOrigin
    public Object detail(@RequestParam(value = "kanji", defaultValue = "") String kanji, @RequestParam(value = "kana", defaultValue = "") String kana, @RequestParam(value = "debug", defaultValue = "") String debug) {

        try {
	        logger.debug("DetailController;kanji="+kanji+",kana="+kana);
            Response validation = KanjiKanaMatch.validateInput(kanji, kana);
            if (validation != Response.OK) {
                Output o = new Output();
                o.response = validation;
                return o;
            }
            KanjiKanaMatch match = new KanjiKanaMatch(StrategyEnsemble.newInstance());
            Output o = match.exec(kanji, kana);
            if(debug.isEmpty()){
                o.result.getAdditionalProperties().remove(OutputMaker.ADDITIONAL_KEY_NOTES);
            }
            return o;
        } catch (Exception e) {
            e.fillInStackTrace();
            logger.fatal(e);
            Output o = new Output();
            o.response = Response.E100;
            return o;
        }
    }
}
