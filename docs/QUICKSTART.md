# クイックスタート

[ドキュメント目次](README.md)

最初に動かすための手順です。仕様の詳細は [EXTERNAL_SPEC.md](specifications/EXTERNAL_SPEC.md) を参照してください。

目的に合う手順を選んでください。最も簡単なのは 1 です。

| 目的 | 手順 |
|------|------|
| 配布 JAR でコマンドラインから試す | [1. コマンドラインで動かす](#1-コマンドラインで動かす) |
| REST API サーバを起動して呼ぶ | [2. REST API を使う](#2-rest-api-を使う) |
| MCP クライアントから使う | [3. MCP サーバを使う](#3-mcp-サーバを使う) |
| core の JAR をソースからビルドする | [4. core をビルドする](#4-core-をビルドする) |

コマンドはすべてリポジトリルートから実行します。

現行ソースのビルドと、ビルドした JAR の実行には JDK 25（LTS）が必要である。`java -version` と `mvn -version` で、使用している JDK を確認する。

## 1. コマンドラインで動かす

配布 JAR とリポジトリのサンプル入力を使い、漢字カナ突合を試します。

1. JDK 25（LTS）と、辞書・学習済みモデルを同梱したコア JAR（`kanjikana_core-2.0o-<ビルド日>-jar-with-dependencies.jar`）を用意する。配布 JAR は[氏名突合支援サービスサポートサイト](https://kktg.digital.go.jp/support/index.html)の「リソース」を参照。配布済み JAR の最低 Java バージョンは、その JAR のビルド時の指定による。
2. 次のコマンドを実行します。`JAR` は手元の配布 JAR のパスに置き換えます。結果は新しい一時ディレクトリに書き込まれます。

   ```sh
   JAR=/path/to/kanjikana_core-2.0o-20260929-jar-with-dependencies.jar
   out_dir=$(mktemp -d) &&
     java -Xmx8192M -cp "$JAR" \
       jp.go.digital.kanjikana.core.executor.match.KanjiKanaMatchMain \
       --infile core/input.txt --outfile "$out_dir/match.csv" \
       --kanji_idx 1 --kana_idx 2 --has_header true --strategy BASIC &&
     head -n 3 "$out_dir/match.csv"
   ```

3. 元の入力列に続く一致判定（`true` / `false`）とスコア（0〜90 の整数）を確認します。スコアが 50 以上なら一致です。

補足:

- 入力例は [core/input.txt](../core/input.txt) です。UTF-8 で、姓と名は全角スペースで区切ります。列番号は 0 から数えます。
- `--strategy` を省略すると `ONLY_DICT`（辞書モデルのみ）になります。詳細モデルは `--strategy ENSEMBLE` です。AI 推論を伴うため時間がかかります。
- 初回の AI 推論では、DJL がネイティブライブラリを取得するためにインターネット接続が必要な場合があります。
- 出力形式、他の戦略、カタカナ推計（`Kanji2KanaMain`）・漢字推計（`Kana2KanjiMain`）は [core/README.md](../core/README.md#実行) を参照してください。

## 2. REST API を使う

Spring Boot の Web API を Docker で起動します。詳細は [api/README.md](../api/README.md) を参照してください。

1. [api/README.md](../api/README.md#起動方法) に従い、API の JAR（`api/lib/`）と DJL のキャッシュ用ディレクトリ（`api/.djl.ai/`、`api/.cache/`）を用意します。
2. ビルドして起動します。待受はループバックに限定します。

   ```sh
   docker build -t kanjikanaweb:latest api
   docker run --rm --name kanjikanaweb -p 127.0.0.1:8080:8080 -it kanjikanaweb:latest
   ```

3. 別のターミナルから呼び出します。初回は辞書とモデルの読み込みに時間がかかる場合があります。

   ```sh
   curl -G 'http://127.0.0.1:8080/detail' \
     --data-urlencode 'kanji=山田　太郎' \
     --data-urlencode 'kana=ヤマダ　タロウ'
   ```

   応答は JSON です。`result.status` がスコア（0〜90）で、50 以上なら一致です。`/simple` と `/ai` も同じ引数で呼び出せます。

このローカル API は認証を行いません。外部に公開する場合は、認証・認可とアクセス制限を別途用意してください。公開サービスの API 仕様はサポートサイトの「氏名突合支援サービスAPI」を参照してください。

## 3. MCP サーバを使う

Streamable HTTP 形式の MCP サーバです。詳細は [mcp-server/README.md](../mcp-server/README.md) を参照してください。

1. コア JAR を `core/lib/kanjikana_core-2.0o-20260929-jar-with-dependencies.jar` に置きます（別の日付の JAR は [mcp-server/server/pom.xml](../mcp-server/server/pom.xml) の `systemPath` を合わせます）。
2. ビルドして起動します。

   ```sh
   mvn -f mcp-server/pom.xml package
   java -jar mcp-server/server/target/kanjikana-mcp-server-1.0.0.jar
   ```

3. MCP クライアントから `http://localhost:8080/mcp` に接続します。既定の待受先はループバックです。

## 4. core をビルドする

辞書と学習済みモデルは Git に含まれません。手順の詳細は [core/README.md](../core/README.md#コンパイル) を参照してください。

1. 辞書（`dict/data/data.2.0o/`）と学習済みモデル（`train/model/`）を用意します。作成方法は [INTERNAL_SPEC.md](specifications/INTERNAL_SPEC.md) と [MODEL.md](design/MODEL.md) を参照してください。
2. `core/` を作業ディレクトリとして [core/build.ipynb](../core/build.ipynb) を実行します。辞書・モデルを `core/src/main/resources/` 以下へコピーし、辞書をシリアライズ（`DictPoolMain`）したうえで、依存ライブラリ同梱 JAR を `core/lib/` に格納します。既存のリソースとビルド成果物は置き換えられます。
3. リソースを配置済みの場合は、次のコマンドでも JAR を作成できます。成果物は `core/target/` に出力されます。

   ```sh
   mvn -f core/pom.xml compile assembly:single
   ```

## 困ったとき

| 症状 | 原因と対処 |
|------|-----------|
| `release version 25 not supported` / `UnsupportedClassVersionError` | ビルドまたは実行に古い Java を使っている。`JAVA_HOME` と `PATH` を確認し、JDK 25 を選ぶ。 |
| `OutOfMemoryError: Java heap space` | ヒープ不足です。`-Xmx8192M`（[core/run.sh](../core/run.sh) と同じ）以上を指定してください。 |
| 初回起動が遅い、またはネットワークエラー | DJL がネイティブライブラリを取得しています。オフライン環境では、同じ OS・CPU アーキテクチャで事前に取得したキャッシュを用意してください。 |
| 出力の先頭行が欠ける | 入力のヘッダ有無に合わせて `--has_header true` または `false` を明示してください。 |
| 日本語が文字化けする | 入力は UTF-8 にしてください。 |
