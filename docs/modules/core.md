# core モジュール（Java 実行環境）

`core/` は、漢字（またはアルファベット）表記の氏名とカナ表記の氏名が一致しているかを判定する Java の実行環境です。
辞書（[dict.md](dict.md)）と AI モデル（[train.md](train.md)）を 1 つの JAR に入れ、コマンドラインのバッチ処理と、`api/`・`mcp-server/` から呼ぶライブラリの両方として使います。
このほか、漢字からカナ、カナから漢字の候補生成（`executor/generate`）もできます。

関連文書: [../INTERNAL_SPEC.md](../specifications/INTERNAL_SPEC.md)（内部仕様）、[../EXTERNAL_SPEC.md](../specifications/EXTERNAL_SPEC.md)（外部仕様）、[../MODEL.md](../design/MODEL.md)（モデル）、[../OVERVIEW.md](../guides/OVERVIEW.md)、[../QUICKSTART.md](../QUICKSTART.md)、[core/README.md](../../core/README.md)（使い方）、[CHANGES.md](../../CHANGES.md)（更新履歴）。

> この文書は、公開リポジトリ（版 `2.0o`）のソースコード・設定・ノートブックを読んで書きました。
> 「**事実**」はコードやファイルから確認できる内容です。「**実測**」は Java 25 更新前のソースからビルドした JAR と小さな合成辞書で動かして確かめた内容です（2026-12-18、macOS、OpenJDK 21）。「**推測**」はコードだけでは確定できない解釈です。
> 配布 JAR から取り出した辞書・学習済みモデルを使うソースの全件テストも実施しましたが、期待値との不一致が残っています（[6 章](#6-テスト)）。配布 JAR 自体の実行とノートブックの実行は**未検証**です。

---

## 1. モジュールの目的

- 入力は漢字氏名とカナ氏名の組です（CSV/TSV の 1 行、またはライブラリ呼び出し）。出力は一致・不一致、0〜90 の一致度（status）、判定根拠のメモ（notes）です。
- 判定は 3 層で行います: **ストラテジー**（モデルの組み合わせ方）→ **モデル**（単語単位・文字単位などの照合の進め方）→ **エンジン**（辞書引き・外国人名照合・AI 推論）。
- 辞書と AI モデルは JAR の中のクラスパスリソースとして持ち、設定は `kanjikana.properties` で行います（[4 章](#4-kanjikanaproperties-とリソースの読み込み)）。
- 公開リポジトリの版は `2.0o` です（`o` は公開できるデータだけで作った OSS 版を表します）。

---

## 2. ディレクトリ構成

| パス | 役割 | 備考 |
|------|------|------|
| [README.md](../../core/README.md) | ビルド、CLI の引数、出力形式、ストラテジーの説明 | |
| [build.ipynb](../../core/build.ipynb) | 辞書と AI モデルを `src/main/resources/` にコピーし、JAR を作るノートブック | [5.2 節](#52-ビルド手順buildipynb未検証) |
| [execute.ipynb](../../core/execute.ipynb) | `KanjiKanaMatchMain`、`Kanji2KanaMain`、`Kana2KanjiMain` の実行例と Javadoc 生成 | 引数の説明に古い記述が残っている（[8 章](#8-既知の注意点) #10） |
| [run.sh](../../core/run.sh) | コンテナなどで `mnt/` に JAR と入力を置いて動かす実行例。`--strategy ENSEMBLE --has_header False`、`-Xmx8192M`、`-Dlog4j.configurationFile=mnt/conf/log4j2.xml` | `mnt/` はリポジトリに含まれない |
| [input.txt](../../core/input.txt) | 入力例（`no,kanji,kana,okng` のヘッダ付き CSV） | |
| [kanjikana.properties](../../core/kanjikana.properties) | 設定のひな形。版の部分は `${project.version}` | ビルド時に版を埋めて `src/main/resources/` へ書き出す |
| [log4j2.xml](../../core/log4j2.xml) | log4j2 の設定。root レベル `info`、出力先は `app.log`（Console アペンダは定義のみ） | |
| [pom.xml.template](../../core/pom.xml.template) / [pom.xml](../../core/pom.xml) | ビルド定義。`pom.xml` はひな形の `VER` を `2.0o` に置き換えたもの（内容は同一） | [5.1 節](#51-pom) |
| [pom_lib.xml](../../core/pom_lib.xml) | 古いライブラリ用 pom（artifact `kanjikana_core_lib` 0.1） | 依存の版が古い（log4j 2.23.1 など） |
| [src/main/java/](../../core/src/main/java/jp/go/digital/kanjikana/core/) | Java ソース（172 ファイル、約 1.6 万行） | [3 章](#3-java-パッケージ構成) |
| `src/main/resources/` | `foreigner/ja_en.dic` のみコミット済み。`ai/`、`ai_r/`、`dict/` は空ディレクトリ | 辞書・AI モデル・`kanjikana.properties`・`dict_<版>.dat` はビルド時に置く（`.gitignore` 対象） |
| [src/test/java/](../../core/src/test/java/jp/go/digital/kanjikana/core/) | JUnit 5 のテスト（`nodata` テストを含む） | [6 章](#6-テスト) |
| `lib/`、`target/`、`*.txt`（`input.txt` 以外）、`*.jar` | ビルドした JAR、出力ファイルなど | `.gitignore` 対象 |

---

## 3. Java パッケージ構成

ルート: [`core/src/main/java/jp/go/digital/kanjikana/core/`](../../core/src/main/java/jp/go/digital/kanjikana/core/)

```mermaid
flowchart TD
    Main["KanjiKanaMatchMain<br/>(CLI)"] --> Runner["KanjiKanaMatchRunner<br/>(スレッドごと)"]
    API["api / mcp-server"] --> KKM
    Runner --> KKM["KanjiKanaMatch<br/>(入力チェック・タイムアウト)"]
    KKM --> SE["StrategyExecutor<br/>(正規化・複数名分割)"]
    SE --> ST["Strategy*<br/>(モデルの組み合わせ)"]
    ST --> MD["Model*<br/>(Word / Char 単位の照合)"]
    MD --> EN["Engine*<br/>(辞書・外国人・難読・AI)"]
    EN --> DI["Dict*<br/>(DictPool / dict_ver.dat)"]
    EN --> AI["AI 推論<br/>(DJL + PyTorch)"]
    SE --> OM["OutputMaker<br/>(status 0〜90・notes)"]
```

### 3.1 パッケージ一覧

| パッケージ | 主なクラス | 責務 |
|-----------|-----------|------|
| `core`（ルート） | [Resources](../../core/src/main/java/jp/go/digital/kanjikana/core/Resources.java) | `kanjikana.properties` を読み込み、キー（`PropKey` 列挙）で値を返す |
| `executor` | [Output](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/Output.java)、[OutputMaker](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/OutputMaker.java)、[Params](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/Params.java)、[Response](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/Response.java)、[StatusMatch](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/StatusMatch.java)、[StatusGen](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/StatusGen.java)、[JudgementMatch](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/JudgementMatch.java)、[Result](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/Result.java) | 実行パラメタ、結果、応答コードを持つ。`OutputMaker` が `ModelData` から結果を作る |
| `executor.match` | [KanjiKanaMatchMain](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/KanjiKanaMatchMain.java)、[KanjiKanaMatchRunner](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/KanjiKanaMatchRunner.java)、[KanjiKanaMatch](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/KanjiKanaMatch.java) | 突合の CLI、スレッド実行、1 件の突合 |
| `executor.match.strategy` | [StrategyIF](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/strategy/StrategyIF.java)、[AbstStrategy](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/strategy/AbstStrategy.java)、[AbstStrategyEnsemble](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/strategy/AbstStrategyEnsemble.java)、[StrategyExecutor](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/strategy/StrategyExecutor.java) | モデルを順に試す共通処理と、アンサンブル処理 |
| `executor.match.strategy.impl` | `StrategyBasic`、`StrategyEnsemble`、`StrategyClassifyEnsemble`、`StrategyGenerateEnsemble`、`StrategyUnReliable`、`StrategyOnly*` | ストラテジーの実装（[3.4 節](#34-ストラテジーの構成)） |
| `executor.generate` | [Kanji2Kana](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/generate/Kanji2Kana.java)、[Kanji2KanaMain](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/generate/Kanji2KanaMain.java)、[Kana2Kanji](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/generate/Kana2Kanji.java)、[Kana2KanjiMain](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/generate/Kana2KanjiMain.java) | AI による漢字→カナ、カナ→漢字の候補生成 |
| `executor.etc` | [KanjiKanaVersion](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/etc/KanjiKanaVersion.java) | 版情報を `Output` で返す |
| `model` | [ModelIF](../../core/src/main/java/jp/go/digital/kanjikana/core/model/ModelIF.java)、[AbstModel](../../core/src/main/java/jp/go/digital/kanjikana/core/model/AbstModel.java)、[AbstWordModel](../../core/src/main/java/jp/go/digital/kanjikana/core/model/AbstWordModel.java)、[AbstCharModel](../../core/src/main/java/jp/go/digital/kanjikana/core/model/AbstCharModel.java)、[ModelData](../../core/src/main/java/jp/go/digital/kanjikana/core/model/ModelData.java)、[ModelStatus](../../core/src/main/java/jp/go/digital/kanjikana/core/model/ModelStatus.java)、[ResultNoteMaker](../../core/src/main/java/jp/go/digital/kanjikana/core/model/ResultNoteMaker.java)、[ModelMain](../../core/src/main/java/jp/go/digital/kanjikana/core/model/ModelMain.java) | モデルの共通処理、判定途中の状態（`ModelData`）、モデル単体の評価 CLI |
| `model.impl` | `AsIs*Model`、`IReliableWordModel`、`IDict*Model`、`IDictStatisticsModel`、`INandoku*Model`、`F*Model`、`IAi*Model` など 28 クラス | モデルの実装（エンジンと辞書の組み合わせ、[3.5 節](#35-モデルとエンジンの対応)） |
| `engine` | [EngineIF](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/EngineIF.java)、[AbstEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/AbstEngine.java)、[WordEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/WordEngine.java)、[CharEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/CharEngine.java)、[NandokuEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/NandokuEngine.java)、[FWordEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/FWordEngine.java)、[FCharEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/FCharEngine.java)、`Ai*Engine`、[ResultEngineParts](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/ResultEngineParts.java)、[ResultAttr](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/ResultAttr.java) | 部分文字列（単語、文字）どうしの照合。結果は `ResultEngineParts` の連結リスト |
| `engine.dict` | [DictIF](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/dict/DictIF.java)、[AbstDict](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/dict/AbstDict.java)、[DictPool](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/dict/DictPool.java)、[DictPoolMain](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/dict/DictPoolMain.java)、[DictProbs](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/dict/DictProbs.java) | 辞書の読み込み、キャッシュ、事前シリアライズ、頻度から確率への変換 |
| `engine.dict.impl` | `DictReliable(Normalized)`、`DictUnReliable(Normalized)`、`DictTankanji(Normalized)`、`DictStatistics(Normalized)`、`DictItaiji`、`DictItaijiDummy`、`DictAsIs(Normalized)` | 辞書ごとのシングルトン。`Normalized` 付きは `Moji.normalize` で正規化して引く |
| `engine.ai` | [AbstAiEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/ai/AbstAiEngine.java) | 特殊トークンの定義、DJL でクラスパスからモデルを読む処理 |
| `engine.ai.classify` | [AiClassify](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/ai/classify/AiClassify.java)、`ClassifyJpnEngine`、`ClassifyEngEngine`、`ClassifyResult` | 漢字とカナの組を 2 値分類する AI（日本人用 `ai_j`、外国人用 `ai_e`） |
| `engine.ai.generate` | [GenerateEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/ai/generate/GenerateEngine.java)、[AiKanjiKanaEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/ai/generate/AiKanjiKanaEngine.java)、`AiKanaKanjiEngine`、[BeamSearch](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/ai/generate/BeamSearch.java)、`GreedySearch`、`SearchParam`、`BeamCache`/`GreedyCache`、`WordIndex` | Transformer による生成（漢字→カナは `ai/`、カナ→漢字は `ai_r/`）とビームサーチ |
| `engine.foreigner` | [Foreigner](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/foreigner/Foreigner.java)、`Aligner`、`aligner/Dp*`、`lib/*`（ローマ字変換など） | アルファベット氏名とカナ氏名の照合。結果は 4 桁の 0/1 コード |
| `utils` | [Moji](../../core/src/main/java/jp/go/digital/kanjikana/core/utils/Moji.java)、[KanjiKanaUtil](../../core/src/main/java/jp/go/digital/kanjikana/core/utils/KanjiKanaUtil.java)、[Probability](../../core/src/main/java/jp/go/digital/kanjikana/core/utils/Probability.java)、[FJClassify](../../core/src/main/java/jp/go/digital/kanjikana/core/utils/FJClassify.java)、[FileReader](../../core/src/main/java/jp/go/digital/kanjikana/core/utils/FileReader.java)、[FileWriter](../../core/src/main/java/jp/go/digital/kanjikana/core/utils/FileWriter.java)、[LRUCache](../../core/src/main/java/jp/go/digital/kanjikana/core/utils/LRUCache.java) | 文字の正規化、複数名の分割、確率計算、外国人判定、ファイル入出力、LRU キャッシュ |

### 3.2 突合の処理フロー（クラスとメソッド）

```mermaid
sequenceDiagram
    participant M as KanjiKanaMatchMain
    participant R as KanjiKanaMatchRunner
    participant K as KanjiKanaMatch
    participant E as StrategyExecutor
    participant S as Strategy
    participant O as OutputMaker
    M->>R: 入力を thread_num 個に分割して submit
    R->>K: 1 行ごとに conv → exec
    K->>E: run(kanji, kana)（TIMEOUT_SECOND 秒まで）
    E->>S: kanji の候補ごとに modelCheck
    S-->>E: ModelData
    E->>O: exec(ModelData)
    O-->>R: Output（isOk / status / notes）
```

#### KanjiKanaMatchMain（CLI）

- `main`: argparse4j で引数を読み、`FileReader` で入力を全行読み、`ListUtils.partition` で `size/thread_num+1` 件ずつに分け、実際に作成された各パーティションを `KanjiKanaMatchRunner` に渡して完了を待ちます。出力先は `outfile + "." + i` です。
- 引数（事実）:

| 引数 | 既定値 | 内容 |
|------|--------|------|
| `--infile` | `input.txt` | 入力ファイル |
| `--outfile` | `output.txt` | 出力ファイル（実際はスレッド番号付き） |
| `--kanji_idx` / `--kana_idx` | `1` / `2` | 漢字・カナの列番号（0 始まり） |
| `--sep` | `csv` | `csv` または `tsv` |
| `--thread_num` | `1` | スレッド数 |
| `--has_header` | `true` | ヘッダ行があるか |
| `--strategy` | `ONLY_DICT` | 選べる値: `BASIC`、`ONLY_AI_CLASSIFY`、`ONLY_AI_GENERATE`、`ONLY_DICT`、`ONLY_STAT`、`ENSEMBLE`、`GENERATE_ENSEMBLE`、`CLASSIFY_ENSEMBLE`、`UNRELIABLE`（`ONLY_AI` は入っていない） |

実行例（JAR 名は [core/README.md](../../core/README.md) の配置例）:

```sh
cd core
java -Xmx8192M -classpath lib/kanjikana_core-2.0o-20260929-jar-with-dependencies.jar \
  jp.go.digital.kanjikana.core.executor.match.KanjiKanaMatchMain \
  --infile input.txt --outfile output.txt --kanji_idx 1 --kana_idx 2 \
  --has_header true --strategy BASIC
```

#### KanjiKanaMatchRunner

- 内部の `Strategy` 列挙（`BASIC`、`ONLY_AI`、`ONLY_AI_CLASSIFY`、`ONLY_AI_GENERATE`、`ONLY_DICT`、`ONLY_STAT`、`ENSEMBLE`、`CLASSIFY_ENSEMBLE`、`GENERATE_ENSEMBLE`、`UNRELIABLE`）を、コンストラクタで `Strategy*.newInstance()`（シングルトン）に対応づけます。
- `run()`: 入力ヘッダがある場合、`ok`、`status`、`notes`、`start_date`、`end_date` を追加します。行ごとに新しい `KanjiKanaMatch` を作り、`conv` で列を取り出して `exec` します。
- 出力行は `元の行 + sep + isOk + sep + status + sep + notes + sep + 開始時刻 + sep + 終了時刻` です。ヘッダがない場合はデータ行のみ出力します。
- 例外が出た行はログに出して出力しません（事実）。

#### KanjiKanaMatch

- `exec`: 漢字が空なら `E001`、カナが空なら `E002` を返します。Guava の `SimpleTimeLimiter` で `StrategyExecutor.run` を `TIMEOUT_SECOND` 秒まで待ち、超えたら `E101` を返します。呼び出しごとに単一スレッドの Executor を作ります。

#### StrategyExecutor

- `run`: 漢字とカナに `Moji.normalize_basic` をかけます。`KanjiKanaUtil.kanji_split` で「日本［東京］」のような複数表記を候補に分けます。候補ごとに `resetEnsembleResult` してから `strategy.modelCheck` を呼び、一致したらそこで止めます。
- `exec`: `run` の結果の `ModelData` を `OutputMaker.exec` に渡して `Output` にします。

#### OutputMaker

- `ModelStatus` の `E001`/`E002`/`E100` を `Response` に変換します。
- アンサンブル結果がなければ、status は一致で `StatusMatch.OK`（90）、不一致で `NG`（0）です。
- アンサンブル結果があれば、`new StatusMatch(Probability.modifyProb((int)(prob*100)))` です（0〜90 に丸める）。
- notes は `ModelData.getResult()` です。
- 生成用の `exec(List<SearchResult>, GenKey)` は `StatusGen` と候補・確率のリストを返します。
- `StatusMatch.THRESHOLD = 50` です。50 以上を一致とします。

#### 応答コード（`Response`）

`OK`、`E001`（漢字が空）、`E002`（カナが空）、`E010`（n_best の範囲外）、`E100`、`E101`（タイムアウト）、`E404`、`E500` です。詳細は [../EXTERNAL_SPEC.md](../specifications/EXTERNAL_SPEC.md) を参照してください。

### 3.3 ストラテジー共通処理

- [AbstStrategy](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/strategy/AbstStrategy.java)
  - 信頼できるモデルの列 `models` を持ちます（`isValidModel` が偽のものは除く）。信頼度の低いモデルのグループ `UnReliableModels`（`List<List<ModelIF>>`）も持ちます。
  - `simpleModelCheck` は、モデルを順に実行し、最初に一致したところで止めます。
- [AbstStrategyEnsemble](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/strategy/AbstStrategyEnsemble.java) `.modelCheck`
  1. `simpleModelCheck`（信頼できるモデル）を実行します。
  2. 信頼度の低いグループごとに `ModelData` を複製し、グループ内のモデルを一致するまで順に試します。どれも一致しなければ `resetTopResult` した新しい複製でやり直します（「大　阪府」のように空白位置がずれた場合への対応）。
  3. 一致したグループ数を呼び出しごとのローカル変数で数え、`addEnsembleResult(md)` で結果を加えます。
  4. 最後に各ストラテジーの `isModelOk` で判定します。カウントをインスタンス間で共有しないため、シングルトンのストラテジーを複数スレッドから呼び出しても件数が混ざりません。

### 3.4 ストラテジーの構成

| CLI 名 | クラス | 信頼できるモデル（順に実行） | 信頼度の低いグループ | 最終判定 |
|--------|--------|------------------------------|----------------------|----------|
| `BASIC` | [StrategyBasic](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/strategy/impl/StrategyBasic.java) | `AsIsWordModel` → `IReliableWordModel` → `FWordModel` → `FCharModel` → `INandokuWordModel` → `AsIsCharModel` | なし | 最初に一致したモデル |
| `ENSEMBLE` | [StrategyEnsemble](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/strategy/impl/StrategyEnsemble.java) | BASIC と同じ | OnlyDict、OnlyStatistics、OnlyAi | 平均確率 0.5 以上（`status == OK`） |
| `CLASSIFY_ENSEMBLE` | [StrategyClassifyEnsemble](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/strategy/impl/StrategyClassifyEnsemble.java) | BASIC と同じ | OnlyDict、OnlyStatistics、OnlyAiClassify | 平均確率 0.5 以上 |
| `GENERATE_ENSEMBLE` | [StrategyGenerateEnsemble](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/strategy/impl/StrategyGenerateEnsemble.java) | BASIC と同じ | OnlyDict、OnlyStatistics、OnlyAiGenerate | 多数決（`okcnt / グループ数 >= STRATEGY_EnsembleOkUnderLimit`） |
| `UNRELIABLE` | [StrategyUnReliable](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/strategy/impl/StrategyUnReliable.java) | なし | OnlyDict、OnlyStatistics、OnlyAiGenerate | 多数決 |
| `ONLY_DICT` | [StrategyOnlyDict](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/strategy/impl/StrategyOnlyDict.java) | — | `IReliableWordModel` → `FWordModel` → `INandokuWordModel` → `IDictWordModel` → `FCharModel` → `IDictCharModel` | アンサンブル部品 |
| `ONLY_STAT` | [StrategyOnlyStatistics](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/strategy/impl/StrategyOnlyStatistics.java) | — | `IDictStatisticsModel` | 同上 |
| `ONLY_AI`（CLI では選べない） | [StrategyOnlyAi](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/strategy/impl/StrategyOnlyAi.java) | — | `IAiWordModel` → `IAiCharModel` | 同上 |
| `ONLY_AI_CLASSIFY` | [StrategyOnlyAiClassify](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/strategy/impl/StrategyOnlyAiClassify.java) | — | `IAiClassifyWordModel` → `IAiClassifyCharModel` | 同上 |
| `ONLY_AI_GENERATE` | [StrategyOnlyAiGenerate](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/match/strategy/impl/StrategyOnlyAiGenerate.java) | — | `IAiGenerateWordModel` → `IAiGenerateCharModel` | 同上 |

- `StrategyOnly*` の `simpleModelCheck` はどれも偽を返します。単独で使うと、自分のモデル群を 1 グループとして評価します（事実）。
- `StrategyEnsemble` の javadoc には「Classify を追加」とありますが、コード上の AI グループは `OnlyAi`（生成と分類を外国人判定で使い分ける）です（事実）。

### 3.5 モデルとエンジンの対応

モデルは照合の単位を決めます。**Word 系**（[AbstWordModel](../../core/src/main/java/jp/go/digital/kanjikana/core/model/AbstWordModel.java)）は空白で区切った単語どうしを比べます。単語数が違えば NG です。前のモデルで OK になった部分は残し、NG の部分だけを再検査します。
**Char 系**（[AbstCharModel](../../core/src/main/java/jp/go/digital/kanjikana/core/model/AbstCharModel.java)）は、NG の部分をつないで文字単位でずらしながら照合します（例「渡辺一　郎」と「ワタナ　ベイチロウ」）。

| モデル（`model.impl`） | エンジン | 使う辞書 | 異体字置換 |
|------------------------|---------|----------|-----------|
| `AsIsWordModel` / `AsIsCharModel` | `WordEngine` / `CharEngine` | `DictAsIsNormalized`（カナ・かなをそのまま比較） | なし |
| `IReliableWordModel` | `WordEngine` | AsIsNormalized、ReliableNormalized、TankanjiNormalized | あり |
| `IDictWordModel` | `WordEngine` | AsIsNormalized、ReliableNormalized、UnReliableNormalized、TankanjiNormalized | あり |
| `IDictCharModel` | `CharEngine` | ReliableNormalized、UnReliableNormalized、TankanjiNormalized、AsIsNormalized | あり |
| `IDictStatisticsModel` | `WordEngine` | AsIsNormalized、StatisticsNormalized | あり |
| `INandokuWordModel` / `INandokuCharModel` | `NandokuEngine` | `DictAsIs`、`DictTankanji`（正規化なし） | あり |
| `FWordModel` / `FCharModel` | `FWordEngine` / `FCharEngine` | 外国人名照合（`Foreigner`） | — |
| `IAiWordModel` / `IAiCharModel` | `AiWordEngine` / `AiCharEngine` | 外国人（全角・半角英字のみ）なら分類 AI、それ以外は生成 AI | あり |
| `IAiClassifyWordModel` / `IAiClassifyCharModel` | `AiClassifyWordEngine` / `AiClassifyCharEngine` | 分類 AI（`ai_j` / `ai_e`） | あり |
| `IAiGenerateWordModel` / `IAiGenerateCharModel` | `AiGenerateWordEngine` / `AiGenerateCharEngine` | 生成 AI（`ai/`）のビームサーチ | あり |

- `I` の付かない `DictWordModel`、`ReliableWordModel`、`NandokuWordModel` などは、異体字置換なしの基底クラスです。
- `IAiClassify*Model` は `AiGenerate*Model` を継承しています。クラス名と継承元が合っていませんが、エンジンは分類用を渡しています（事実）。
- `isAiModel()` が真になるのは `Ai*Model` 系だけです。これが確率の計算方法を分けます（[3.7 節](#37-確率と-status-の計算)）。

### 3.6 エンジンの主なメソッド

| エンジン | `check(kanji_part, kana_part)` の動き |
|---------|---------------------------------------|
| [WordEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/WordEngine.java) | 英数字以外で `漢字の文字数 > カナの文字数 + SKIP_KANJI_GE_KANA_DIFF` のときは NOT_FOUND にします。`check_dict` で辞書を順に引きます（辞書が正規化版なら `Moji.normalize` をかけます）。見つからず、有限長辞書の最大長を超える場合は NOT_FOUND です。そうでなければ、CJK 漢字を含むときだけ `check_itaiji` で異体字を 1 文字ずつ置き換え、深さ優先で再検索します |
| [CharEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/CharEngine.java) | `check_long2short` で、漢字の先頭からの長さ i とカナの先頭からの長さ j を長い順に試し、`WordEngine` で一致した部分の残りを再帰的に照合します（最長一致）。行頭禁則文字（`Moji.isKinsoku`）で始まる分割は飛ばします |
| [NandokuEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/NandokuEngine.java) | 法務省の難読名許容の指針（2025/02/17 発表）に対応します。置き字、読みの一部、熟字訓を許します。英字・ひらがな・カタカナだけの入力は NG です（v2.0） |
| [FWordEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/FWordEngine.java) / [FCharEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/FCharEngine.java) | `Foreigner.run` の 4 桁コードの末尾が `0` なら OK です。確率は、コード中の `0` の割合 p を使い、OK なら `0.5 + (PROB_MAX-0.5)·p`、NG なら `PROB_MIN + (0.5-PROB_MIN)·p` です（0.5 は `STRATEGY_EnsembleOkUnderLimit`）。Char 版は空白を除いて照合します |
| [AiGenerateWordEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/AiGenerateWordEngine.java) | 異体字を置き換え、`BeamSearch(AiKanjiKanaEngine)` で n-best のカナを生成します。`Moji.normalize` 後に入力カナと一致した候補があれば OK です。確率はその候補の `exp(logProb)`、notes は `rank:<順位>;Probability:<確率>` です |
| [AiClassifyWordEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/AiClassifyWordEngine.java) | 異体字を置き換え、外国人なら `ClassifyEngEngine`、それ以外は `ClassifyJpnEngine` を選びます。`AiClassify.run` に `漢字_カナ` を渡し、確率 0.5 以上で OK です |

- [FJClassify](../../core/src/main/java/jp/go/digital/kanjikana/core/utils/FJClassify.java)`.isForeigner` は、文字列が全角・半角の英字だけかで判定します。
- [Moji](../../core/src/main/java/jp/go/digital/kanjikana/core/utils/Moji.java) の正規化は 2 段階です。
  - `normalize_basic`: 大文字化、半角→全角、ひらがな→カタカナ、濁点・半濁点の結合、長音の統一、空白の全角化、連続空白の 1 つ化。
  - `normalize`: `normalize_basic` に加えて、小書き文字→大書き文字、全銀協で使えない文字の変換、全角大文字化。

### 3.7 確率と status の計算

1. 各部品（`ResultEngineParts`）の確率は [Probability](../../core/src/main/java/jp/go/digital/kanjikana/core/utils/Probability.java)`.getModelProbability(model, part)` で決めます。
   - AI 以外のモデル: 部品が OK なら 1、NG なら 0（エンジンがなければ 0）。
   - AI モデル: エンジンが付けた確率（`attr.prob`）。
2. モデルの確率は [ModelData](../../core/src/main/java/jp/go/digital/kanjikana/core/model/ModelData.java)`.calcModelProbability` で計算し、全部品の確率の**積**にします。長さ正規化（`lengthNormalizedScore`）の呼び出しはコメントアウトされています（事実）。
3. `setProbability` で、モデル確率 0.5 以上を OK にします。
4. アンサンブルでは `addEnsembleResult` が各グループの確率の**平均**をとり、0.5 以上を OK にします。
5. `OutputMaker` が `(int)(平均確率×100)` を `Probability.modifyProb` で `PROB_MIN`〜`PROB_MAX`（0〜90）に収め、status にします。

辞書系モデルの部品確率は 0 か 1 なので、積も 0 か 1 になります。したがって、辞書系だけで決まる場合の確率は「全部品一致なら 1、そうでなければ 0」です（コードからの帰結）。
詳しい式と背景は [../INTERNAL_SPEC.md](../specifications/INTERNAL_SPEC.md) を参照してください。

### 3.8 その他の実行クラス

- [Kanji2KanaMain](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/generate/Kanji2KanaMain.java) / [Kana2KanjiMain](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/generate/Kana2KanjiMain.java)
  - 引数は `--infile`（`input.txt`）、`--n_best`（5）、`--kanji_idx`（1）または `--kana_idx`（2）、`--sep`（csv/tsv）、`--has_header`（true）、`--outfile`（`output.txt`）です。
  - [Kanji2Kana](../../core/src/main/java/jp/go/digital/kanjikana/core/executor/generate/Kanji2Kana.java)`.exec(kanji, n_best)` は、空入力なら `E001`、`n_best` が 1〜10 の外なら `E010`、タイムアウトなら `E101` を返し、それ以外は候補リストを返します。`Kana2Kanji` も同じ形です。
  - 生成には `ai/`（漢字→カナ）、`ai_r/`（カナ→漢字）のモデルが JAR に入っている必要があります。
- [ModelMain](../../core/src/main/java/jp/go/digital/kanjikana/core/model/ModelMain.java)
  - モデル 1 つだけで判定し、モデルごとの正解率を測るための CLI です。
  - 引数は `--infile`（`input_2.0o.txt`）、`--outfile`（`data/data.2.0o/output_tmp.txt`）、`--kanji_idx`（0）、`--kana_idx`（1）、`--sep`（csv/tsv）、`--has_header`（false）、`--model`（`model.impl` のクラス名、既定 `IDictCharModel`。リフレクションで生成）です。
  - 出力は `元の行 + ",結果(true/false)"` です。
- [DictPoolMain](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/dict/DictPoolMain.java)
  - ビルド時に辞書 JSON をあらかじめ読み込み、`Map` を Java シリアライズで `dict_<版>.dat` に保存します（v1.8 から）。
  - 統計辞書、reliable、unreliable、tankanji、itaiji の 5 辞書を、正規化あり・なしの 2 通りずつ読みます。
  - 引数は `--outfile`（`src/main/resources/dict_<版>.dat`）と `--resource_dir`（`src/main/resources`）です。

---

## 4. kanjikana.properties とリソースの読み込み

### 4.1 読み込み方

- [Resources](../../core/src/main/java/jp/go/digital/kanjikana/core/Resources.java) は static 初期化で、クラスパスの `/kanjikana.properties` を `getResourceAsStream` で読みます。
  - JAR に焼き込まれるため、値を変えるには再ビルドが必要です。
  - 読めなかった（`IOException`）ときは fatal ログを出すだけで処理を続けます（事実）。
- 値は `getProperty(PropKey)` で取ります。
- `getModelProperty(key)` は `"MODEL_" + key.replace("Model","").toUpperCase()` を引き、なければ `MODEL_DEFAULT` を返します。ただし、現在のコードではこの呼び出しはコメントアウトされています。
- 辞書: [DictPool](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/dict/DictPool.java)`.newInstance()` は、初回に `DIC_POOL`（`/dict_<版>.dat`）を `ObjectInputStream` で復元します。
  - 各 `Dict*` シングルトンは `DictPool.load(resource, normalized, min_freq)` で辞書を取ります。プールに無いときだけ JSON（`DIC_*`）を Jackson で読みます。
  - 読み込み時に、キーと読みに `Moji.normalize_basic`（正規化版は `Moji.normalize`）をかけます。頻度 `freq` が `min_freq` 未満の組は捨てます。頻度は `DictProbs.calcStatisticsProbs` で 0〜1 に変換します。
  - `DictPoolMain` と `DictPool.load` は `resource_normalized_minfreq` をキーにします。旧形式の辞書プールは再生成してください。
- AI モデル: [AbstAiEngine](../../core/src/main/java/jp/go/digital/kanjikana/core/engine/ai/AbstAiEngine.java)`.loadModelFromResource` は、JAR 内の `.pt` を `File.createTempFile` で一時ファイルへコピーします（`deleteOnExit`）。それを DJL の `Criteria` で CPU（PyTorch エンジン）に読み込みます。
  - 語彙（`vocab_*.txt`、`char2id_*.json`）とパラメタ（`params*.json`）は `getResourceAsStream` で読みます。
  - DJL は初回実行時に PyTorch のネイティブライブラリを `~/.djl.ai` にダウンロードします（[../INTERNAL_SPEC.md](../specifications/INTERNAL_SPEC.md) 記載）。
- 外国人名辞書: `engine.foreigner.aligner.Dp` が `FOREIGNER_DIC` を読みます。

### 4.2 キー一覧

ひな形は [core/kanjikana.properties](../../core/kanjikana.properties) です。`<v>` はビルド時に版（`2.0` または `2.0o`）に置き換わります。

| キー | 値（ひな形） | 使う場所・意味 |
|------|-------------|----------------|
| `AI_CLASSIFY_J` / `AI_CLASSIFY_J_PARAM` / `AI_CLASSIFY_J_VOCAB` | `/ai_j/model_scripted_j_<v>.pt`、`/ai_j/params_j_<v>.json`、`/ai_j/char2id_j_<v>.json` | 日本人名用の分類 AI（`ClassifyJpnEngine`） |
| `AI_CLASSIFY_E` / `AI_CLASSIFY_E_PARAM` / `AI_CLASSIFY_E_VOCAB` | `/ai_e/...e_<v>...` | 外国人名用の分類 AI（`ClassifyEngEngine`） |
| `AI_ENCODER`、`AI_DECODER`、`AI_GENERATOR`、`AI_POSENC`、`AI_SRCEMB`、`AI_TGTEMB` | `/ai/encoder_<v>.pt` など | 漢字→カナ生成 Transformer の部品（`AiKanjiKanaEngine`） |
| `AI_PARAMS`、`AI_SRCVOCAB`、`AI_TGTVOCAB` | `/ai/params_<v>.json`、`/ai/vocab_src_<v>.txt`、`/ai/vocab_tgt_<v>.txt` | 同上のパラメタと語彙 |
| `AI_R_*`（上と同じ 9 キー） | `/ai_r/..._r_<v>...` | カナ→漢字生成（`AiKanaKanjiEngine`） |
| `AI_PM_NBEST` | `5` | ビームサーチの出力候補数（`SearchParam`） |
| `AI_PM_BEAMWIDTH` | `5` | ビーム幅 |
| `AI_PM_MAXLEN` | `100` | 生成の最大長 |
| `AI_PM_CACHE_SIZE` | `10000` | `BeamCache`/`GreedyCache` の LRU サイズ |
| `AI_PM_PARALLEL_ENABLED` | `True` | 並列化の有無。`BeamSearch` のログは「parallelEnabled(ignored)」と出し、バッチ化したビームで処理する（値は使われていないと読める） |
| `AI_PM_PARALLELISM` | `0` | 並列度（0 は自動） |
| `FOREIGNER_DIC` | `/foreigner/ja_en.dic` | 外国人名照合の辞書（`Dp`） |
| `DIC_RELIABLE` / `DIC_UNRELIABLE` / `DIC_ITAIJI` / `DIC_TANKANJI` / `DIC_STATISTICS` | `/dict/<種類>_<v>.json` | 辞書 JSON（[dict.md](dict.md)） |
| `DIC_STATISTICS_MINFREQ` | `4` | 統計辞書でこの頻度未満の組を捨てる。確率 0 の下限でもある |
| `DIC_STATISTICS_MAXFREQ` | `103` | この頻度以上で確率 1（`DictProbs`） |
| `DIC_POOL` | `/dict_<v>.dat` | シリアライズ済み辞書プール |
| `SKIP_KANJI_GE_KANA_DIFF` | `2` | `WordEngine` で、漢字がカナより何文字以上長ければ照合を飛ばすか |
| `MODEL_DEFAULT` | `1` | `ResultAttr`/`Probability` の既定最小確率（`1 - 値` = 0）の計算に使う |
| `MODEL_*`（モデル別の重み） | すべてコメントアウト | 旧方式の重み。`PropKey` には `MDOEL_IAICHAR` という綴り誤りのキーもある |
| `PROB_MAX` / `PROB_MIN` | `0.9` / `0.0` | status の上限・下限（90 / 0）。外国人エンジンの確率範囲にも使う |
| `STRATEGY_EnsembleOkUnderLimit` | `0.5` | 多数決の閾値。外国人エンジンの OK 下限でもある |
| `TIMEOUT_SECOND` | `1200` | 1 件の突合のタイムアウト秒数 |
| `VERSION` | `<v>` | 版。`KanjiKanaVersion` が返す |

---

## 5. ビルド

### 5.1 pom

[pom.xml.template](../../core/pom.xml.template) の主な内容です（事実）。

- groupId `jp.go.digital.kanjikana`、artifactId `kanjikana_core`、Java 25（`maven.compiler.release`）。
- 主な依存:
  - DJL `api` / `pytorch-engine` 0.26.0、jackson 2.18.6、guava 33.2.0、commons-lang3 3.18.0、commons-collections4 4.4
  - log4j 2.25.4、slf4j 2.0.13、argparse4j 0.9.0、terasoluna-gfw-common 5.11.0 / -string 5.9.0、icu4j 75.1
  - maven-dependency-plugin 3.11.0（依存として宣言されている）
- テスト用の依存: JUnit 5.10 系、hamcrest、jsonassert、slf4j-reload4j。
- リソースのフィルタリングは有効です。ただし `pt`/`txt`/`json`/`dic`/`dat` などは対象外です。
- `maven-assembly-plugin` の `jar-with-dependencies` で、依存とリソースを 1 つの JAR にまとめます。`finalName` は `${artifactId}-${version}-${maven.build.timestamp}`（`yyyyMMdd`）です。

### 5.2 ビルド手順（build.ipynb、未検証）

辞書と学習済みモデルは [サポートサイト](https://kktg.digital.go.jp/support/resources/index.html) で配布されています。手作業の手順は [core/README.md](../../core/README.md) を参照してください。ノートブックの流れは次のとおりです（事実）。

1. `version='2.0o'` を設定し、`src/main/resources/` の `ai/`、`ai_r/`、`ai_j/`、`ai_e/`、`dict/` を作り直します。
2. AI モデルをコピーします。
   - 分類モデル: `../train/model/model_{j,e}.<版>` → `ai_j/`、`ai_e/`（ノートブック後半の「classify model」節でも同じコピーをもう一度行います）
   - 生成モデル: `../train/model/model.<版>` → `ai/`、`model_r.<版>` → `ai_r/`
3. 辞書 `../dict/data/data.<版>/*.json` を `dict/` にコピーします。
4. `core/kanjikana.properties` の `${project.version}` を版に置き換え、`src/main/resources/kanjikana.properties` に書きます。
5. `pom.xml.template` の `VER` を版に置き換え、`pom.xml` を作ります。
6. `mvn dependency:copy-dependencies` と `mvn clean compile assembly:single -Duser.timezone=Asia/Tokyo` を実行します。
7. `java -cp <JAR> jp.go.digital.kanjikana.core.engine.dict.DictPoolMain` で `dict_<版>.dat` を作ります。
8. もう一度ビルドして `.dat` を JAR に入れ、JAR を `lib/` に移します。

---

## 6. テスト

- `src/test/java/jp/go/digital/kanjikana/core/` 以下に JUnit 5 のテストがあります。
  - `utils`（`MojiTest`）、`engine`（`ResourcesTest`、各 `*EngineTest`、`ai`、`dict`）
  - `model.impl` の各モデル
  - `executor`（`OutputMakerTest`、`etc`、`generate`、`match`）
- 実行コマンドは `cd core && mvn test` です。辞書と AI モデルが `src/main/resources/` にそろっていないと、既存テストの多くは失敗します。期待値は辞書の中身に依存します。
- 辞書・モデルなしで実行できるテストには `@Tag("nodata")` を付けています。対象は文字の正規化（`Moji`）、氏名の分割、確率計算（`Probability`）、`ModelData`、出力 JSON（`Output`、`OutputMaker`）、入力の分割（`Params`）、ストラテジの流れとアンサンブルの組み立て（スタブのモデルを使用。複数スレッドから同じアンサンブルを実行した場合の判定数分離を含む）、モデル実装、CLI の引数と入出力、外国人モデルの文字列処理（`CharApi` を含む）、合成 JSON による辞書の読み込み（`DictPool`、`AbstDict`）、合成辞書による難読判定（`NandokuEngine`）、AI の探索パラメータとキャッシュなどです。AI 推論本体と配布辞書の読み込みは対象外です。
  ```bash
  mvn -B -f core/pom.xml test -Dgroups=nodata
  ```
- GitHub Actions（[java-tests.yml](../../.github/workflows/java-tests.yml)）は、JDK 25 で core・api・mcp-server・sample の `nodata` テストを実行する。
- macOS・OpenJDK 21 で、[配布 JAR 2.0o](https://kktg.digital.go.jp/public/core/2.0o/bin/kanjikana_core-2.0o-20260929-jar-with-dependencies.jar) の JSON 辞書とモデルを隔離したソースコピーに配置して全件テストを実行しました。配布 `.dat` は使用せず、JSON から辞書を読み込みました。変更前は 660 件中 28 件、修正後は追加テストを含む 662 件中 19 件が失敗しました（[PR #5](https://github.com/digital-go-jp/kanjikana-model/pull/5)）。
- 解消した 9 件のうち 4 件は文字単位のカナ自己一致に関する実装不具合、5 件は配布資材や照合の単位に合わないテスト前提・値の比較方法に起因します。残る失敗には、辞書に対象が収録されない例、分類モデルの出力が期待と異なる例、AI の確率積やアンサンブル平均が判定閾値を下回る例があります。残存する判定の精度は未解決であり、配布 JAR 本体の実行と配布 `.dat` の読み込みも未検証です。
- 配布資材を使用するテストには、カナから漢字へのモデル推論と、実辞書による複数スレッドの分割・出力確認も含みます。これらのテストは `nodata` の CI 対象には含まれません。

---

## 7. 実行時の要件

- 現行ソースからビルドした JAR の実行には Java 25（LTS）が必要である。
- ヒープ: [execute.ipynb](../../core/execute.ipynb) と [run.sh](../../core/run.sh) は 8 GB（`-Xmx8192M` 前後）を指定しています。配布辞書を入れた JAR に必要な量は未検証です。
- ログ設定は `-Dlog4j.configurationFile=log4j2.xml` で渡します（[execute.ipynb](../../core/execute.ipynb) の形）。
- DJL は初回実行時に PyTorch のネイティブライブラリを `~/.djl.ai` にダウンロードします。
- AI モデルの読み込み時に一時ディレクトリ（`java.io.tmpdir`）へ `.pt` を展開します。そのぶんのディスク容量が要ります（コードからの推測）。

---

## 8. 既知の注意点

根拠の種類を「実測」、「コード」（ソースを読んだ）、「推測」で示します。

| # | 内容 | 根拠 |
|---|------|------|
| 1 | **`--has_header` の扱い**。既定値は `true` です。ヘッダのない入力では `--has_header false` を付けないと 1 行目のデータが失われます | コード |
| 2 | **`ONLY_AI` を CLI で選べない**。`KanjiKanaMatchRunner.Strategy` にはありますが、`KanjiKanaMatchMain` の `choices` にありません | コード |
| 5 | `FileWriter` は行ごとにファイルを開閉し、コンストラクタで既存ファイルを削除します（同じ出力先に再実行すると上書きされます） | コード |
| 6 | `E010` のメッセージは「max is not between 0 to 10」ですが、実際の許容範囲は 1〜10 です。AiGenerate の notes の `Probability` が 1 を超える場合があります | コード、[../INTERNAL_SPEC.md](../specifications/INTERNAL_SPEC.md) |
| 7 | `kanjikana.properties` は JAR に焼き込まれます。設定を変えるには再ビルドが必要です。読み込みに失敗しても fatal ログだけで処理を続け、その後の `getProperty` で失敗すると推測します | コード、推測 |
| 8 | `PropKey` に `MDOEL_IAICHAR` という綴り誤りがあります（現在は未使用の重みキー） | コード |
| 10 | [execute.ipynb](../../core/execute.ipynb) の引数説明は古く、存在しない `okfile`/`ngfile`/`logfile`、ストラテジー `ONLY_AI`/`AI`、`has_header` の既定値 `false`、存在しない `../version.txt` を記載しています。正しい引数は [core/README.md](../../core/README.md) を参照してください | コード |
| 11 | `IAiClassify*Model` は `AiGenerate*Model` を継承しています（名前と継承元が合っていない）。`StrategyEnsemble` の javadoc「Classify を追加」も実装と合っていません | コード |

---

## 9. 関連ドキュメント

- 設計・仕様: [../INTERNAL_SPEC.md](../specifications/INTERNAL_SPEC.md)、[../EXTERNAL_SPEC.md](../specifications/EXTERNAL_SPEC.md)、[../MODEL.md](../design/MODEL.md)、[../OVERVIEW.md](../guides/OVERVIEW.md)
- 手順: [../QUICKSTART.md](../QUICKSTART.md)、[../README.md](../README.md)、[core/README.md](../../core/README.md)
- 他モジュール: [dict.md](dict.md)（辞書）、[train.md](train.md)（AI モデルの学習）、[api.md](api.md)（REST API）、[mcp.md](mcp.md)（MCP サーバ）、[sample.md](sample.md)（推論サンプル）
