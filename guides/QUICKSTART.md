# クイックスタート

[ドキュメント目次](./README.md)

配布JARとリポジトリのサンプル入力を使い、コマンドラインで漢字カナ突合を試す手順である。

1. JDK 17以上と、辞書・学習済みモデルを同梱したコアJARを用意する。配布JARは[氏名突合支援サービスサポートサイト](https://kktg.digital.go.jp/support/index.html)の「リソース」を参照。
2. リポジトリルートで次のコマンドを実行する。`JAR` は手元の配布JARのパスに置き換える。結果は新しい一時ディレクトリに書き込まれる。

   ```sh
   JAR=/path/to/kanjikana_core-2.0o-20260929-jar-with-dependencies.jar
   out_dir=$(mktemp -d) &&
     java -Xmx8192M -cp "$JAR" \
       jp.go.digital.kanjikana.core.executor.match.KanjiKanaMatchMain \
       --infile core/input.txt --outfile "$out_dir/match.csv" \
       --kanji_idx 1 --kana_idx 2 --has_header true --strategy BASIC &&
     head -n 3 "$out_dir/match.csv"
   ```

3. 元の入力列に続く一致判定（`true` / `false`）とスコアを確認する。スコアが50以上なら一致である。入力例は [core/input.txt](../core/input.txt)、出力形式と他の実行モードは [コア / CLIガイド](../core/README.md#実行)を参照。

サービスとして使う場合は、[REST API](../api/README.md)または [MCPサーバ](../mcp-server/README.md)に進む。
