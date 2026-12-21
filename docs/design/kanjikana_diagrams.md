# 漢字カナ突合・生成エンジン 図版集

[ドキュメント目次](../README.md)

本書は `core` モジュールの主要クラスと処理の流れを Mermaid で図示したものである。公開リポジトリ（版 `2.0o`）のソースコードに基づく。各クラスの仕様は [SPECIFICATION.md](../specifications/SPECIFICATION.md)、全体の構成は [INTERNAL_SPEC.md](../specifications/INTERNAL_SPEC.md) を参照のこと。
図は代表的なクラスとメソッドだけを示し、すべてを網羅するものではない。

- 1〜8：クラス図
- 9：フロー図（突合パイプライン）
- 10：シーケンス図（詳細モデルの突合）
- 11：難読名探索（`NandokuEngine`）のイメージ
- 12：AI ビームサーチ（`BeamSearch`）のイメージ

---

## 1. 上位レイヤ全体図（Strategy → Model → Engine → 辞書／AI）

```mermaid
classDiagram
    class StrategyIF {
      <<interface>>
      +modelCheck(modelData, kanji, kana) boolean
      +getModelList() List~ModelIF~
    }
    class ModelIF {
      <<interface>>
      +run(modelData) ModelData
      +run(kanji, kana, modelData) ModelData
      +isValidModel() boolean
      +isAiModel() boolean
    }
    class EngineIF {
      <<interface>>
      +check(kanji_part, kana_part) ResultEngineParts
      +isValidEngine() boolean
    }
    class DictIF {
      <<interface>>
    }

    class KanjiKanaMatch {
      -StrategyExecutor executor
      +exec(kanji, kana) Output
    }
    class StrategyExecutor {
      -StrategyIF strategy
      +run(kanji_str, kana_str) ModelData
      +exec(kanji_str, kana_str) Output
    }
    KanjiKanaMatch --> StrategyExecutor
    StrategyExecutor --> StrategyIF
    StrategyExecutor ..> OutputMaker

    StrategyIF <|.. AbstStrategy
    AbstStrategy <|-- StrategyBasic
    AbstStrategy <|-- AbstStrategyEnsemble
    AbstStrategyEnsemble <|-- StrategyEnsemble
    AbstStrategyEnsemble <|-- StrategyClassifyEnsemble
    AbstStrategyEnsemble <|-- StrategyGenerateEnsemble
    AbstStrategyEnsemble <|-- StrategyUnReliable
    AbstStrategyEnsemble <|-- StrategyOnlyDict
    AbstStrategyEnsemble <|-- StrategyOnlyStatistics
    AbstStrategyEnsemble <|-- StrategyOnlyAi
    AbstStrategyEnsemble <|-- StrategyOnlyAiGenerate
    AbstStrategyEnsemble <|-- StrategyOnlyAiClassify
    AbstStrategy --> ModelIF

    ModelIF <|.. AbstModel
    AbstModel <|-- AbstWordModel
    AbstModel <|-- AbstCharModel
    AbstModel --> EngineIF

    EngineIF <|.. AbstEngine
    AbstEngine <|-- WordEngine
    AbstEngine <|-- CharEngine
    AbstEngine <|-- NandokuEngine
    AbstEngine <|-- FWordEngine
    AbstEngine <|-- AiWordEngine
    AbstEngine <|-- AiCharEngine
    AbstEngine <|-- AiGenerateWordEngine
    AbstEngine <|-- AiClassifyWordEngine

    WordEngine --> DictIF
    NandokuEngine --> DictIF
    FWordEngine --> Foreigner
    AiGenerateWordEngine --> BeamSearch
    AiClassifyWordEngine --> AiClassify

    StrategyExecutor --> ModelData
    ModelData --> ResultEngineParts
    ResultEngineParts --> ResultAttr
    OutputMaker --> ModelData
    OutputMaker --> Output
```

---

## 2. モデル層

`I` 接頭辞のモデルは異体字辞書で漢字を置換して判定する。

```mermaid
classDiagram
    class AbstModel {
      <<abstract>>
      -EngineIF engine
      #getEngine() EngineIF
      #getTopResult(res) ResultEngineParts
      #getLastResult(res) ResultEngineParts
      #setStatus(modelData)
      #exec(kanji_item, kana_item, modelData)* ModelData
      #run_sub(kanji_str, kana_str)* ResultEngineParts
      +isValidModel() boolean
      +isAiModel() boolean
    }
    class AbstWordModel {
      <<abstract>>
      +exec(kanji_item, kana_item, modelData) ModelData
    }
    class AbstCharModel {
      <<abstract>>
      #reDoCheck(res) boolean
      -check(kanji_part, kana_part) ResultEngineParts
      +exec(kanji_item, kana_item, modelData) ModelData
    }
    AbstModel <|-- AbstWordModel
    AbstModel <|-- AbstCharModel

    AbstWordModel <|-- ReliableWordModel
    ReliableWordModel <|-- IReliableWordModel
    AbstWordModel <|-- DictWordModel
    DictWordModel <|-- IDictWordModel
    DictWordModel <|-- AsIsWordModel
    AbstWordModel <|-- DictStatisticsModel
    DictStatisticsModel <|-- IDictStatisticsModel
    AbstWordModel <|-- FWordModel
    AbstWordModel <|-- NandokuWordModel
    NandokuWordModel <|-- INandokuWordModel
    AbstWordModel <|-- AiWordModel
    AiWordModel <|-- IAiWordModel
    AbstWordModel <|-- AiGenerateWordModel
    AiGenerateWordModel <|-- IAiGenerateWordModel
    AiGenerateWordModel <|-- IAiClassifyWordModel
    AbstWordModel <|-- AiClassifyWordModel

    AbstCharModel <|-- DictCharModel
    DictCharModel <|-- IDictCharModel
    DictCharModel <|-- AsIsCharModel
    AbstCharModel <|-- FCharModel
    AbstCharModel <|-- NandokuCharModel
    NandokuCharModel <|-- INandokuCharModel
    AbstCharModel <|-- AiCharModel
    AiCharModel <|-- IAiCharModel
    AbstCharModel <|-- AiGenerateCharModel
    AiGenerateCharModel <|-- IAiGenerateCharModel
    AiGenerateCharModel <|-- IAiClassifyCharModel
    AbstCharModel <|-- AiClassifyCharModel
```

`IAiClassifyWordModel` / `IAiClassifyCharModel` は `AiGenerate*Model` を継承し、コンストラクタで `AiClassifyWordEngine` / `AiClassifyCharEngine` を渡す。

---

## 3. エンジン層

```mermaid
classDiagram
    class AbstEngine {
      <<abstract>>
      #omitInvalidDict(dicts) List~DictIF~
      #norm_string(s, dic) String
      #replace_itaiji(kanji_part, idic) String
    }
    class WordEngine {
      -List~DictIF~ dics
      -int SKIP_KANJI_GE_KANA_DIFF
      +WordEngine(dics, hasItaiji)
      +check(kanji_part, kana_part) ResultEngineParts
      -check_dict(kanji_part, kana_part) ResultEngineParts
      -check_itaiji(kanji_part, kanji_idx, kana_part) ResultEngineParts
    }
    class CharEngine {
      -WordEngine engine
      +CharEngine(dics, hasItaiji)
      +check(kanji_part, kana_part) ResultEngineParts
      -check_long2short(...) ResultEngineParts
    }
    class NandokuEngine {
      -Map~String,YomiList~ memo
      +NandokuEngine(dics, hasItaiji)
      +check(kanji_part, kana_part) ResultEngineParts
      -initTable(kanji) YomiList[][]
      -search(...) boolean
      -search_loop(...) List
    }
    class FWordEngine {
      -makeProb(o) double
      +check(kanji_part, kana_part) ResultEngineParts
    }
    class AiGenerateWordEngine {
      -DictIF idic
      +check(kanji_part, kana_part) ResultEngineParts
    }
    class AiClassifyWordEngine {
      -DictIF idic
      -getEngine(kanji) AbstClassifyEngine
      +check(kanji_part, kana_part) ResultEngineParts
    }
    class AiWordEngine {
      -AiGenerateWordEngine generate_engine
      -AiClassifyWordEngine classify_engine
      +check(kanji_part, kana_part) ResultEngineParts
    }
    class AiCharEngine {
      -AiGenerateCharEngine generate_engine
      -AiClassifyCharEngine classify_engine
      +check(kanji_part, kana_part) ResultEngineParts
    }

    AbstEngine <|-- WordEngine
    AbstEngine <|-- CharEngine
    AbstEngine <|-- NandokuEngine
    AbstEngine <|-- FWordEngine
    FWordEngine <|-- FCharEngine
    AbstEngine <|-- AiGenerateWordEngine
    AiGenerateWordEngine <|-- AiGenerateCharEngine
    AbstEngine <|-- AiClassifyWordEngine
    AiClassifyWordEngine <|-- AiClassifyCharEngine
    AbstEngine <|-- AiWordEngine
    AbstEngine <|-- AiCharEngine

    CharEngine --> WordEngine
    AiWordEngine --> AiGenerateWordEngine
    AiWordEngine --> AiClassifyWordEngine
    AiCharEngine --> AiGenerateCharEngine
    AiCharEngine --> AiClassifyCharEngine
    AiWordEngine ..> FJClassify
    AiCharEngine ..> FJClassify
```

`AiWordEngine` / `AiCharEngine` は `FJClassify.isForeigner` が真なら 2 値分類、偽なら生成のエンジンに委譲する。

---

## 4. AI 推論関連

生成は `engine.ai.generate`、2 値分類は `engine.ai.classify` パッケージである。

```mermaid
classDiagram
    class AbstAiEngine
    class GenerateEngine {
      <<abstract>>
      +getVocab_src() WordIndex
      +getVocab_tgt() WordIndex
      +getParams() Map
      +getEncoder() ZooModel
      +getDecoder() ZooModel
      +getGenerator() ZooModel
      +getPositional_encoding() ZooModel
      +getSrc_tok_emb() ZooModel
      +getTgt_tok_emb() ZooModel
      +close()
    }
    AbstAiEngine <|-- GenerateEngine
    GenerateEngine <|-- AiKanjiKanaEngine
    GenerateEngine <|-- AiKanaKanjiEngine
    GenerateEngine --> WordIndex

    class Search {
      <<interface>>
      +run(src) List~SearchResult~
      +close()
    }
    class AbstSearch {
      <<abstract>>
      +AbstSearch(aimodels)
      +close()
    }
    class SearchParam {
      +getMax_len() int
      +getBeam_width() int
      +getN_best() int
      +isParallel_enabled() boolean
      +getParallelism() int
    }
    class BeamSearch {
      +run(src) List~SearchResult~
      +run(beam_width, n_best, src) List~SearchResult~
      +run(max_len, beam_width, n_best, src) List~SearchResult~
    }
    class SearchResult {
      +getPredict() String
      +getProbability() double
    }
    Search <|.. AbstSearch
    AbstSearch <|-- BeamSearch
    AbstSearch <|-- GreedySearch
    AbstSearch --> GenerateEngine
    AbstSearch --> SearchParam
    BeamSearch ..> SearchResult
    GreedySearch ..> SearchResult

    class AbstClassifyEngine {
      <<abstract>>
      +getChar2id() Map
      +getParams() Map
      +getClassifier() ZooModel
    }
    class AiClassify {
      +AiClassify(model)
      +run(kanji, kana) ClassifyResult
    }
    class ClassifyResult {
      +isOk() boolean
      +getProbability() double
    }
    AbstAiEngine <|-- AbstClassifyEngine
    AbstAiEngine <|-- AiClassify
    AbstClassifyEngine <|-- ClassifyJpnEngine
    AbstClassifyEngine <|-- ClassifyEngEngine
    AiClassify --> AbstClassifyEngine
    AiClassify ..> ClassifyResult
```

`BeamCache` / `GreedyCache` は定義されているが、現在の `BeamSearch` / `GreedySearch` では使われていない（[SPECIFICATION.md](../specifications/SPECIFICATION.md) の 17 章）。

---

## 5. 外国人名・ローマ字変換

```mermaid
classDiagram
    class Foreigner {
      -Romaji romaji
      -Api api
      -ParamsForeigner params
      +run(kanji_item, kana_item) ForeignerOutput
      -standardize_en_string(str) NormStr
      -standardize_ja_string(str) NormStr
    }
    class Api {
      -Romaji romaji
      -Char chars
      -Aligner aligner
      +awase(ja, en, params) ResultAwase
    }
    class Dp {
      <<abstract>>
      +dp_main(source, target) DpResult
    }
    class Aligner {
      +awase(ka, ro, en, params) ResultAwase
    }
    class ForeignerOutput {
      +getCode() String
    }

    Foreigner --> Api
    Foreigner --> Romaji
    Foreigner ..> ListPairs
    Foreigner ..> ForeignerOutput
    Api --> Aligner
    Api --> Romaji
    Api --> Char
    Dp <|-- Aligner
    Aligner ..> ResultAwase
    Dp ..> DpResult
    FWordEngine --> Foreigner
```

---

## 6. 結果構造と出力

```mermaid
classDiagram
    class ResultEngineParts {
      -Type type
      -String kanji
      -String kana
      -String kanji_orig
      -String kana_orig
      -ResultAttr resultAttr
      -AbstEngine engine
      -DictIF dict
      -ResultEngineParts nextResult
      -ResultEngineParts prevResult
      +isOk() boolean
      +setCharParams(...)
    }
    class ResultAttr {
      -Double prob
      -List~String~ dictTypes
      -String remarks
      +getDictNames() List~String~
      +toText() String
    }
    class ModelData {
      -ResultEngineParts topResult
      -ModelStatus modelStatus
      -AbstModel model
      -double modelProbability
      -List~ModelData~ ensembleResult
      +setProbability()
      +addEnsembleResult(modelData)
      +getResult() String
      +isOk() boolean
    }
    class Output {
      +Response response
      +Result result
      +String version
    }
    class OutputMaker {
      +exec(modelData)$ Output
      +exec(res, generateKey)$ Output
    }

    ModelData --> ResultEngineParts
    ModelData --> ModelStatus
    ModelData ..> ResultNoteMaker
    ResultEngineParts --> ResultAttr
    OutputMaker --> ModelData
    OutputMaker --> Output
    OutputMaker ..> StatusMatch
    OutputMaker ..> StatusGen
    OutputMaker ..> Probability
    Output --> Response
    Output --> Result
```

---

## 7. 辞書関連

```mermaid
classDiagram
    class DictIF {
      <<interface>>
      +containsKey(key) boolean
      +containsValueKey(key, valueKey) boolean
      +getValue(key) List~String~
      +getAttr(key, valueKey) ResultAttr
      +getMaxKeyLen() int
      +getMaxValLen() int
      +isNormalized() boolean
    }
    class AbstDict {
      <<abstract>>
    }
    class DictPool {
      +newInstance()$ DictPool
      ~load(resource, normalized, min_freq) Map
    }

    DictIF <|.. AbstDict
    AbstDict <|-- DictReliable
    DictReliable <|-- DictReliableNormalized
    AbstDict <|-- DictUnReliable
    DictUnReliable <|-- DictUnReliableNormalized
    AbstDict <|-- DictStatistics
    DictStatistics <|-- DictStatisticsNormalized
    AbstDict <|-- DictTankanji
    DictTankanji <|-- DictTankanjiNormalized
    AbstDict <|-- DictItaiji
    DictIF <|.. DictAsIs
    DictAsIs <|-- DictAsIsNormalized
    DictIF <|.. DictItaijiDummy

    AbstDict ..> DictPool
```

---

## 8. 正規化・ユーティリティ

```mermaid
classDiagram
    class Moji {
      +normalize(str)$ String
      +normalize_basic(str)$ String
      +toZenkakuUpper(input)$ String
      +isKatakana(value)$ boolean
      +isHiragana(value)$ boolean
      +isAlphabet(value)$ boolean
      +isKinsoku(s)$ boolean
    }
    class KanjiKanaUtil {
      +kanji_split(kanji)$ List~String~
    }
    class FJClassify {
      +isForeigner(str)$ boolean
    }
    class Probability {
      +getModelProbability(model, now)$ double
      +modifyProb(prob)$ int
      +modifyProb(prob)$ double
    }
    class LRUCache~K,V~
```

---

## 9. フロー概要（突合パイプライン）

```mermaid
flowchart LR
  A[入力 漢字+カナ] --> V{KanjiKanaMatch<br/>空チェック}
  V -->|空| ERR[E001 / E002]
  V --> B[正規化<br/>Moji.normalize_basic]
  B --> C[分割<br/>KanjiKanaUtil.kanji_split]
  C --> D[StrategyIF.modelCheck]
  D --> E{モデル列}
  E -->|辞書 Word| F[WordEngine + 辞書]
  E -->|辞書 Char| G[CharEngine 最長一致・再帰]
  E -->|外国人| I[FWordEngine / Foreigner]
  E -->|難読名| J[NandokuEngine]
  E -->|AI| H[AiWordEngine / AiCharEngine]
  H -->|アルファベット| H1[AiClassify]
  H -->|その他| H2[BeamSearch]
  F --> K[ResultEngineParts]
  G --> K
  I --> K
  J --> K
  H1 --> K
  H2 --> K
  K --> L[ModelData<br/>確率と ModelStatus]
  L -->|アンサンブル| M[addEnsembleResult<br/>グループ確率の平均]
  L --> N[OutputMaker]
  M --> N
  N --> O[Output JSON<br/>status 0〜90]
```

---

## 10. シーケンス図（詳細モデルの突合）

`StrategyEnsemble` の例である。簡易モデルで一致した場合は、グループの実行を行わない。

```mermaid
sequenceDiagram
    autonumber
    participant Client as CLI / api / mcp-server
    participant Match as KanjiKanaMatch
    participant Exec as StrategyExecutor
    participant Strat as StrategyEnsemble
    participant Basic as 簡易モデル列<br/>(AsIsWordModel ほか)
    participant Dict as 辞書グループ<br/>(IReliableWordModel ほか)
    participant Ai as IAiWordModel
    participant AiEng as AiWordEngine
    participant Gen as AiGenerateWordEngine
    participant Beam as BeamSearch
    participant Out as OutputMaker

    Client->>Match: exec(kanji, kana)
    Match->>Exec: exec(kanji, kana)（TIMEOUT_SECOND 以内）
    Exec->>Exec: Moji.normalize_basic / KanjiKanaUtil.kanji_split
    loop 分割した漢字ごと
        Exec->>Strat: modelCheck(modelData, kanji, kana)
        Strat->>Basic: simpleModelCheck（順に run）
        alt 簡易モデルで一致
            Basic-->>Strat: OK
        else 不一致
            Strat->>Dict: run(kanji, kana, modelData の複製)
            Dict-->>Strat: グループ結果
            Strat->>Strat: addEnsembleResult
            Note over Strat: 統計グループ（IDictStatisticsModel）も同様
            Strat->>Ai: run(kanji, kana, modelData の複製)
            Ai->>AiEng: check(kanji_part, kana_part)
            AiEng->>Gen: check（FJClassify.isForeigner が偽）
            Gen->>Beam: run(src)
            Beam-->>Gen: 候補（SearchResult）
            Gen-->>AiEng: ResultEngineParts（確率付き）
            AiEng-->>Ai: ResultEngineParts
            Ai-->>Strat: グループ結果
            Strat->>Strat: addEnsembleResult（平均 ≥ 0.5 で OK）
        end
        Strat-->>Exec: 一致したか
    end
    Exec->>Out: exec(modelData)
    Out-->>Match: Output
    Match-->>Client: Output（JSON）
```

---

## 11. 難読名探索のイメージ

例：漢字「心愛」、カナ「ココア」。辞書の読みは説明用の例である。

- 読み候補表：「心」→ {シン, ココロ, …}、「愛」→ {アイ, …}、「心愛」→ {ココア}（熟字訓）。辞書の読みの部分文字列（「ココロ」→「ココ」、「アイ」→「ア」など）も部分読みの候補となる。
- 探索は長い漢字区間から順に試し、カナ全体を被覆できた時点で成功とする。
- そのままで不一致なら、漢字を 1 文字ずつ除いて再探索する（置き字）。置き字の探索では部分読みを使わない。

```mermaid
graph TD
    A[開始: 心愛 / ココア] --> B1[熟字訓: 心愛 → ココア ✅]
    A --> C[単漢字: 心]

    C --> C1[心: ココ（ココロの部分読み） / 残り=ア]
    C --> C2[心: シン / 先頭不一致]

    C1 --> D[単漢字: 愛]
    D --> D1[愛: アイ / 残りより長い]
    D --> D2[愛: ア（アイの部分読み） / 残り=空 ✅]

    A -.->|そのままで不一致の場合のみ| E[置き字: 心を除く → 愛 vs ココア]
    A -.->|そのままで不一致の場合のみ| F[置き字: 愛を除く → 心 vs ココア]

    classDef prune fill:#fdd,stroke:#f99,stroke-width:1px,color:#900;
    classDef success fill:#dfd,stroke:#393,stroke-width:1px,color:#050;
    class C2,D1 prune
    class B1,D2 success
```

漢字の部分文字列ごとの読み候補は `NandokuEngine` の `memo`（漢字 → `YomiList`）に保持し、再計算を避ける。

---

## 12. AI ビームサーチのイメージ

例：漢字→カナで入力「渡辺」、ビーム幅 3。各ノードの数値（累積対数確率 / 評価値）は説明用の架空値である。

```mermaid
graph LR
    subgraph STEP1[Step1 上位 3]
      A0((BOS)) --> S1a["ワ<br/>-0.10 / 0.10"]
      A0 --> S1b["タ<br/>-0.25 / 0.25"]
      A0 --> S1c["ト<br/>-0.30 / 0.30"]
    end

    S1a --> S2a["ワタ<br/>-0.18 / 0.19"]
    S1a --> S2b["ワダ<br/>-0.26 / 0.27"]
    S1a --> S2c["ワト<br/>-0.40 / 0.41"]
    S1b --> S2d["タワ<br/>-0.40 / 0.42"]
    S1c --> S2e["トワ<br/>-0.45 / 0.47"]

    subgraph STEP2[Step2 上位 3 に絞る]
      S2a
      S2b
      S2d
    end

    S2a --> S3a["ワタナ<br/>-0.25 / 0.23"]
    S2b --> S3b["ワダナ<br/>-0.31 / 0.29"]
    S2d --> S3c["タワナ<br/>-0.55 / 0.49"]

    S3a --> S4a["ワタナベ EOS<br/>-0.32 / 0.26 ✅"]
    S3b --> S4b["ワダナベ EOS<br/>-0.40 / 0.34"]
    S3c --> S4c["タワナベ EOS<br/>-0.70 / 0.56"]

    classDef best fill:#e0ffe0,stroke:#1b7f1b,stroke-width:1px;
    class S4a best
```

評価値は `-logProb / ((5 + length) / 6)^0.6` であり、小さいほど良い。長さ正規化により、短い系列が確率上有利になる偏りを補正する。
突合（`AiGenerateWordEngine`）では、得られた候補のいずれかが `Moji.normalize` 後に入力のカナと一致すれば一致とし、その候補の確率を部分の確率とする。
