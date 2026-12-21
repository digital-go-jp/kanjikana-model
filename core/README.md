# core

[ドキュメント目次](../docs/README.md) | [クイックスタート](../docs/QUICKSTART.md)

氏名漢字カナ突合モデルのJavaライブラリおよびバッチ実行プログラムである。氏名の突合、漢字・アルファベットからカタカナの推計、カタカナから漢字・アルファベットの推計を提供する。

## 実行環境

- ソースからのビルドと、その成果物の実行には JDK 25（LTS）が必要である。ビルドには Maven 3、ビルド用 Notebook の実行には Python 3.11 以上を使用する。
- 辞書・学習済みモデルを同梱したJARが必要である。配布資材は[氏名突合支援サービスサポートサイト](https://kktg.digital.go.jp/support/index.html)の「リソース」を参照。
- AIを使う処理では、初回にDJLが実行環境に応じたネイティブライブラリを取得する場合がある。オフライン環境では、同じOS・CPUアーキテクチャで事前に実行し、取得済みのキャッシュを用意する。

## コンパイル

辞書と学習済みモデルを用意し、`core/` を作業ディレクトリとして [build.ipynb](./build.ipynb) を実行する。リソース配置、辞書のシリアライズ、依存ライブラリ同梱JARの作成を行い、JARを `core/lib/` に格納する。ビルド用の辞書データと学習済みモデルはGitには同梱されていない。Notebookは既存のリソースとビルド成果物を置き換えるため、残す必要がある場合は別の作業コピーを用いる。

リソースを配置済みの場合、リポジトリルートから次のコマンドでもJARを作成できる。成果物は `core/target/kanjikana_core-<バージョン>-<ビルド日>-jar-with-dependencies.jar` である。

```sh
mvn -f core/pom.xml compile assembly:single
```

Javadocは `mvn -f core/pom.xml javadoc:javadoc` で生成する。

辞書・学習済みモデルなしで実行できるテスト（`@Tag("nodata")`）は次のコマンドで実行する。辞書・モデルが必要なテストを含む全件は `mvn -f core/pom.xml test` で実行するが、`src/main/resources` に辞書・モデルが必要である。

```sh
mvn -f core/pom.xml test -Dgroups=nodata
```

## 実行

リポジトリルートから実行する。以下の `JAR` は手元のJARのパスに置き換える。必要なヒープ容量は辞書・モデル資材に依存する。コマンド例のヒープ指定は[run.sh](./run.sh)に合わせている。ログ設定を変える場合は `-Dlog4j.configurationFile=core/log4j2.xml` をJavaに指定する。

```sh
JAR=core/lib/kanjikana_core-2.0o-20260929-jar-with-dependencies.jar
```

### 入力

[input.txt](./input.txt) はUTF-8の入力例である。漢字・アルファベット氏名とカタカナ氏名を別の列に入れ、列番号は0から数える。例では `kanji` が1、`kana` が2である。氏名は姓と名を全角スペースで区切る。区切り文字を含むフィールドのCSV引用には対応していない。

3つのコマンドに共通するオプションは、`--infile`（既定値 `input.txt`）、`--outfile`（既定値 `output.txt`）、`--sep`（`csv` または `tsv`、既定値 `csv`）、`--has_header`（既定値 `true`）である。入力にヘッダがない場合は `--has_header false` を指定する。

### 漢字カナ突合

```sh
java -Xmx8192M -cp "$JAR" \
  jp.go.digital.kanjikana.core.executor.match.KanjiKanaMatchMain \
  --infile core/input.txt --outfile match-output.txt \
  --kanji_idx 1 --kana_idx 2 --has_header true --strategy BASIC
```

`--kanji_idx` の既定値は `1`、`--kana_idx` は `2` である。`--thread_num` の既定値は `1` であり、2以上を指定すると `match-output.txt.0` などの分割ファイルを出力する。

| `--strategy` | 用途 |
| --- | --- |
| `BASIC` | 簡易突合 |
| `ENSEMBLE` | 簡易突合と詳細モデルを組み合わせる |
| `CLASSIFY_ENSEMBLE` / `GENERATE_ENSEMBLE` | 詳細モデルのAI処理に分類型 / 生成型を使う |
| `ONLY_AI_CLASSIFY` / `ONLY_AI_GENERATE` | 分類型 / 生成型のAIモデルのみで突合する |
| `ONLY_DICT` | 辞書モデルのみで突合する（既定値） |
| `ONLY_STAT` | 統計モデルのみで突合する |
| `UNRELIABLE` | 簡易突合を省き、辞書・統計・生成型AIモデルで突合する |

出力の各データ行には、元の入力列に続けて、一致判定（`true` / `false`）、スコア（本リポジトリの設定では0〜90の整数）、判定メモ、開始・終了時刻が付く。スコアが50以上の場合は一致扱いとなる。判定メモは処理の根拠を確認するための文字列である。

入力にヘッダがある場合は `ok`、`status`、`notes`、`start_date`、`end_date` を追加する。ヘッダのない入力では出力にもヘッダを付けない。追加列の区切りにも `--sep` の指定を使用する。

非公開の正解ラベル付きデータで方式別・表記別の精度を集計する手順は[ベンチマーク](../docs/guides/BENCHMARK.md)を参照。

### カタカナ推計

```sh
java -Xmx8192M -cp "$JAR" \
  jp.go.digital.kanjikana.core.executor.generate.Kanji2KanaMain \
  --infile core/input.txt --outfile kana-output.txt \
  --kanji_idx 1 --has_header true --n_best 5
```

`--kanji_idx` の既定値は `1`、`--n_best`（各氏名の最大候補数）の既定値は `5` である。入力の漢字・アルファベット氏名に旧姓などが併記されている場合は、分割した氏名ごとに候補を出力する。

### 漢字・アルファベット推計

```sh
java -Xmx8192M -cp "$JAR" \
  jp.go.digital.kanjikana.core.executor.generate.Kana2KanjiMain \
  --infile core/input.txt --outfile kanji-output.txt \
  --kana_idx 2 --has_header true --n_best 5
```

`--kana_idx` の既定値は `2`、`--n_best` の既定値は `5` である。

両方向の推計とも、候補ごとに入力列と `result`、`start_date`、`end_date` を出力する。`--has_header true` の場合はこれらの列名を元のヘッダに追加する。`result` は `キー:値` をセミコロンでつないだ文字列であり、`best` は候補順位、`predict` は推計結果、`probability` は0〜1の値である（対数確率ではない）。

Notebookからの実行例は[execute.ipynb](./execute.ipynb)を参照。
