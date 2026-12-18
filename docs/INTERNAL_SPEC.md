# 内部仕様

開発者向けの仕様です。利用者から見える仕様は [EXTERNAL_SPEC.md](EXTERNAL_SPEC.md)、各モデルのアルゴリズムは [MODEL.md](MODEL.md) を参照してください。
クラス単位の網羅的な仕様は [SPECIFICATION.md](SPECIFICATION.md) と [kanjikana_diagrams.md](kanjikana_diagrams.md)（Mermaid 図）にあります。モジュールごとの詳細は [modules/core.md](modules/core.md)、[modules/api.md](modules/api.md)、[modules/mcp.md](modules/mcp.md)、[modules/dict.md](modules/dict.md)、[modules/train.md](modules/train.md) にあります。
本書は、公開リポジトリの版 `2.0o`（`o` は公開できるデータだけで作った OSS 版を表します）のコードに照らして、全体を俯瞰できるように整理したものです。

## 1. 構成

### 1.1 モジュール

| モジュール | 技術 | 成果物 |
|-----------|------|--------|
| [core](../core) | Java 17、Maven、DJL 0.26.0（PyTorch エンジン）、Jackson、Log4j2、argparse4j、ICU4J | `kanjikana_core-<版>-<日付>-jar-with-dependencies.jar` |
| [api](../api) | Spring Boot 3.2.2。core の JAR をローカル Maven リポジトリに登録して参照 | `kanjikana_api-<版>-<日付>-jar-with-dependencies.jar`、Docker イメージ |
| [mcp-server](../mcp-server) | Spring Boot 4.0.0、Spring AI 2.0.0（MCP Server）。core の JAR を `system` スコープで同梱 | `kanjikana-mcp-server-1.0.0.jar` |
| [dict](../dict) | Python 3.11、Jupyter | `dict/data/data.<版>/*.json` |
| [train](../train) | Python 3.11、PyTorch | `train/model/…` の AI モデル（`.pt`、語彙、パラメータ） |

core は `jp.go.digital.kanjikana.core` 以下に次のパッケージを持ちます。

| パッケージ | 役割 |
|-----------|------|
| `executor` | 入口。`Output`（JSON）、`OutputMaker`、`Response`、`StatusMatch`、`StatusGen` |
| `executor.match` | 突合の入口（`KanjiKanaMatch`、`KanjiKanaMatchMain`、`KanjiKanaMatchRunner`） |
| `executor.match.strategy` | ストラテジの基底（`AbstStrategy`、`AbstStrategyEnsemble`、`StrategyExecutor`） |
| `executor.match.strategy.impl` | 各ストラテジ |
| `executor.generate` | 推計の入口（`Kanji2Kana`、`Kana2Kanji` と各 `Main`） |
| `executor.etc` | 版情報（`KanjiKanaVersion`） |
| `model`、`model.impl` | モデル。前段の結果を引き継ぎ、一致しなかった部分を再判定する |
| `engine` | 単位ごとの判定（辞書照合、AI、難読名、外国人） |
| `engine.dict`、`engine.dict.impl` | 辞書の読み込み、辞書プール、辞書の種類 |
| `engine.ai.generate` | 生成モデル（Transformer の Seq2Seq）の推論、ビームサーチ、貪欲探索 |
| `engine.ai.classify` | 2 値分類モデルの推論（v2.0 で追加） |
| `engine.foreigner` | 外国人（アルファベット氏名）の判定 |
| `utils` | 正規化（`Moji`）、氏名の分割（`KanjiKanaUtil`）、確率（`Probability`）、外国人判定（`FJClassify`）、ファイル入出力、LRU キャッシュ |
| `Resources` | `kanjikana.properties` の読み込み |

### 1.2 層構造

```mermaid
flowchart TB
    Main[KanjiKanaMatchMain / api の Controller / mcp-server の Tool] --> KKM[KanjiKanaMatch<br/>入力検証・タイムアウト管理]
    KKM --> SE[StrategyExecutor<br/>前処理・出力整形]
    SE --> ST[Strategy<br/>モデル列と合議]
    ST --> MD[Model<br/>単語 / 文字単位]
    MD --> EN[Engine<br/>辞書 / 外国人 / 難読名 / AI]
    EN --> DIC[(辞書 JSON / dict_版.dat)]
    EN --> AI[(AI モデル .pt)]
```

| 層 | 責務 | 代表クラス |
|----|------|-----------|
| ストラテジ | モデルの実行順と、複数グループの合議 | `StrategyBasic`、`StrategyEnsemble` |
| モデル | 判定の粒度（単語 / 文字）と、前段で一致しなかった部分の引き継ぎ | `AbstWordModel`、`AbstCharModel`、各 `*Model` |
| エンジン | 1 つの単位（単語・文字列）の一致判定 | `WordEngine`、`CharEngine`、`FWordEngine`、`NandokuEngine`、`AiGenerateWordEngine`、`AiClassifyWordEngine` |
| 辞書 / AI | データ | `DictReliable`、`DictItaiji`、`AiClassify` など |

モデル名の `I` 接頭辞（例 `IDictWordModel`）は、異体字辞書で漢字を置換して判定することを表します。

## 2. 突合の処理フロー

```mermaid
sequenceDiagram
    participant C as 呼び出し元
    participant K as KanjiKanaMatch
    participant S as StrategyExecutor
    participant G as Strategy
    participant M as Model / Engine
    C->>K: exec(kanji, kana)
    K->>K: 空なら E001 / E002
    K->>S: TIMEOUT_SECOND 以内で実行
    S->>S: 正規化 (Moji) と氏名の分割 (kanji_split)
    loop 分割した組ごと
        S->>G: modelCheck(modelData, kanji, kana)
        G->>M: 簡易モデルのモデルを順に実行
        alt 一致
            M-->>G: OK
        else 不一致 (詳細モデルのとき)
            G->>M: 辞書 / 統計 / AI の各グループを実行
            M-->>G: グループごとの確率
            G->>G: 確率の平均で判定
        end
    end
    S-->>K: ModelData
    K-->>C: Output (OutputMaker)
```

1. **入力検証**: `kanji` が空なら `E001`、`kana` が空なら `E002` を返します。
2. **タイムアウト**: Guava の `SimpleTimeLimiter` で 1 件の処理を `TIMEOUT_SECOND` 秒（既定 1200）に制限します。超過すると `E101` を返します。
3. **正規化**: `Moji.normalize_basic` で大文字化・全角化・ひらがな→カタカナ・濁点結合・長音統一・スペース統一を行います。`Moji.normalize` はこれに小書き文字の大書き化、全銀協で使えない文字の変換、全角大文字化を加えます。
4. **氏名の分割**: `KanjiKanaUtil.kanji_split` が、旧姓 `［］`、別名 `（）`、アルファベットと漢字の併記 `＿` を分割します（[EXTERNAL_SPEC.md](EXTERNAL_SPEC.md) の 2.2）。
5. **判定**: ストラテジが組ごとにモデルを実行します。いずれかの組が一致すれば全体が一致です。
6. **出力整形**: `OutputMaker` が `Output`（`response`、`result`、`version`）を作ります。

### 2.1 モデルとエンジンの動き

- 1 つのモデル内では、前の結果を引き継ぎ、一致しなかった部分だけを後続のエンジンで判定します。
- 結果は `ResultEngineParts` の連結リストです。部分ごとに、種別（`OK` / `NOT_FOUND`）、漢字側、カナ側、エンジン、辞書、確率と備考を持ちます。
- 単語モデル（`*WordModel`）は全角スペース区切りの単語単位、文字モデル（`*CharModel`）は一致しなかった部分を連結して文字単位で判定します。
- 詳細モデルで、引き継いだ結果が最終的に不一致だったグループは、結果を捨てて最初から（単語→文字の順で）再判定します。たとえば `大　阪府` は、`大`/`おお` が辞書にあっても `阪府`/`さかふ` がないため、いったん破棄して `大阪府` を文字単位で判定し直します。
- `WordEngine` は、英数字以外で漢字の文字数がカナの文字数より `SKIP_KANJI_GE_KANA_DIFF`（既定 2）を超えて多い組み合わせを、辞書照合せずに不一致とします。

## 3. ストラテジ

`StrategyIF#modelCheck(ModelData, kanji, kana)` を実装します。すべてシングルトン（`newInstance()`）です。

| ストラテジ（CLI 名） | 構成 | 最終判定 |
|-----------|------|----------|
| `StrategyBasic`（`BASIC`、簡易） | `AsIsWordModel`、`IReliableWordModel`、`FWordModel`、`FCharModel`、`INandokuWordModel`、`AsIsCharModel` を順に実行 | 最初に一致したモデル |
| `StrategyEnsemble`（`ENSEMBLE`、詳細） | `StrategyBasic` で不一致なら、グループ A（辞書）、B（統計）、C（AI）を実行 | グループの確率の平均 |
| `StrategyClassifyEnsemble`（`CLASSIFY_ENSEMBLE`） | 詳細モデルのグループ C を 2 値分類モデルに置き換え | グループの確率の平均 |
| `StrategyGenerateEnsemble`（`GENERATE_ENSEMBLE`） | 詳細モデルのグループ C を生成モデルだけにしたもの | 一致したグループの割合 |
| `StrategyUnReliable`（`UNRELIABLE`） | 簡易モデルを使わず A、B、C（生成）で判定 | 一致したグループの割合 |
| `StrategyOnlyDict` / `StrategyOnlyStatistics` / `StrategyOnlyAi` / `StrategyOnlyAiGenerate` / `StrategyOnlyAiClassify` | 各グループ単独（CLI 名は `ONLY_DICT`、`ONLY_STAT`、`ONLY_AI_GENERATE`、`ONLY_AI_CLASSIFY`。`ONLY_AI` は CLI では選べない） | 11 章を参照 |

各グループの中身は次のとおりです。

| グループ | モデル |
|----------|--------|
| A 辞書（`StrategyOnlyDict`） | `IReliableWordModel`、`FWordModel`、`INandokuWordModel`、`IDictWordModel`、`FCharModel`、`IDictCharModel` |
| B 統計（`StrategyOnlyStatistics`） | `IDictStatisticsModel` |
| C AI（`StrategyOnlyAi`） | `IAiWordModel`、`IAiCharModel`。内部で英字のみの氏名（`FJClassify.isForeigner`）は 2 値分類、それ以外は生成モデルに振り分ける |
| C 生成（`StrategyOnlyAiGenerate`） | `IAiGenerateWordModel`、`IAiGenerateCharModel` |
| C 分類（`StrategyOnlyAiClassify`） | `IAiClassifyWordModel`、`IAiClassifyCharModel` |

`setReliableModels` / `setUnReliableModels` は `isValidModel()` が偽のモデル（辞書が空など）を除外し、空になったグループは登録しません。OSS 版は統計辞書が空のため、B は構成から外れます。

### 3.1 詳細モデルの判定

`AbstStrategyEnsemble#modelCheck` の手順です。

1. 簡易モデル（`simpleModelCheck`）で一致なら終了します。
2. 不一致なら、グループごとに `ModelData` を複製してモデルを順に実行し、一致したらそのグループを打ち切ります。
3. 一致しなかったグループは、結果を捨てて再実行します（2.1 の 4 項目め）。
4. 各グループの結果を `ModelData#addEnsembleResult` で集め、グループの確率の平均が `STRATEGY_EnsembleOkUnderLimit`（0.5）以上なら一致とします（`ENSEMBLE`、`CLASSIFY_ENSEMBLE`）。
5. `GENERATE_ENSEMBLE`、`UNRELIABLE` と多くの `StrategyOnly*` は、一致したグループの数の割合（`okcnt / グループ数`）が 0.5 以上なら一致とします（`isModelOk`）。

## 4. 確率

v2.0 では、判定結果を 0〜1 の確率として扱います。

| 対象 | 確率 |
|------|------|
| 辞書などルールベースのモデル | `Probability.getModelProbability` で、部分が一致なら 1、不一致なら 0 |
| 外国人エンジン | 判定コードの成功桁の割合 `p` から、一致なら `0.5 + (PROB_MAX - 0.5) × p`、不一致なら `PROB_MIN + (0.5 - PROB_MIN) × p` |
| AI（生成） | ビームサーチで一致した候補の `exp(logProb)` |
| AI（2 値分類） | ソフトマックスの「一致」クラスの確率 |
| 統計辞書 | 頻度を `DIC_STATISTICS_MINFREQ - 1`（確率 0）〜 `DIC_STATISTICS_MAXFREQ`（確率 1）に写像（`DictProbs`） |
| 1 つのモデルの結果 | 部分ごとの確率の積（`ModelData#calcModelProbability`）。0.5 以上で一致 |
| 詳細モデル | グループごとの確率の平均 |
| 出力の `status` | `int(確率 × 100)` を `Probability.modifyProb` で `PROB_MIN`〜`PROB_MAX`（0〜90）に収めたもの。`StatusMatch.THRESHOLD`（50）以上が一致 |

辞書系モデルの部分の確率は 0 か 1 のため、辞書系だけで決まる場合のモデルの確率は「全部分が一致なら 1、そうでなければ 0」となり、`status` は 90 または 0 になります。
Length Normalization（Google NMT 方式）で部分の確率をまとめる `Probability.lengthNormalizedScore` はソースに残っていますが、コメントアウトされており使われていません。

## 5. AI 推論

DJL（PyTorch エンジン）で、Python で学習して TorchScript に変換したモデルを読み込みます。`AbstAiEngine` は JAR 内の `.pt` を一時ファイルへコピーしてから読み込みます。

### 5.1 生成モデル（漢字→カナ、カナ→漢字）

| 項目 | 内容 |
|------|------|
| モデル | Transformer の Seq2Seq。エンコーダ、デコーダ、ジェネレータ、位置エンコーディング、入出力の埋め込みを別ファイルで読み込む |
| 語彙 | 文字単位。特殊トークン `<bos>`、`<eos>`、`<unk>`、`<pad>` |
| 探索 | `BeamSearch`（長さ正規化つき、既定）、`GreedySearch` |
| 設定 | `AI_PM_NBEST`（5）、`AI_PM_BEAMWIDTH`（5）、`AI_PM_MAXLEN`（100）。`AI_PM_PARALLEL_ENABLED`、`AI_PM_PARALLELISM` は読み込まれるが、ビームをバッチで推論する現在の `BeamSearch` では使われない |
| ビームの評価値 | `-logProb / ((5 + length) / 6)^0.6` |
| 突合での使い方 | 漢字を入力して上位 `n` 件のカナを生成し、正規化後に入力のカナと一致する候補があれば一致 |

### 5.2 2 値分類モデル（v2.0）

| 項目 | 内容 |
|------|------|
| 入力 | `漢字_カナ`（`_` で連結）を文字単位でエンコードし、`<bos>`、`<sep>`、`<eos>` と `<pad>` で `max_len` に揃える |
| 出力 | 2 クラスのロジット。ソフトマックスの「一致」の確率を返す。0.5 以上で一致 |
| 使い分け | 日本人用（`ai_j`）と外国人（アルファベットのみ）用（`ai_e`）の 2 モデル |
| 例外 | 漢字側またはカナ側が空のときは 0 を返す |
| クラス | `AiClassify`、`ClassifyJpnEngine`、`ClassifyEngEngine`（シングルトン） |

AI の入力は異体字辞書で置換した漢字を使います（`I` 接頭辞のモデル）。

## 6. 辞書

### 6.1 種類

| 辞書 | ファイル | クラス | 内容 |
|------|----------|--------|------|
| 高信頼度（reliable） | `reliable_<版>.json` | `DictReliable[Normalized]` | OSS 辞書（canna、freewnn、ipadic、kakasi、mozc、neologd、skk）の漢字とカナのペア |
| 低信頼度（unreliable） | `unreliable_<版>.json` | `DictUnReliable[Normalized]` | Wikipedia から抽出した人名のペア |
| 単漢字（tankanji） | `tankanji_<版>.json` | `DictTankanji[Normalized]` | 1 文字とその読み（OSS 辞書、MJ 文字情報） |
| 異体字（itaiji） | `itaiji_<版>.json` | `DictItaiji` | 異体字と代表字 |
| 統計（statistics） | `statistics_<版>.json` | `DictStatistics[Normalized]` | 漢字とカナの組の出現数。OSS 版では空 |
| AsIs | なし | `DictAsIs[Normalized]` | カナ・ひらがな・英字の同一表記の許容 |
| 外国人 | `foreigner/ja_en.dic` | `Foreigner` | 日本語（ローマ字表記）と英語表記の部分対応表 |

`Normalized` は、辞書のカナと漢字を読み込み時に `Moji.normalize` で正規化する版です。`DictItaijiDummy` は異体字置換を無効化するときの代替です。

### 6.2 ファイル形式

1 つの見出しに複数の読みを持ちます（1:N）。`dics` は由来です。

```json
{
  "渡邊": {
    "ワタナベ": { "dics": ["ipadic", "mozc"] }
  }
}
```

| 辞書 | 形式 |
|------|------|
| 姓名・単漢字（reliable、unreliable、tankanji） | `{漢字: {カナ: {"dics": [由来…]}}}` |
| 異体字 | `{異体字: {代表字: {"dics": [由来…]}}}`。異体字は多対 1。代表字の選び方は [modules/dict.md](modules/dict.md) の 7 章を参照 |
| 統計 | `{漢字: {カナ: {"freq": 出現数, "dics": ["statistics"]}}}` |

姓名辞書の漢字は、異体字辞書で代表字に置換して登録します。たとえば `渡邊` と `渡辺` はどちらも `渡辺` として 1 つにまとまります。

### 6.3 読み込み

- 起動時間を短縮するため、辞書をあらかじめ Java のオブジェクトとしてシリアライズした `dict_<版>.dat`（`DIC_POOL`）を `DictPool` が読み込みます。
- `.dat` は `DictPoolMain` で作ります。辞書 JSON を更新したら再作成が必要です。
- プールにない辞書は JSON を Jackson で読み込みます。JSON は大きいため、読み込みに大量のヒープを使います。

### 6.4 作成

辞書は [../dict](../dict) のノートブックで作ります。全体の流れは次のとおりです（詳細は [modules/dict.md](modules/dict.md)、[dict/README.md](../dict/README.md)）。

```text
dictionary.ipynb  OSS 辞書と Wikipedia を取得・抽出   → oss_o.json、tankanji_o.json、itaiji_o.json、seimei_o.json
itaiji.ipynb      異体字の収集と代表字の選定        → itaiji_o.json
statistics.ipynb  空の統計辞書を作成                → statistics_o.json
replace.ipynb     異体字を代表字に置換              → *2_o.json
merge.ipynb       reliable / unreliable などを配置   → data/data.2.0o/*_2.0o.json
```

成果物は `dict/data/data.<版>/` に置きます（Git 管理外）。OSS 版（`<版>o`）は、公開できるデータだけで作った辞書です。

## 7. 設定

設定のひな形は [../core/kanjikana.properties](../core/kanjikana.properties) です。ビルド用ノートブック [../core/build.ipynb](../core/build.ipynb) が `${project.version}` を版に置き換えて `core/src/main/resources/kanjikana.properties` に書き出します。
`Resources` は**クラスパス上のリソースとして読み込む**ため、変更するには JAR の再作成が必要です。

| キー | 既定 | 内容 |
|------|------|------|
| `AI_CLASSIFY_J` / `_PARAM` / `_VOCAB` | `/ai_j/model_scripted_j_<版>.pt` ほか | 日本人用の 2 値分類モデル、パラメータ、語彙 |
| `AI_CLASSIFY_E` / `_PARAM` / `_VOCAB` | `/ai_e/…` | 外国人用の 2 値分類モデル |
| `AI_ENCODER`、`AI_DECODER`、`AI_GENERATOR`、`AI_POSENC`、`AI_SRCEMB`、`AI_TGTEMB`、`AI_PARAMS`、`AI_SRCVOCAB`、`AI_TGTVOCAB` | `/ai/…` | 漢字→カナの生成モデル |
| `AI_R_*` | `/ai_r/…` | カナ→漢字の生成モデル |
| `AI_PM_NBEST` | 5 | 突合に使う上位候補数 |
| `AI_PM_BEAMWIDTH` | 5 | ビーム幅 |
| `AI_PM_MAXLEN` | 100 | 生成の最大長 |
| `AI_PM_CACHE_SIZE` | 10000 | 探索のキャッシュ件数 |
| `AI_PM_PARALLEL_ENABLED` | True | ビームサーチの並列化（現在は未使用） |
| `AI_PM_PARALLELISM` | 0 | 並列数。0 は自動（現在は未使用） |
| `FOREIGNER_DIC` | `/foreigner/ja_en.dic` | 外国人モデルの対応表 |
| `DIC_UNRELIABLE`、`DIC_RELIABLE`、`DIC_ITAIJI`、`DIC_TANKANJI`、`DIC_STATISTICS` | `/dict/…_<版>.json` | 辞書 |
| `DIC_POOL` | `/dict_<版>.dat` | シリアライズ済みの辞書 |
| `DIC_STATISTICS_MINFREQ` | 4 | 統計辞書で採用する最小の出現数 |
| `DIC_STATISTICS_MAXFREQ` | 103 | 統計の確率を 1 とみなす出現数 |
| `SKIP_KANJI_GE_KANA_DIFF` | 2 | 辞書照合を打ち切る、漢字とカナの文字数の差 |
| `MODEL_DEFAULT` | 1 | 既定の最小確率（`1 - 値`）の計算に使う。モデル別の重み `MODEL_*` はコメントアウトされている |
| `PROB_MAX`、`PROB_MIN` | 0.9、0.0 | 確率の上限・下限（`status` の 90 / 0） |
| `STRATEGY_EnsembleOkUnderLimit` | 0.5 | 一致とみなす確率のしきい値 |
| `TIMEOUT_SECOND` | 1200 | 1 件の処理のタイムアウト（秒） |
| `VERSION` | `<版>`（`2.0o`） | 出力の `version` |

## 8. リソースの配置

```text
core/src/main/resources/
├── kanjikana.properties  ビルド時に生成
├── dict/                 辞書 JSON（reliable、unreliable、itaiji、tankanji、statistics）
├── dict_<版>.dat         シリアライズ済みの辞書
├── foreigner/ja_en.dic   外国人モデルの対応表
├── ai/                   漢字→カナ（生成）
├── ai_r/                 カナ→漢字（生成）
├── ai_j/                 日本人用の 2 値分類
└── ai_e/                 外国人用の 2 値分類
```

Git で管理しているのは `foreigner/ja_en.dic` だけです。辞書と AI モデルはサイズが大きいため Git 管理外で、ビルド時に `dict/`・`train/` の成果物をコピーして JAR に含めます。

## 9. ビルドとリリース

| 作業 | 方法 |
|------|------|
| core のビルド | [../core/build.ipynb](../core/build.ipynb)。リソース配置、`pom.xml.template` から `pom.xml` を生成、`mvn clean compile assembly:single`、`DictPoolMain` で `.dat` を作成して再ビルド、`core/lib/` へ移動（[modules/core.md](modules/core.md) の 5 章） |
| core の実行例 | [../core/execute.ipynb](../core/execute.ipynb)、[../core/run.sh](../core/run.sh) |
| API のビルド | [../api/build.ipynb](../api/build.ipynb)。core の JAR を `mvn install:install-file` でローカル Maven リポジトリに登録し、`pom.xml.template` から `pom.xml` を生成してビルド |
| API の起動 | [../api/execute.ipynb](../api/execute.ipynb)。`Dockerfile.template` から `Dockerfile` を生成し、`docker build` と `docker run -p 127.0.0.1:8080:8080` を実行。イメージは Amazon Linux 2023、Amazon Corretto 21、`-Xmx8192M`（[api/README.md](../api/README.md)） |
| MCP サーバ | [mcp-server/README.md](../mcp-server/README.md)、[modules/mcp.md](modules/mcp.md) |
| Javadoc | `mvn javadoc:javadoc`（core は [../core/execute.ipynb](../core/execute.ipynb)、api は [../api/build.ipynb](../api/build.ipynb) で実行） |
| 辞書の更新 | [../dict](../dict) のノートブックを実行し、版のディレクトリへ出力（6.4） |
| モデルの更改 | [../train](../train) で学習し、[conv_scripted.py](../train/conv_scripted.py) で TorchScript に変換（[modules/train.md](modules/train.md)） |

リリースには CycloneDX 形式の SBOM を添付します。SBOM はライセンスの記録と脆弱性のトラッキングに使います。タグのソースから `cyclonedx-bom` で、ソース全体の SBOM とリンクされるモジュールの SBOM を生成します。

テストは `core/src/test` にあり、`engine`、`model`、`executor`、`utils` ごとに JUnit 5 で書かれています。辞書と AI モデルを使うテストは、リソースが配置されていないと動きません。api のテストは `api/src/test`（`DetailControllerTest`）にあります。

## 10. セキュリティ

| 観点 | 現状と留意点 |
|------|-------------|
| 入力の検証 | `kanji`、`kana` の空チェックと、推計の候補数（1〜10）の範囲チェックのみ。長さや文字種の上限はない。外部公開時はゲートウェイ側で長さを制限する |
| 認証・認可 | api、mcp-server ともにない。api は `docker run` で、mcp-server は `server.address=127.0.0.1` で、ループバックにだけ公開する。外部公開には認証・認可、TLS、レート制限を別途設計する |
| CORS | api の各 Controller は `@CrossOrigin` で全オリジンを許可する。外部公開時は許可するオリジンを限定する |
| ログ | api の Controller は `logger.debug` で `kanji` と `kana`（個人情報）を出力し、[api/conf/log4j2.xml](../api/conf/log4j2.xml) の root レベルは `debug`。本番のログレベルは `debug` にしない。`notes` にも氏名が入る |
| デバッグ用エンドポイント | api の `/debug` は意図的に例外を発生させる。本番では公開しない |
| 外部通信 | core は外部へ通信しない。ただし DJL が初回に PyTorch のネイティブライブラリを `~/.djl.ai` にダウンロードする。閉域では事前に取得する |
| ファイルの扱い | 辞書の作成でダウンロードしたアーカイブを展開する。展開先のパスとサイズを確認する |
| 秘密情報 | 認証情報をソース・テストデータ・ログに書かない |

## 11. 既知の課題

ソースの読解で見つけた、本書の範囲の課題です。修正はしていません。

| 内容 | 場所 |
|------|------|
| `--has_header` の既定値は `true` のため、ヘッダのない入力で `--has_header false` を省略すると 1 行目のデータが欠落する | `KanjiKanaMatchMain` |
| `--strategy` の `choices` に `ONLY_AI` がなく、指定できない | `KanjiKanaMatchMain` |
| `AbstStrategyEnsemble` の `okcnt` はシングルトンのインスタンス変数のため、`--thread_num` が 2 以上だとスレッド間で値が混ざる恐れがある | `AbstStrategyEnsemble` |
| `DictPoolMain` が保存するキー（`<リソース>_<正規化>`）と `DictPool.load` が探すキー（`<リソース>_<正規化>_<最小頻度>`）の形式が異なり、プールが使われていない可能性がある（未検証） | `DictPoolMain`、`DictPool` |
| `Response.E010` のメッセージは「0 to 10」だが、実際の範囲は 1〜10 | `Response`、`Kanji2Kana`、`Kana2Kanji` |
| `StrategyEnsemble` のコメントに「Classify を追加」とあるが、構成は `StrategyOnlyAi`（内部で分類・生成を切り替え）。分類のみの構成は `StrategyClassifyEnsemble` | `StrategyEnsemble` |
| `IAiClassify*Model` が `AiGenerate*Model` を継承しており、クラス名と継承元が合っていない（エンジンは分類用を使う） | `model.impl` |
| 詳細モデルの根拠に出る `rank:…;Probability:…` で、1 を超える値が出ることがある（実行時の観測。原因は未特定） | `AiGenerateWordEngine` が出力する備考 |
| [core/execute.ipynb](../core/execute.ipynb) の引数説明が古い（存在しない引数・ストラテジ名を記載）。正しい引数は [core/README.md](../core/README.md) を参照 | `core/execute.ipynb` |
