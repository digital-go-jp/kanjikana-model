# 漢字カナ突合・生成エンジン 仕様書

[ドキュメント目次](../README.md)

本書は `core` モジュール（パッケージ `jp.go.digital.kanjikana.core`）のクラス単位の仕様である。公開リポジトリ（版 `2.0o`）のソースコードと `core/kanjikana.properties` に基づいて記載する。
全体の構成と確率計算の要点は [INTERNAL_SPEC.md](INTERNAL_SPEC.md)、モジュールの使い方は [modules/core.md](../modules/core.md)、利用者から見える仕様は [EXTERNAL_SPEC.md](EXTERNAL_SPEC.md)、クラス図・シーケンス図は [kanjikana_diagrams.md](../design/kanjikana_diagrams.md) を参照のこと。

---

## 1. 概要

本ライブラリは、日本語氏名とその読み（カタカナ）を多段のロジックで照合・生成するコアコンポーネント群を提供する。

- 漢字 ↔ カナの一致判定（辞書 / 外国人名 / 難読名 / 統計辞書 / AI / アンサンブル）
- 漢字 → カナの候補生成（Transformer の生成モデル）
- カナ → 漢字の候補生成（Transformer の生成モデル）
- アルファベット氏名 ↔ カタカナの整合性判定（ローマ字化と DP アライメント）
- 難読名（置き字 / 部分読み / 熟字訓 / 異体字）の判定
- 判定根拠（どのエンジン・辞書で一致したか）の出力
- CLI（バッチ）・REST API（`api/`）・MCP サーバ（`mcp-server/`）向けの JSON 互換出力

---

## 2. 構成レイヤ

| レイヤ | パッケージ | 代表クラス | 役割 |
|--------|-----------|-----------|------|
| 実行 | `executor`、`executor.match`、`executor.generate` | `KanjiKanaMatch`、`KanjiKanaMatchMain`、`Kanji2Kana`、`Kana2Kanji`、`OutputMaker` | 入力検証・タイムアウト・出力整形 |
| 戦略 (Strategy) | `executor.match.strategy(.impl)` | `StrategyExecutor`、`StrategyIF`、`AbstStrategy`、`AbstStrategyEnsemble`、`StrategyBasic`、`StrategyEnsemble` など | モデルの実行順序とグループ合議 |
| モデル (Model) | `model`、`model.impl` | `AbstModel`、`AbstWordModel`、`AbstCharModel` と各具象 | 判定の粒度（単語 / 文字）と、不一致部分の引き継ぎ |
| エンジン (Engine) | `engine` | `WordEngine`、`CharEngine`、`NandokuEngine`、`FWordEngine`、`AiWordEngine` など | 1 単位（単語・文字列）の一致判定 |
| AI 推論 | `engine.ai.generate`、`engine.ai.classify` | `BeamSearch`、`AiKanjiKanaEngine`、`AiKanaKanjiEngine`、`AiClassify` | Transformer による生成と 2 値分類 |
| 辞書 | `engine.dict`、`engine.dict.impl` | `DictIF`、`AbstDict`、`DictPool` と各実装 | 信頼 / 不信 / 統計 / 単漢字 / 異体字 / AsIs |
| 外国人名 | `engine.foreigner` | `Foreigner`、`Api`、`Aligner`、`Dp` | アルファベット ↔ カナのアライメントと判定 |
| ユーティリティ | `utils` | `Moji`、`KanjiKanaUtil`、`FJClassify`、`Probability` | 正規化・氏名分割・外国人名判定・確率 |
| 結果保持 | `engine`、`model` | `ResultEngineParts`、`ResultAttr`、`ModelData`、`ResultNoteMaker` | 部分一致の連結リストと根拠文字列 |
| 設定 | （ルート） | `Resources` | `kanjikana.properties` の読み込み |

---

## 3. 処理フロー（漢字カナ突合）

1. 入力検証：`KanjiKanaMatch.exec` は漢字が空なら `E001`、カナが空なら `E002` を返す。
2. タイムアウト：Guava の `SimpleTimeLimiter` で `TIMEOUT_SECOND` 秒（既定 1200）に制限し、超過時は `E101` を返す。
3. 正規化：`StrategyExecutor.run` が漢字・カナそれぞれに `Moji.normalize_basic(String)` を適用する。
4. 氏名の分割：`KanjiKanaUtil.kanji_split` で漢字側を旧姓 `［］`・別名 `（）`・アルファベット併記 `＿` ごとに分割し、組ごとに `StrategyIF.modelCheck` を実行する。いずれかの組が一致した時点で終了する。
5. モデルの実行：
   - 単語モデル（`AbstWordModel`）は全角スペース区切りで漢字とカナの単語数が一致する場合に単語単位で判定する。
   - 前段のモデルの結果を引き継ぎ、`NOT_FOUND` の部分だけを再判定する。
   - 文字モデル（`AbstCharModel`）は不一致部分を連結し、文字単位で再判定する。
6. エンジンの判定（[6 章](#6-モデルとエンジン)）：
   - 辞書：`WordEngine.check`、`CharEngine.check`（先頭からの最長一致と再帰）
   - 異体字：`AbstEngine.replace_itaiji`、`WordEngine` の異体字探索
   - 外国人名：`Foreigner.run` が返す判定コードの末尾が `0` なら一致
   - 難読名：`NandokuEngine`（読み候補表の探索と置き字）
   - AI：`AiWordEngine` / `AiCharEngine` が `FJClassify.isForeigner` でアルファベット氏名を 2 値分類、それ以外を生成モデル（`BeamSearch`）に振り分ける
7. 結果は `ResultEngineParts` の連結リスト（`OK` / `NOT_FOUND`）として `ModelData` に保持し、確率から `ModelStatus` を決める（[11 章](#11-確率と-status)）。
8. アンサンブル系の戦略では、グループごとの `ModelData` を `ModelData.addEnsembleResult` で集約する。
9. `OutputMaker.exec(ModelData)` が `Output`（`response`、`result`、`version`）を作る。

---

## 4. 戦略 (Strategy)

すべて `newInstance()` で取得するシングルトンである。`setReliableModels` / `setUnReliableModels` は `isValidModel()` が偽のモデル（辞書が空など）を除外する。

| 戦略 | CLI の `--strategy` | 構成 |
|------|--------------------|------|
| `StrategyBasic` | `BASIC` | `AsIsWordModel` → `IReliableWordModel` → `FWordModel` → `FCharModel` → `INandokuWordModel` → `AsIsCharModel` を順に実行し、最初に一致したものを採用 |
| `StrategyEnsemble` | `ENSEMBLE` | `StrategyBasic` で不一致なら、辞書・統計・AI の 3 グループを実行 |
| `StrategyClassifyEnsemble` | `CLASSIFY_ENSEMBLE` | AI グループを 2 値分類モデルに置き換えたもの |
| `StrategyGenerateEnsemble` | `GENERATE_ENSEMBLE` | AI グループを生成モデルに置き換えたもの |
| `StrategyUnReliable` | `UNRELIABLE` | 簡易判定なしで辞書・統計・生成の 3 グループ |
| `StrategyOnlyDict` | `ONLY_DICT`（既定） | `IReliableWordModel`、`FWordModel`、`INandokuWordModel`、`IDictWordModel`、`FCharModel`、`IDictCharModel` |
| `StrategyOnlyStatistics` | `ONLY_STAT` | `IDictStatisticsModel` |
| `StrategyOnlyAi` | なし（列挙値 `ONLY_AI` はあるが CLI の選択肢にない） | `IAiWordModel`、`IAiCharModel` |
| `StrategyOnlyAiGenerate` | `ONLY_AI_GENERATE` | `IAiGenerateWordModel`、`IAiGenerateCharModel` |
| `StrategyOnlyAiClassify` | `ONLY_AI_CLASSIFY` | `IAiClassifyWordModel`、`IAiClassifyCharModel` |

REST API（`api/`）と MCP サーバ（`mcp-server/`）は、簡易に `StrategyBasic`、詳細に `StrategyEnsemble`、AI に `StrategyOnlyAi` を使う。

`AbstStrategyEnsemble.modelCheck` の手順は次のとおりである。

1. `simpleModelCheck` で簡易モデル（`setReliableModels` で登録したもの）を順に実行し、一致すれば終了する。`StrategyOnly*` と `StrategyUnReliable` はこの段階を常に不一致として飛ばす。
2. グループごとに `ModelData` を複製し、グループ内のモデルを順に実行する。一致したらそのグループを打ち切る。
3. 引き継いだ結果で不一致だったグループは、結果を破棄して最初から再実行する（例：`大　阪府` を `大阪府` として文字単位で判定し直す）。
4. グループの結果を `addEnsembleResult` で追加し、グループ確率の平均が `STRATEGY_EnsembleOkUnderLimit`（0.5）以上なら `ModelStatus.OK` とする。
5. `isModelOk` で最終判定する。`StrategyEnsemble` / `StrategyClassifyEnsemble` は 4 の結果を使い、その他は「一致したグループ数 / グループ数」が 0.5 以上なら一致とする。

---

## 5. モデル

モデル名の `I` 接頭辞は、異体字辞書（`DictItaiji`）で漢字を置換して判定することを表す。辞書名の `Normalized` は `Moji.normalize` で正規化した辞書である。

| モデル | 粒度 | エンジン | 辞書 / 推論 |
|--------|------|---------|-------------|
| `AsIsWordModel` / `AsIsCharModel` | 単語 / 文字 | `WordEngine` / `CharEngine` | `DictAsIsNormalized` |
| `ReliableWordModel` / `IReliableWordModel` | 単語 | `WordEngine` | `DictAsIsNormalized`、`DictReliableNormalized`、`DictTankanjiNormalized` |
| `DictWordModel` / `IDictWordModel` | 単語 | `WordEngine` | 上記 + `DictUnReliableNormalized` |
| `DictCharModel` / `IDictCharModel` | 文字 | `CharEngine` | `IDictCharModel` は `DictReliableNormalized`、`DictUnReliableNormalized`、`DictTankanjiNormalized` |
| `DictStatisticsModel` / `IDictStatisticsModel` | 単語 | `WordEngine` | `DictAsIsNormalized`、`DictStatisticsNormalized` |
| `FWordModel` / `FCharModel` | 単語 / 文字 | `FWordEngine` / `FCharEngine` | `Foreigner` |
| `NandokuWordModel` / `NandokuCharModel` / `INandokuWordModel` / `INandokuCharModel` | 単語 / 文字 | `NandokuEngine` | `DictAsIs`、`DictTankanji` |
| `AiWordModel` / `IAiWordModel`、`AiCharModel` / `IAiCharModel` | 単語 / 文字 | `AiWordEngine` / `AiCharEngine` | 生成と 2 値分類の振り分け |
| `AiGenerateWordModel` / `IAiGenerateWordModel`、`AiGenerateCharModel` / `IAiGenerateCharModel` | 単語 / 文字 | `AiGenerateWordEngine` / `AiGenerateCharEngine`（`AiGenerateCharModel` は `AiCharEngine`） | 生成モデル |
| `AiClassifyWordModel` / `IAiClassifyWordModel`、`AiClassifyCharModel` / `IAiClassifyCharModel` | 単語 / 文字 | `AiClassifyWordEngine` / `AiClassifyCharEngine` | 2 値分類モデル |

`AiWordModel`、`AiGenerateWordModel`、`DictCharModel` などはエンジンをコンストラクタで受け取り、`I*` の派生クラスが具体的なエンジンを渡す。`Ai*` 系のモデルは `isAiModel()` が真であり、確率の扱いが異なる（[11 章](#11-確率と-status)）。

---

## 6. モデルとエンジン

| エンジン | 継承 | 判定方法 |
|---------|------|---------|
| `WordEngine` | `AbstEngine` | 辞書の照合（`check_dict`）と異体字の置換探索（`check_itaiji`）。漢字の文字数がカナの文字数 + `SKIP_KANJI_GE_KANA_DIFF`（既定 2）より多い場合は照合しない（英数字のみの場合を除く） |
| `CharEngine` | `AbstEngine`（内部に `WordEngine` を保持） | `check_long2short` で先頭から漢字・カナを長い順に縮めながら `WordEngine` で照合し、残りを再帰的に判定する。禁則文字（`Moji.isKinsoku`）の直前では区切らない |
| `NandokuEngine` | `AbstEngine` | 読み候補表 `YomiList[][]` を作り、カナ全体を被覆する組合せを探索する |
| `FWordEngine` | `AbstEngine` | `Foreigner.run` の判定コードで一致を判定する |
| `FCharEngine` | `FWordEngine` | 文字モデル用 |
| `AiGenerateWordEngine` | `AbstEngine` | 異体字を置換し、`AiKanjiKanaEngine` と `BeamSearch` で生成した候補のいずれかが `Moji.normalize` 後にカナと一致すれば一致 |
| `AiGenerateCharEngine` | `AiGenerateWordEngine` | 文字モデル用 |
| `AiClassifyWordEngine` | `AbstEngine` | 異体字を置換し、`AiClassify` で 2 値分類する。アルファベット氏名は `ClassifyEngEngine`、それ以外は `ClassifyJpnEngine` を使う |
| `AiClassifyCharEngine` | `AiClassifyWordEngine` | 文字モデル用 |
| `AiWordEngine` / `AiCharEngine` | `AbstEngine` | `FJClassify.isForeigner` が真なら 2 値分類、偽なら生成のエンジンに委譲する |

---

## 7. 辞書

| 辞書 | クラス | 正規化版 | 内容 |
|------|--------|---------|------|
| 信頼 | `DictReliable` | `DictReliableNormalized` | 信頼性の高い辞書（`DIC_RELIABLE`） |
| 不信 | `DictUnReliable` | `DictUnReliableNormalized` | 信頼性に劣る辞書（`DIC_UNRELIABLE`） |
| 統計 | `DictStatistics` | `DictStatisticsNormalized` | 頻度付き辞書（`DIC_STATISTICS`）。頻度が `DIC_STATISTICS_MINFREQ` 未満の読みは使わない |
| 単漢字 | `DictTankanji` | `DictTankanjiNormalized` | 単漢字の読み（`DIC_TANKANJI`） |
| 異体字 | `DictItaiji` | なし | 異体字 → 標準字の置換（`DIC_ITAIJI`） |
| AsIs | `DictAsIs` | `DictAsIsNormalized` | 辞書を持たず、漢字側とカナ側が同一の文字列（ひらがな・カタカナの氏名など）を一致とする |
| 異体字ダミー | `DictItaijiDummy` | なし | 異体字置換を行わないエンジン用 |

- `DictIF` は `containsKey`、`containsValueKey`、`getValue`、`getAttr`、`getMaxKeyLen`、`getMaxValLen`、`isNormalized` を定める。
- `DictAsIs`・`DictItaijiDummy` は `DictIF` を直接実装し、その他は `AbstDict` を継承する。
- `DictPool` は `DIC_POOL`（`dict_<版>.dat`）を逆シリアライズして辞書をメモリに保持する。`DictPoolMain` がこのファイルを作成する。
- 辞書のファイル形式と作成手順は [INTERNAL_SPEC.md](INTERNAL_SPEC.md) と [modules/dict.md](../modules/dict.md) を参照のこと。

---

## 8. AI 推論

| 項目 | 内容 |
|------|------|
| ライブラリ | DJL（PyTorch エンジン） |
| 生成モデル | `engine.ai.generate.GenerateEngine` の派生。encoder / decoder / generator / positional encoding / 埋め込みを別々の TorchScript として読み込む |
| 双方向 | 漢字→カナ：`AiKanjiKanaEngine`（`AI_*`）、カナ→漢字：`AiKanaKanjiEngine`（`AI_R_*`） |
| 語彙 | `WordIndex`（`AI_SRCVOCAB` / `AI_TGTVOCAB` など） |
| 探索 | `BeamSearch`（長さ正規化付き）、`GreedySearch` |
| 探索パラメタ | `SearchParam`：`AI_PM_MAXLEN`、`AI_PM_BEAMWIDTH`、`AI_PM_NBEST`、`AI_PM_PARALLEL_ENABLED`、`AI_PM_PARALLELISM` |
| 2 値分類モデル | `engine.ai.classify`：`ClassifyJpnEngine`（`AI_CLASSIFY_J*`）、`ClassifyEngEngine`（`AI_CLASSIFY_E*`）、`AiClassify`、`ClassifyResult` |

ビームのノード評価は次の式である（`BeamSearch.BeamSearchNode`）。

```text
eval = -logProb / ((5 + length) / 6)^alpha
```

`alpha` は 0.6（`BeamSearchNode` の既定値）である。`Kanji2Kana` / `Kana2Kanji` はビーム幅と出力数の両方に `n_best` を使う。

---

## 9. 外国人名照合

| ステップ | 処理 |
|----------|------|
| 1 | アルファベット側の正規化（全角空白で分割し、1 文字の語（イニシャル）を除外、半角小文字化） |
| 2 | カタカナ側の正規化（全角空白を `・` に置換し、`Romaji.k2k` で正規化） |
| 3 | `Api.awase` がカタカナをローマ字化し、`Aligner`（`Dp` の派生）で DP アライメントする |
| 4 | 7 桁の判定コード（`0` = 条件を満たす）を作り、末尾が `0` なら一致とする |

一致しない場合、語数が 4 未満なら語順を入れ替えた全順列（`ListPairs`）で再試行する。

---

## 10. 難読名ロジック (NandokuEngine)

| 要素 | 説明 |
|------|------|
| 読み候補表 | `YomiList[][]`：漢字の開始・終了位置ごとの読み候補（`initTable`） |
| 部分読み | 辞書の読みの任意の部分文字列（禁則文字を除く）も候補とする。完全な読みを優先する |
| 熟字訓 | 複数の漢字に対する 1 つの読みを辞書から採用する |
| 置き字 | そのままで不一致なら、漢字を 1 文字ずつ除いて再探索する。このとき部分読みは使わない |
| 異体字 | `getItaijiConved` で異体字を置換した読みも候補に加える |
| メモ化 | 漢字の部分文字列ごとの読み候補を `memo` に保持する |
| 成功条件 | カナ全体を読み候補の連結で被覆できること |
| 除外 | アルファベットを含む場合は不一致とする |

---

## 11. 確率と status

| 対象 | 確率 |
|------|------|
| 部分（`ResultEngineParts`）・AI 以外のモデル | `Probability.getModelProbability`：一致なら 1、不一致なら 0 |
| 部分・AI モデル | エンジンが設定した確率（生成はビームの確率、2 値分類は一致クラスの確率） |
| 1 つのモデルの結果 | `ModelData.calcModelProbability`：部分の確率の積 |
| モデルの判定 | `ModelData.setProbability`：確率が `STRATEGY_EnsembleOkUnderLimit`（0.5）以上なら `ModelStatus.OK` |
| アンサンブル | `ModelData.addEnsembleResult`：グループ確率の平均 |

`FWordEngine` は判定コードの `0` の割合から確率を計算して `ResultAttr` に入れるが、`FWordModel` は AI モデルではないため、モデルの確率には一致 1 / 不一致 0 が使われる。

出力の `status`（`StatusMatch`）は次のとおり決まる。

| 条件 | `status` |
|------|----------|
| アンサンブル結果なし（`StrategyBasic`、またはアンサンブル系で簡易判定が一致） | 一致なら `StatusMatch.OK` = 90、不一致なら `StatusMatch.NG` = 0 |
| アンサンブル結果あり | `Probability.modifyProb((int)(確率 × 100))`。`PROB_MIN` × 100（0）〜 `PROB_MAX` × 100（90）に丸める |

`StatusMatch.isOk` は `status` が `StatusMatch.THRESHOLD`（50）以上なら一致とする。

確率計算の経緯と配布 JAR との差異は [INTERNAL_SPEC.md](INTERNAL_SPEC.md) の「確率」を参照のこと。

---

## 12. 結果構造

### 12.1 `ResultEngineParts`

| フィールド | 内容 |
|-----------|------|
| `type` | `OK` / `NOT_FOUND` |
| `kanji` / `kana` | 対応する部分文字列 |
| `kanji_orig` / `kana_orig` と開始・終了位置 | 文字単位の判定で設定する元の文字列と位置（`setCharParams`） |
| `engine` / `dict` | 判定したエンジンと辞書 |
| `resultAttr` | `ResultAttr`（`getAttr()`） |
| `nextResult` / `prevResult` | 双方向の連結リスト |

### 12.2 `ResultAttr`

| フィールド | 内容 |
|-----------|------|
| `prob` | 確率 |
| `dictTypes` | 由来辞書名のリスト（`getDictNames()`） |
| `remarks` | 備考（AI の順位・確率、外国人名の判定コードなど） |

`toText()` は `<prob>:/<辞書名>/…/;<remarks>` を返す。

### 12.3 `ModelData`

| フィールド | 内容 |
|-----------|------|
| `kanji` / `kana` | 入力の原文 |
| `topResult` | `ResultEngineParts` の先頭 |
| `modelStatus` | `ModelStatus`（`OK` / `NG` / `E001` / `E002` / `E100`） |
| `model` | 最後に実行したモデル |
| `modelProbability` | モデルまたはアンサンブルの確率 |
| `ensembleResult` | グループごとの `ModelData` |

`getResult()` は根拠文字列（`notes`）を返す。

---

## 13. 出力仕様 (JSON)

### 13.1 突合

```json
{
  "response": "OK",
  "result": {
    "status": 90,
    "notes": "{true;渡辺;ワタナベ;WordEngine;DictReliableNormalized;<prob>:/<辞書名>/;}{...}"
  },
  "version": "2.0o"
}
```

`notes` の 1 ブロックは `ResultNoteMaker.getText` が作る次の書式である。

```text
{isOk;kanji;kana;engine;dict;<ResultAttr.toText()>}
```

アンサンブル結果がある場合は、末尾に `[<|モデル名|{...}{...}><|モデル名|{...}>...]` が続く。

### 13.2 生成

```json
{
  "response": "OK",
  "result": {
    "status": "OK",
    "kanji": ["山田", "山多"],
    "probability": [0.321, 0.152]
  },
  "version": "2.0o"
}
```

漢字→カナでは `kanji` の代わりに `kana` を出力する。候補がなければ `status` は `NG` である（`StatusGen`）。

---

## 14. 応答コード

`Response` の値は次のとおりである。

| コード | 意味 | 主な発生箇所 |
|--------|------|-------------|
| `OK` | 正常 | — |
| `E001` | 漢字が未設定、または漢字の列番号が不正 | `KanjiKanaMatch`、`Kanji2Kana`、`OutputMaker`（`ModelStatus.E001`） |
| `E002` | カナが未設定、またはカナの列番号が不正 | `KanjiKanaMatch`、`Kana2Kanji`、`OutputMaker`（`ModelStatus.E002`） |
| `E010` | `n_best` が 1〜10 の範囲外 | `Kanji2Kana`、`Kana2Kanji` |
| `E100` | 内部エラー | `api/` の Controller と `CustomErrorController`。`OutputMaker` は `ModelStatus.E100` も `E100` に変換するが、現在のソースで `ModelStatus.E100` を設定する箇所はない（`IDictCharModel` の該当処理はコメントアウト） |
| `E101` | タイムアウト | `KanjiKanaMatch`、`Kanji2Kana`、`Kana2Kanji` |
| `E404` | リソースが見つからない | `api/` の `CustomErrorController` |
| `E500` | アプリケーションエラー | `api/` の `CustomErrorController` |

---

## 15. 主な設定キー（`kanjikana.properties`）

| キー | 既定値 | 用途 |
|------|--------|------|
| `AI_PM_NBEST` / `AI_PM_BEAMWIDTH` / `AI_PM_MAXLEN` | 5 / 5 / 100 | ビームサーチのパラメタ |
| `AI_PM_PARALLEL_ENABLED` / `AI_PM_PARALLELISM` | True / 0 | ビームサーチの並列化 |
| `AI_PM_CACHE_SIZE` | 10000 | `BeamCache` / `GreedyCache` の容量（[17 章](#17-既知の制約と注意点)） |
| `DIC_STATISTICS_MINFREQ` / `DIC_STATISTICS_MAXFREQ` | 4 / 103 | 統計辞書の頻度の下限と上限 |
| `SKIP_KANJI_GE_KANA_DIFF` | 2 | `WordEngine` の早期打ち切り |
| `PROB_MAX` / `PROB_MIN` | 0.9 / 0.0 | `status` の上限と下限 |
| `STRATEGY_EnsembleOkUnderLimit` | 0.5 | モデル・アンサンブルの一致の下限 |
| `MODEL_DEFAULT` | 1 | `ResultAttr` の確率の既定値（1 − 値） |
| `TIMEOUT_SECOND` | 1200 | 1 件あたりのタイムアウト（秒） |
| `VERSION` | `${project.version}` | `Output.version` |

キーの一覧は `Resources.PropKey` と [modules/core.md](../modules/core.md) を参照のこと。

---

## 16. バッチ起動例

`$JAR` はコア JAR（`kanjikana_core-<版>-<ビルド日>-jar-with-dependencies.jar`）である。入手方法は [QUICKSTART.md](../QUICKSTART.md) を参照のこと。

```bash
# 突合
java -Xmx8192M -cp "$JAR" \
  jp.go.digital.kanjikana.core.executor.match.KanjiKanaMatchMain \
  --infile input.csv --outfile output.csv \
  --kanji_idx 1 --kana_idx 2 --sep csv --has_header true \
  --strategy ONLY_DICT --thread_num 1

# 漢字→カナ生成
java -Xmx8192M -cp "$JAR" \
  jp.go.digital.kanjikana.core.executor.generate.Kanji2KanaMain \
  --infile kanji.csv --outfile output.csv --kanji_idx 1 --n_best 5

# カナ→漢字生成
java -Xmx8192M -cp "$JAR" \
  jp.go.digital.kanjikana.core.executor.generate.Kana2KanjiMain \
  --infile kana.csv --outfile output.csv --kana_idx 2 --n_best 5
```

---

## 17. 既知の制約と注意点

| 項目 | 内容 |
|------|------|
| 英字の語順入替 | 語数が 4 以上の場合は行わない（組合せ爆発の回避） |
| 長い入力 | AI の生成は `AI_PM_MAXLEN` で打ち切る。処理全体は `TIMEOUT_SECOND` を超えると `E101` となる |
| 単語数の不一致 | 単語モデルは漢字とカナの単語数が異なると不一致とし、文字モデルに委ねる |
| 統計辞書 | 精度は `DIC_STATISTICS_MINFREQ` に依存する。統計辞書が空の場合、統計グループは `isValidModel()` で除外される |
| AI のキャッシュ | `BeamCache` / `GreedyCache`（`LRUCache`）は定義されているが、`engine.ai.generate.BeamSearch` / `GreedySearch` での利用はコメントアウトされている |
| 旧パッケージ | `engine.ai` 直下の `AiModels`、`AbstSearch`、`BeamSearch` などは、実行クラスから参照されていない（現在は `engine.ai.generate` を使う） |
| 未使用の抽象クラス | `engine.dict.Dict` を継承する辞書はない（各辞書は `AbstDict` を継承する） |

---

## 18. 拡張方針

| 要望 | 手順 |
|------|------|
| 辞書の追加 | `AbstDict` を継承して実装し、`kanjikana.properties` と `Resources.PropKey` にキーを追加し、モデルのコンストラクタでエンジンに渡す |
| 辞書の差し替え | `kanjikana.properties` のパスを変更し、`DictPoolMain` で `dict_<版>.dat` を再作成して再ビルドする |
| 戦略の追加 | `AbstStrategy` / `AbstStrategyEnsemble` を継承してモデル集合を構成し、`KanjiKanaMatchRunner.Strategy` に追加する |
| AI モデルの差し替え | `kanjikana.properties` の `AI_*` / `AI_R_*` / `AI_CLASSIFY_*` のリソースを差し替える |
| 探索パラメタ | `AI_PM_*` を調整する |
| 判定根拠の詳細化 | `ResultAttr` の `remarks` に情報を追加する |

---

## 19. テスト観点（例）

| 観点 | テスト例 |
|------|---------|
| 正規化 | 半角→全角 / 長音の揺れ / 濁点の結合 |
| 異体字 | 渡邉 と 渡辺、髙橋 と 高橋 |
| 外国人名 | `BILLY JOEL` と `ビリー ジョエル` |
| 難読名 | 心愛 と ココア、置き字 |
| 統計辞書 | `DIC_STATISTICS_MINFREQ` 未満の読みが除外されるか |
| AI | ビーム幅を変えたときの安定性、`n_best` の範囲外で `E010` |
| アンサンブル | グループ確率の平均と `status` の丸め（0〜90）、閾値 50 の境界 |

---

## 20. ライセンス

MIT License（[LICENSE](../../LICENSE)）である。ソースファイルには MIT License のヘッダー（Copyright デジタル庁）がある。
