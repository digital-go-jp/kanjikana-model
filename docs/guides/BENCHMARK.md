# Coreの突合精度ベンチマーク

## 準備と実行

リポジトリルートの `benchmark/input.txt` に非公開のUTF-8 CSVを置く。ヘッダーは付けず、各行を連番、漢字・アルファベット姓名、カタカナ姓名、正誤の4列とする。正誤が `1`（一致）または `2`（不一致）の行だけを対象とし、その他の数値の行は除外する。列内のカンマや改行はCoreのCLIで扱えないためエラーとなる。

`core/src/main/resources/` に、`kanjikana.properties` に指定された辞書と学習済みモデルを配置する。信頼できる提供元の資材を使用すること。設定は `キー=値` 形式とし、継続行・エスケープ・重複キーは使用しない。指定方式に必要な資材が見つからない場合は実行を中止して設定キーを表示する。依存ライブラリを同梱した、現在のソースから作成したCore JARと、Java 25、Python 3.11以上を用意する。Core JARの作成手順は[Core README](../../core/README.md#コンパイル)を参照。

リポジトリルートで次を実行する。JARのパスは手元のファイルに置き換える。

```sh
python3 core/benchmark.py --jar core/target/kanjikana_core-2.0o-YYYYMMDD-jar-with-dependencies.jar
```

既定では `ONLY_DICT`、`ONLY_STAT`、`ONLY_AI_GENERATE`、`ONLY_AI_CLASSIFY`、`ENSEMBLE`、`CLASSIFY_ENSEMBLE`、`GENERATE_ENSEMBLE`、`BASIC` を実行する。方式を絞るには `--strategy BASIC --strategy ENSEMBLE` のように指定する。方式ごとの制限時間は既定で86400秒であり、`--timeout` で秒数を変更できる。AIの初回実行時はDJLがネイティブライブラリを取得する場合がある。

`benchmark/summary-<一意なID>.csv` は1方式を1行とし、バージョン、計算時間、全体・日本人等・外国人表記それぞれの件数と4指標を横並びで表示する。`benchmark/results-<同じID>.csv` は区分ごとの混同行列を含む詳細である。両方とも集計のみを新規作成し、既存の結果は上書きしない。出力権限は所有者のみである。氏名を含む入力・CLI出力の一時コピーはアクセスを制限した一時ディレクトリに置き、通常終了・エラー時に削除する。強制終了時には一時ファイルが残る場合がある。Coreのログには氏名を書かず、エラーを検出した場合は集計を中止する。入力行と出力行の件数・順序・スコアを照合し、不完全な結果を集計しない。

CoreのJavaシリアライズ済み辞書キャッシュ `.dat` は読み込まず、JSON辞書から構築する。そのため、既存の `.dat` を利用する通常実行とは初期化時間が異なる。異なる資材を使う場合は配置と設定を確認してから再実行する。

## 集計方法

正誤 `1` を陽性とし、各方式について全件、外国人表記、日本人等の3区分に分けて、件数、TP、FP、TN、FN、正解率、適合率、再現率、F1値を出力する。分母が0の指標は、参照した `benchmark/03o_analysis.ipynb` と同様に0とする。先頭行もデータとして扱う。

`model_version` は実行に用いた `kanjikana.properties` の `VERSION` である。`elapsed_ms_per_record` はNotebookの計算に合わせ、対象行の最も早い終了時刻から最も遅い終了時刻までの経過ミリ秒を全対象件数で割る。起動時間と最初の行の処理時間は含まず、1件だけの場合は0となる。全体の値であり、詳細CSVの表記別行には記載しない。

区分は国籍ではなく、Notebookの正規表現 `^[Ａ-Ｚａ-ｚ０-９a-zA-z　＿]+$` を第2列に適用した表記上の分類である。一致する行を外国人表記、それ以外を日本人等とする。例えば半角スペースを含むアルファベット氏名は後者に入る。実際の国籍の集計ではない。

Notebookに合わせ、`ENSEMBLE`、`CLASSIFY_ENSEMBLE`、`GENERATE_ENSEMBLE` はスコア50以上、それ以外の方式はスコア0超を一致とする。後者はCoreの公開判定（全方式でスコア50以上）と異なる場合があるため、他の評価結果と比較する際は注意する。

```sh
python3 -m unittest discover -s core -p 'test_benchmark.py' -v
```
