# sample ディレクトリ解説（AI モデルサンプル）

`sample/` は、Transformer による系列変換モデルを PyTorch で学習し、Python（PyTorch）と Java（DJL）で推論するまでの流れを示す**教材用サンプル**です。漢字カナモデル本体ではなく、英仏翻訳データ（Eng-Fra）を題材にしています。本体（`core/`・`train/`）のビルド対象には含まれません。

- ディレクトリ README: [../../sample/README.md](../../sample/README.md)
- 関連: [train.md](train.md)（本体の学習）、[core.md](core.md)（本体の Java 推論）、[../MODEL.md](../MODEL.md)

> 本書はリポジトリ内のファイルを読んで作成しました。ソースで確認した内容を **事実**、ソースからの推定を **推測**、実行して確かめていない手順を **未検証** と記します。記載した実行方法は本書作成時に実行していないため、すべて**未検証**です。

---

## 1. 全体の流れ（事実）

| 順序 | ディレクトリ | 内容 | 主な成果物（Git 管理外） |
|------|--------------|------|--------------------------|
| 1 | `dataset/` | Eng-Fra データを取得し、JSONL に分割 | `train.jsonl`、`val.jsonl`、`test.jsonl` |
| 2 | `training/` | PyTorch で学習し、DJL 用に TorchScript へ変換 | `model/checkpoint_*.pt`、`model/*.pt`、`model/vocab_*.txt`、`model/params.json`、`logs/` |
| 3 | `inference_py/` | PyTorch で推論し、BLEU で評価 | `outfile.txt` |
| 4 | `inference_java/` | DJL（PyTorch エンジン）で推論し、BLEU で評価 | `output.txt`、`target/` |

各ディレクトリの `.gitignore` により、データ（`*.jsonl`、`*.txt`）、モデル（`model*`）、ログ（`logs*`）、ビルド成果物（`target`）は Git 管理外です（事実）。各スクリプトの既定パスは `../dataset/...`、`../training/model/...` のような相対パスのため、**各サブディレクトリをカレントにして実行する前提**です（事実）。

---

## 2. dataset/

- 構成: `dataset.ipynb`
- 処理（事実）:
  1. `curl -O` で `https://raw.githubusercontent.com/L1aoXingyu/seq2seq-translation/refs/heads/master/data/eng-fra.txt` を取得します。
  2. pandas でタブ区切りとして読み込み（列 `eng`、`fra`）、`random_state=0` でシャッフルします。
  3. 先頭 1/10 を `val`、次の 1/10 を `test`、残りを `train` とし、8:1:1 に分割します。
  4. 各行を `{"translation": {"eng": ..., "fra": ...}}` の JSONL として `train.jsonl`、`val.jsonl`、`test.jsonl` に書き出します。
- 注意: 外部データの取得元のライセンスは本リポジトリに記載がありません（事実）。利用前に取得元の条件を確認してください。

---

## 3. training/

### 3.1 構成（事実）

| ファイル | 内容 |
|----------|------|
| `word_model.py` | 学習スクリプトです。`torch.nn.Transformer` を使う `Seq2SeqTransformer`、`PositionalEncoding`、`TokenEmbedding`、語彙クラス `Vocab`、データセット `KanjiKanaDataSet`、学習処理 `KanjiKanaTransformer` を定義します。特殊トークンは `<unk>`、`<pad>`、`<bos>`、`<eos>`（ID 0〜3）です。 |
| `convert.py` | `checkpoint_best.pt` を読み、`torch.jit.script` でモデル全体（`script.pt`）と部品（`encoder.pt`、`decoder.pt`、`generator.pt`、`positional_encoding.pt`、`src_tok_emb.pt`、`tgt_tok_emb.pt`）を保存します。語彙（`vocab_src.txt`、`vocab_tgt.txt`）と学習パラメータ（`params.json`）も出力します。既定の `--device` は `cpu` です。 |
| `training_sample.ipynb` | `word_model.py` と `convert.py` の実行例、TensorBoard の表示例です。 |

### 3.2 トークン分割（事実）

- `word_model.py` は NLTK の `word_tokenize`（`english` / `french`）で**単語単位**に分割します。モジュール読み込み時に `nltk.download('punkt_tab')` と `nltk.download('wordnet')` を実行します。
- 一方、`sample/README.md` とノートブック冒頭の説明は「文字単位で分割」としており、実装と一致しません。実装に従えば単語単位です。

### 3.3 学習処理（事実）

- 1 エポックごとに検証データで損失を計算し、`checkpoint_{epoch:03d}.pt` を保存します。検証損失が最良のモデルは `checkpoint_best.pt` として保存します。チェックポイントには語彙（`src_vocab`、`tgt_vocab`）とパラメータ（`params`）も含めます。
- 出力先に既存のチェックポイントがあれば、そこから学習を再開します。`--save_num`（既定 1）を超える古いチェックポイントは削除します。
- `--earlystop_patient`（既定 99999）回連続で最良値が更新されなければ打ち切ります。損失は TensorBoard（`--tensorboard_logdir`、既定 `logs`）に記録します。

主な引数と既定値（事実）: `--emb_size 512`、`--nhead 8`、`--ffn_hid_dim 1024`、`--batch_size 32`、`--num_encoder_layers 8`、`--num_decoder_layers 8`、`--num_epochs 150`、`--lr 0.0002`、`--dropout 0.3`、`--adam_eps 1e-03`、`--train_file ../dataset/test.jsonl`、`--valid_file ../dataset/val.jsonl`、`--output_dir model`、`--prefix translation`、`--source_lang eng`、`--target_lang fra`、`--device mps`（`cuda` / `cpu` / `mps`）。

- 注意（事実）: `--train_file` の既定値は `train.jsonl` ではなく `test.jsonl` です。ノートブックでは `--train_file ../dataset/train.jsonl` を明示しています。

### 3.4 実行方法（ノートブックの例。未検証）

ノートブックでは、仏→英（`--source_lang fra --target_lang eng`）、`--device cuda` で学習します。

```bash
cd sample/training
python ./word_model.py \
  --emb_size 1024 --nhead 8 --ffn_hid_dim 2048 --batch_size 32 \
  --num_encoder_layers 12 --num_decoder_layers 12 \
  --lr 0.00002 --dropout 0.3 --num_epochs 101 --device cuda \
  --earlystop_patient 3 --output_dir model --tensorboard_logdir logs \
  --prefix translation --source_lang fra --target_lang eng \
  --train_file ../dataset/train.jsonl --valid_file ../dataset/val.jsonl

# DJL 用に変換（既定値で model/ 配下に出力）
python convert.py --model_file=model/checkpoint_best.pt
```

---

## 4. inference_py/

- 構成: `generate.py`、`inference.ipynb`、`__init__.py`
- `generate.py`（事実）: `sys.path` に `../` を追加し、`training.word_model` を import します。`checkpoint_best.pt` を読み、テストデータの各文を Greedy サーチまたは Beam サーチで推論します。Beam サーチの順位付けは長さ正規化（`logProb / ((6 + length) / 6) ** 0.6`）を使います。結果は TSV（列 `no`、`search`、`src`、`tgt`、`pred`、`prob`）で出力します。
- 引数と既定値（事実）: `--test_file ../dataset/test.jsonl`、`--model_file ../training/model/checkpoint_best.pt`、`--outfile outfile.txt`、`--device mps`、`--nbest 5`、`--beam_width 5`、`--max_len 100`、`--search greedy`（`greedy` / `beam`）。
- 注意（事実）: Greedy の出力では `search` 列の値が `greeedy`（e が 3 つ）になります。入出力言語（`source_lang` / `target_lang`）は引数では指定せず、`load_by_vocab` がチェックポイントの `params` から設定します。
- `inference.ipynb`（事実）: `generate.py` を `--device="cpu" --search='greedy'` で実行し、NLTK の `sentence_bleu`（`SmoothingFunction().method3`）で BLEU を計算して、平均・中央値・分位点・ヒストグラムを表示します。

```bash
cd sample/inference_py
python generate.py --test_file=../dataset/test.jsonl \
  --model_file=../training/model/checkpoint_best.pt \
  --outfile=outfile.txt --device=cpu --max_len=100 --search=greedy   # 未検証
```

---

## 5. inference_java/

### 5.1 構成（事実）

| パス | 内容 |
|------|------|
| `pom.xml` | `jp.go.digital.kanjikana:java_sample:1.0`、Java 17。主な依存は DJL `api` / `pytorch-engine` 0.27.0、Stanford CoreNLP 4.5.8、argparse4j 0.9.0、Jackson 2.17.1、Log4j 2.23.1 です。`maven-assembly-plugin` の `jar-with-dependencies` で `target/java_sample-1.0-jar-with-dependencies.jar` を作ります。 |
| `src/main/java/jp/go/digital/sample/Main.java` | エントリポイントです。JSONL のテストデータを読み、文ごとに推論して TSV（列 `no`、`search`、`src`、`tgt`、`pred`、`prob`）を出力します。 |
| `AiModels.java` | `convert.py` が出力した TorchScript の部品モデルを DJL の `Criteria` で読み込みます。語彙ファイルと `params.json` も読み込みます。 |
| `AbstSearch.java`、`GreedySearch.java`、`BeamSearch.java`、`Search.java`、`SearchParam.java`、`SearchResult.java` | 探索処理です。入力文は Stanford CoreNLP の `tokenize`（`tokenize.language=French`）で分割します。Beam サーチは Python 版と同じ形の長さ正規化（alpha 0.6）を使います。 |
| `WordIndex.java`、`Parameters.java` | 語彙の索引と `params.json` の読み込みです。 |
| `inference_java.ipynb` | ビルド、実行、BLEU 評価の例です。 |

### 5.2 引数（事実）

`--test_file ../dataset/test.jsonl`、`--model_encoder` / `--model_decoder` / `--model_positional_encoding` / `--model_generator` / `--model_src_tok_emb` / `--model_tgt_tok_emb`（既定はいずれも `../training/model/*.pt`）、`--model_vocab_src` / `--model_vocab_tgt`（`../training/model/vocab_*.txt`）、`--model_params ../training/model/params.json`、`--out_file output.txt`、`--n_best 5`、`--beam_width 5`、`--max_len 100`、`--search_type greedy`（`greedy` / `beam`）、`--source_lang fra`、`--target_lang eng`。

- `--model_script` も定義されていますが、`Main` では使っていません（事実）。
- `--target_lang` の選択肢は `"eng"` と列挙型 `Lang.fra` で定義されており、文字列 `fra` を指定すると選択肢に一致しない可能性があります（推測）。既定値 `eng` で使う分には影響しません。

### 5.3 実行方法（ノートブックの例。未検証）

```bash
cd sample/inference_java
mvn compile assembly:single
java -Xmx4096M -Dlog4j.configurationFile=log4j2.xml \
  -classpath target/java_sample-1.0-jar-with-dependencies.jar jp.go.digital.sample.Main \
  --test_file ../dataset/test.jsonl --out_file output.txt \
  --n_best 5 --beam_width 5 --max_len 100 --search_type greedy
```

- ノートブックは 4GB 以上のヒープ（`-Xmx4096M`）を前提としています（事実）。
- ノートブックの最初のセルは `mvn clean antrun:run` ですが、`pom.xml` に maven-antrun-plugin の設定はありません（事実）。このセルは失敗する可能性があります（推測）。
- `log4j2.xml` は `sample/` 内にありません（事実）。ログを出す場合は利用者が用意します。
- `sample/README.md` によれば、DJL が内部で使う PyTorch のバージョンを実行環境に合わせる必要があり、必要に応じて DJL のバージョンを変更します。

### 5.4 単体テスト

モデルファイルを使わずに実行できる単体テスト（`@Tag("nodata")`）が `src/test/java` にあります。対象は `WordIndex`、`Parameters`、`SearchParam`、`SearchResult`、`AbstSearch`、`Main` の引数解析と入出力、`AiModels` の異常系に加え、スタブのモデル（合成の遷移確率）を使った `GreedySearch` / `BeamSearch` の探索です（実測。JDK 21 で 58 件、既知の不具合を記録した `@Disabled` の 4 件はスキップ）。探索のテストは PyTorch のネイティブライブラリを使い、取得できない環境ではスキップします。学習済みモデルを使う推論は対象外です。

```bash
mvn -B -f sample/inference_java/pom.xml test -Dgroups=nodata
```

- `--target_lang fra` が引数解析で拒否される不具合があり（`Main.java` の `choices` に enum の `Lang.fra` を渡しているため）、対応するテストは `@Disabled` にしています（事実）。

---

## 6. 本体との関係と注意

- 本体の漢字カナモデル（[train.md](train.md)、[core.md](core.md)）と同じく、Transformer の部品を TorchScript で分割保存し、Java（DJL）で Greedy / Beam サーチを行う構成です。ただし、`sample/` のコードは本体とは独立しており、本体のビルドやテストからは参照されません（事実）。クラス名 `KanjiKanaTransformer` などは本体由来の名残です（推測）。
- 学習・推論の既定デバイスは `mps`（Apple Silicon）です。他の環境では `--device cpu` または `cuda` を指定してください（事実）。
- 依存パッケージ（DJL 0.27.0、Jackson 2.17.1、Log4j 2.23.1 など）は固定バージョンで、最新の脆弱性対応を確認していません（**未検証**）。教材用途にとどめ、本番で使う場合は依存関係を更新・確認してください。
- `torch.load` はチェックポイントを pickle で読み込みます。信頼できないチェックポイントファイルは読み込まないでください。
