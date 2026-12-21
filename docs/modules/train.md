# train モジュール（AI モデルの学習・変換）

`train/` は、漢字（外国人はアルファベット）氏名とカナ氏名の対応を学習する AI モデルを作るノートブックとスクリプトの置き場です。
作ったモデルは TorchScript に変換し、Java の `core/` が DJL で読み込みます。

関連文書: [../MODEL.md](../design/MODEL.md)（判定モデル全体）、[../INTERNAL_SPEC.md](../specifications/INTERNAL_SPEC.md)（内部仕様）、[../QUICKSTART.md](../QUICKSTART.md)、[core.md](core.md)（モデルを読み込む側）、[dict.md](dict.md)（学習データの元になる辞書）。
`train/` 内の説明は [../../train/README.md](../../train/README.md)（スクリプトの使い方）、[training_gen.md](../../train/training_gen.md)（生成モデルのアルゴリズム）、[training_bc.md](../../train/training_bc.md)（2 値分類の学習ループ）、[training_j.md](../../train/training_j.md) / [training_e.md](../../train/training_e.md)（2 値分類の日本人用 / 外国人用）にあります。

> この文書はリポジトリのコードを読んで書きました。**ノートブックやスクリプトは実行していません**。手順はすべて「未検証」です。
> 「事実」はコードやファイルから読み取れる内容です。「推測」と書いたものは、コードから確定できない解釈です。

## 1. 全体像

AI モデルは生成モデル 2 種類と 2 値分類モデル 2 種類の、計 4 種類です。版はすべてのノートブックで `ver="2.0o"`（または `'2.0o'`）と直書きされています（事実）。

| 種類 | 用途 | 構造 | ノートブック | train での出力先 | core での格納先 |
|------|------|------|--------------|------------------|-----------------|
| 生成モデル（漢字→カナ） | 漢字から上位 N 件のカナを生成し、入力カナが含まれるかで判定 | Transformer Seq2Seq（エンコーダ・デコーダ） | [dataset.ipynb](../../train/dataset.ipynb) → [training.ipynb](../../train/training.ipynb) | `model/model.<版>/` | `core/src/main/resources/ai/` |
| 生成モデル（カナ→漢字） | 漢字推計 | 同上（入出力を逆にしたもの） | [dataset.ipynb](../../train/dataset.ipynb) → [training_r.ipynb](../../train/training_r.ipynb) | `model/model_r.<版>/` | `core/src/main/resources/ai_r/` |
| 2 値分類モデル（日本人用 `_j`） | 「漢字＿カナ」が正しいペアかを確率で出す | Transformer エンコーダ＋MLP ヘッド（2 クラス） | [dataset_j.ipynb](../../train/dataset_j.ipynb) → [training_j.ipynb](../../train/training_j.ipynb) | `model/model_j.<版>/` | `core/src/main/resources/ai_j/` |
| 2 値分類モデル（外国人用 `_e`） | 英字氏名とカナの組を判定 | 同上 | [dataset_e.ipynb](../../train/dataset_e.ipynb) → [training_e.ipynb](../../train/training_e.ipynb) | `model/model_e.<版>/` | `core/src/main/resources/ai_e/` |

このほか、配布済みの生成モデルを追加データで再学習する例として [finetuning.ipynb](../../train/finetuning.ipynb) があります（6.3 節）。

core 側の読み込み先は [../../core/kanjikana.properties](../../core/kanjikana.properties) の `AI_*`、`AI_R_*`、`AI_CLASSIFY_J*`、`AI_CLASSIFY_E*` で決まります（事実）。train の出力を core にコピーするのは [../../core/build.ipynb](../../core/build.ipynb) です（3 節）。

## 2. ノートブック・スクリプト一覧

### 2.1 ノートブック

| ファイル | 役割（事実） |
|----------|--------------|
| [dataset.ipynb](../../train/dataset.ipynb) | 生成モデルの学習データ作成。`../dict/data/data.<版>/` の `reliable_<版>.json` と `tankanji_<版>.json` を `mergedic.py` で統合 → `prep.py --ratio 0.01`（valid/test を各 1%）→ `kana.py` のひらがな・カタカナ対と `json2txt.py` で変換した単漢字を train に追記 → `omit_testval.py` で train から valid/test と同じ組を除外 → `shuffle.py` → `space.py`（1 文字ずつ空白区切り）→ `format.py` で `dataset/dataset.<版>/{train,valid,test}.jsonl` を作成 |
| [training.ipynb](../../train/training.ipynb) | 漢字→カナの学習（`transformer_model.py`）、`generate.py` による推論、`evaluate.py` による正解率の集計、`conv_scripted.py` による TorchScript 変換（変換セルは 2 回含まれる） |
| [training_r.ipynb](../../train/training_r.ipynb) | カナ→漢字の学習（`--source_lang kana --target_lang kanji`）。データは `dataset.ipynb` の出力をそのまま使う。推論・評価・変換（出力ファイル名に `_r` が付く）まで含む |
| [finetuning.ipynb](../../train/finetuning.ipynb) | 配布済みの学習済みモデル（1.6.1o）を難読名の追加データでファインチューニングする例 |
| [dataset_j.ipynb](../../train/dataset_j.ipynb) | 日本人用 2 値分類のデータセット作成（`dataset3/dataset_j.<版>/`） |
| [dataset_e.ipynb](../../train/dataset_e.ipynb) | 外国人用 2 値分類のデータセット作成（`dataset3/dataset_e.<版>/`） |
| [training_j.ipynb](../../train/training_j.ipynb) | 日本人用 2 値分類の学習・評価・TorchScript 化 |
| [training_e.ipynb](../../train/training_e.ipynb) | 外国人用 2 値分類の学習・評価・TorchScript 化 |

### 2.2 Python スクリプト・データ

コマンドは `train/` を作業ディレクトリとして実行します。既定値は各スクリプトの `argparse` の値です（事実）。

| ファイル | 役割 | 主な引数（既定値） |
|----------|------|--------------------|
| [transformer_model.py](../../train/transformer_model.py) | 生成モデル（`KanjiKanaTransformer`）の定義と学習。文字単位の WordLevel 語彙（`tokenizers`）、特殊記号 `<unk>,<pad>,<bos>,<eos>`（ID 0〜3） | 4.1 節を参照 |
| [generate.py](../../train/generate.py) | 生成モデルの推論。結果を `idx,src,tgt,pred,prob` 形式の CSV に書く（beam の行は `beam<i>`、greedy の行は `greeedy`） | `--test_file`、`--model_file`、`--outfile`（`out.txt`）、`--device`（`cpu`）、`--nbest`（5）、`--beam_width`（5）、`--max_len`（100）、`--search`（`beam`。`greedy`/`beam`/`both`）、`--prefix`（`translation`）、`--source_lang`（`kanji`）、`--target_lang`（`kana`） |
| [evaluate.py](../../train/evaluate.py) | `generate.py` の出力の `beam*` 行を集計し、上位 nbest 件に正解が含まれる割合を `acc=` として表示 | `--infile`（`gen/out_r.txt`） |
| [conv_scripted.py](../../train/conv_scripted.py) | 生成モデルのチェックポイントを TorchScript の部品（`torch.jit.script`）と語彙・パラメータに分割して保存 | `--model_file`、`--model_script`、`--encoder`、`--decoder`、`--positional_encoding`、`--generator`、`--src_tok_emb`、`--tgt_tok_emb`、`--vocab_src`、`--vocab_tgt`、`--params`、`--device`（`cpu`） |
| [mergedic.py](../../train/mergedic.py) | 2 つの辞書 JSON を統合（`dic1` にしかない見出しを `dic2` に追加し、両方にある読みは `dics` を統合） | `--dic1`、`--dic2`、`--outfile`（`tmp.json`） |
| [prep.py](../../train/prep.py) | 辞書 JSON を train/valid/test（`.src` / `.tgt`）に分割。乱数種 1234 | `--json`（`tmp.json`）、`--outdir`（`dataset`）、`--ratio`（0.01。valid と test それぞれの割合） |
| [kana.py](../../train/kana.py) | ひらがな・カタカナ 1 文字ずつの対応表（`ひらがな,カタカナ` と `カタカナ,カタカナ`）を作成。`jaconv` を使用 | `--outfile`（`hirakata.txt`） |
| [json2txt.py](../../train/json2txt.py) | 辞書 JSON を `漢字,カナ` のテキストに変換 | `--json`（`tmp.json`）、`--txt`（`tmp.txt`） |
| [omit_testval.py](../../train/omit_testval.py) | train から valid/test と同じ組を除き、**train のファイルを上書き**する | `--train_src`、`--train_tgt`、`--valid_src`、`--valid_tgt`、`--test_src`、`--test_tgt` |
| [shuffle.py](../../train/shuffle.py) | src と tgt を同じ順序でシャッフルして上書き（空行の組は除く。`random_state=1`） | `--src`、`--tgt` |
| [space.py](../../train/space.py) | 文字列を 1 文字ずつ空白区切りに変換 | `--infile`（`tmp.src`）、`--outfile`（`tmp.src2`） |
| [format.py](../../train/format.py) | 空白を除いて `{"translation":{"kanji":…,"kana":…}}` 形式の JSONL に変換 | `--src`、`--tgt`、`--outfile`（`dataset/train.jsonl`） |
| [tankanji.txt](../../train/tankanji.txt) | `単漢字,カナ` 形式のテキスト（約 11.8 万行） | — |

補足（事実）:

- [../../train/README.md](../../train/README.md) は `omit_testval.py` の valid/test を「上書きされる」と説明していますが、コード上で上書きされるのは train の 2 ファイルです。
- `shuffle.py` の既定値は `--tgt dataset/train.src`、`--src dataset/train.tgt` と逆になっています。ノートブックは両方を明示しているため影響しません。
- `mergedic.py` は、両方の辞書にある見出しで `dic1` にしかない読みを `dic2` に追加しません。
- `tankanji.txt` を読み込むノートブック・スクリプトはありません。README の `json2txt.py` の実行例の出力名と一致するため、その出力例と推測します。

## 3. データの流れ

```mermaid
flowchart LR
  D["dict/data/data.&lt;版&gt;/<br/>reliable / unreliable /<br/>tankanji _&lt;版&gt;.json"]
  subgraph G[生成モデル]
    P1["dataset.ipynb<br/>dataset/dataset.&lt;版&gt;/<br/>train|valid|test.jsonl"]
    T1["training.ipynb<br/>model/model.&lt;版&gt;/"]
    T2["training_r.ipynb<br/>model/model_r.&lt;版&gt;/"]
  end
  subgraph C[2値分類モデル]
    P2["dataset_j|e.ipynb<br/>dataset3/dataset_j|e.&lt;版&gt;/*.csv.gz"]
    T3["training_j|e.ipynb<br/>model/model_j|e.&lt;版&gt;/"]
  end
  B["core/build.ipynb"]
  R["core/src/main/resources/<br/>ai, ai_r, ai_j, ai_e, dict"]
  D --> P1 --> T1 --> B
  P1 --> T2 --> B
  D --> P2 -. "置き場所の不一致（5.1 節）" .-> T3 --> B
  D --> B
  B --> R
```

1. **入力**: [dict.md](dict.md) の手順で作った `dict/data/data.<版>/`（事実: `dataset.ipynb` は `reliable`＋`tankanji`、`dataset_j/e.ipynb` は `reliable`＋`unreliable`＋`tankanji` を読む）。
2. **前処理**: 生成モデルは JSONL、2 値分類は `kanji_kana,flag` の gzip CSV。
3. **学習**: 生成モデルのノートブックは `--device cuda` を指定します。2 値分類のノートブックは CUDA → MPS → CPU の順に使えるデバイスを選びます（事実）。
4. **TorchScript 化**: 生成モデルは `conv_scripted.py`（`torch.jit.script`）、2 値分類は各学習ノートブック末尾の `torch.jit.trace` → `torch.jit.freeze`。
5. **core へのコピー**（事実、[../../core/build.ipynb](../../core/build.ipynb)）: `version='2.0o'` とし、`core/src/main/resources/{ai,ai_r,ai_j,ai_e,dict}` を作り直して中身を消した後、次をコピーします。
   - `../train/model/model.<版>/` と `model_r.<版>/` の `*.pt`（ファイル名に `checkpoint` を含むものを除く）、`*.txt`、`*.json` → `ai/`、`ai_r/`
   - `../train/model/model_j.<版>/`、`model_e.<版>/` の `*.pt`、`*.json`（`checkpoint` を含むものを除く）→ `ai_j/`、`ai_e/`
   - `../dict/data/data.<版>/*json` → `dict/`
   - `kanjikana.properties` の `${project.version}` を版に置き換えて `src/main/resources/kanjikana.properties` に書き出し、Maven でビルドします。
   - コピーは拡張子で選ぶため、core が使わないファイル（`script_<版>.pt`、`char2id.json` など）も入ります。

## 4. 生成モデル（Transformer Seq2Seq）

### 4.1 ハイパーパラメータ（事実）

| 項目 | `training.ipynb` / `training_r.ipynb` の指定 | `transformer_model.py` の既定値 |
|------|-----|------|
| `--emb_size` | 512 | 512 |
| `--nhead` | 8 | 8 |
| `--ffn_hid_dim` | 2048 | 2048 |
| `--num_encoder_layers` / `--num_decoder_layers` | 8 / 8 | 8 / 8 |
| `--dropout` | 0.3 | 0.3 |
| `--lr` | 0.00002 | 0.00002 |
| `--adam_eps` | （指定なし） | 1e-06 |
| `--batch_size` | 64 | 64 |
| `--num_epochs` | 100 | 50 |
| `--earlystop_patient` | 3 | 99999 |
| `--device` | `cuda` | `mps`（`cuda`/`cpu`/`mps`） |
| `--save_num` | （指定なし） | 1（残すエポック別チェックポイント数） |
| `--prefix` / `--source_lang` / `--target_lang` | `translation` / `kanji` / `kana`（`training_r` は `kana` / `kanji`） | `translation` / `kanji` / `kana` |
| `--output_dir` / `--tensorboard_logdir` | `model/model.<版>`・`logs/logs.<版>`（`training_r` は `model/model_r.<版>`・`logs/logs_r.<版>`） | `tmp` / `logs` |
| `--train_file` / `--valid_file` | `dataset/dataset.<版>/train.jsonl` / `valid.jsonl` | `dataset/dataset.1.8/…` |
| 最適化 | Adam（`betas=(0.9,0.98)`、`eps=adam_eps`） | |
| 損失 | `CrossEntropyLoss(ignore_index=<pad>)` | |
| 位置エンコーディング | 正弦波、`maxlen=5000` | |

学習中は毎エポック `checkpoint_<NNN>.pt` を保存し、検証損失が最小のものを `checkpoint_best.pt` にします。チェックポイントには語彙（`src_vocab`、`tgt_vocab`）とパラメータ（`params`）も含まれます。出力先に `checkpoint_*.pt` が 2 つ以上あれば、学習を再開します（事実。再開処理の注意点は [training_gen.md](../../train/training_gen.md) の 9 節）。

### 4.2 推論と評価（事実と注意点）

- `generate.py` と `conv_scripted.py` は、チェックポイントの `params` から `source_lang`・`target_lang` などを読み直します（`load_by_vocab`）。そのため `training.ipynb` の推論セルが `--source_lang kana --target_lang kanji` を指定していても、実際の向きはチェックポイント（漢字→カナ）に従います。
- `training_r.ipynb` は `generate.py` の結果を `$DIR/generate.txt` に書きますが、`evaluate.py` には `$DIR/generate_r.txt` を渡しています。このままでは評価セルが失敗するか、別の結果を集計します（未検証）。また `generate.txt` は `training.ipynb` の結果と同じパスのため上書きされます。
- `conv_scripted.py` の `main()` は、引数を解析する前に `../version.txt` を読みます。リポジトリ root に `version.txt` はないため、ノートブックの変換セルは `FileNotFoundError` で止まると推測します（未検証）。実行前に `version.txt`（1 行目に版）を用意するか、コードを直す必要があります。

### 4.3 出力物（`conv_scripted.py`）

| train での出力（`model/model.<版>/`） | core のプロパティ | core 内のパス |
|-------------------------------|------------------|---------------|
| `encoder_<版>.pt` | `AI_ENCODER` | `/ai/encoder_<版>.pt` |
| `decoder_<版>.pt` | `AI_DECODER` | `/ai/decoder_<版>.pt` |
| `generator_<版>.pt` | `AI_GENERATOR` | `/ai/generator_<版>.pt` |
| `positional_encoding_<版>.pt` | `AI_POSENC` | `/ai/positional_encoding_<版>.pt` |
| `src_tok_emb_<版>.pt` / `tgt_tok_emb_<版>.pt` | `AI_SRCEMB` / `AI_TGTEMB` | `/ai/…` |
| `vocab_src_<版>.txt` / `vocab_tgt_<版>.txt` | `AI_SRCVOCAB` / `AI_TGTVOCAB` | `/ai/…` |
| `params_<版>.json` | `AI_PARAMS` | `/ai/params_<版>.json` |
| `script_<版>.pt`（モデル全体） | （core の設定にはない） | — |

カナ→漢字は `model/model_r.<版>/` に `*_r_<版>.*` で出力し、core では `/ai_r/` と `AI_R_*` を使います。

## 5. 2 値分類モデル（`ai_j` / `ai_e`）

アルゴリズムの詳細は [training_j.md](../../train/training_j.md)、[training_e.md](../../train/training_e.md)、[training_bc.md](../../train/training_bc.md) にあります。ここでは要点だけを示します。

### 5.1 データセット作成（`dataset_j.ipynb` / `dataset_e.ipynb`、事実）

| 項目 | 日本人用（`dataset_j`） | 外国人用（`dataset_e`） |
|------|------------------------|------------------------|
| 正例の抽出 | `reliable`＋`unreliable` から、氏名が全角英字のみの組を除き、カナがカタカナのみの組 | 同、氏名が全角英字のみの組 |
| 正規化 | 英数字を全角大文字に、長音記号の揺れを `ー` に、`カ゛` などを 1 文字の濁音に統一 | 同左 |
| 分割 | 重複を除いてシャッフルし 8:1:1。train に単漢字（`tankanji`）を追加 | 同左。train にさらに CMUdict（`arpakana` でカナ化）とヘボン式ローマ字表を追加 |
| 負例 | 難易度別に生成（Easy: 同じ長さのランダムなカナ、Medium: 長さ ±1、Hard: 1 文字置換、VeryHard: 濁点・拗音などの微修正）。比率 `RATIO=[0.25,0.25,0.25,0.25]`。既知の正例と重なる負例は採用しない | 同左 |
| 乱数種 | `set_seed(42)` | 同左 |

出力形式（事実）: `dataset3/dataset_j.<版>/` に `train_j.csv.gz`、`valid_j.csv.gz`、`test_j.csv.gz`（外国人用は `dataset3/dataset_e.<版>/` に `_e`）。ヘッダーは `kanji_kana,flag`、各行は `<漢字>_<カナ>,<1 または 0>`（1 = 正例、0 = 負例）。valid/test からは train と同じ組を除きます（insample check）。

`dataset_e.ipynb` は実行時に `wget` で CMUdict（`cmudict-0.7b.txt`）を取得し、`pip install arpakana` を実行し、`cmudict.txt` と `hepburn_katakana_zenkaku.csv` を `train/` に書き出します（事実）。

**置き場所の不一致（事実）**: データセット作成ノートブックの出力先は `dataset3/dataset_j|e.<版>/` ですが、学習ノートブックの `DATA_DIR` は `dataset/dataset_j|e.<版>/` です。学習前に CSV を移すか、どちらかの設定を揃える必要があります（[training_j.md](../../train/training_j.md) の 1.3 節にも記載）。

### 5.2 構造と学習（`training_j.ipynb` / `training_e.ipynb`、事実）

| 項目 | 内容 |
|------|------|
| 入力 | `漢字_カナ` を正規化後に文字単位で ID 化し、`<bos> 漢字 <sep> カナ <eos>` とする。`max_len`=100 に `<pad>`（ID 0）で揃える |
| 語彙 | `<pad>`=0、`<unk>`=1、`<bos>`=2、`<eos>`=3、`<sep>`=4、全角空白=5 に続けて train の文字（`●`、`＿` などは除く） |
| 構造 | `NameTransformer`: 埋め込み → `PositionalEncoding` → `TransformerEncoder` → padding を除いた平均プーリング → `layer_norm` → MLP ヘッド（Linear → GELU → Dropout → Linear で 2 クラス） |
| `d_model` / `nhead` / `num_layer` | 256 / 4 / 4 |
| `dropout` | 0.1 |
| `batch_size` | 64 |
| `epochs` / `warmup_epochs` | 100 / 10（`debug=True` のとき `epochs=2`） |
| `lr` | 3e-4。ウォームアップ＋コサイン（`use_cosine=True`） |
| 最適化 | Adam（`weight_decay=1e-4`）、勾配クリップ `grad_clip=0.5` |
| early stop | `patience`=5、`min_delta`=1e-4 |
| hard negative | `use_hard_negative=True`、`hardK=4`（学習中のモデルが誤りやすい負例を追加） |
| 未使用の設定 | `noblank_ratio=0.2`（空白除去関数）、連結によるデータ拡張関数、`ANALYSIS_DIR='/mnt/data'` は定義されているが、現在の実行セルでは使われない |
| 出力先 | `MODEL_DIR=model/model_j.<版>`（外国人用 `model_e`）、`LOG_DIR=logs/logs_j.<版>`（同 `logs_e`） |

`MODEL_DIR/best.pth` がすでにあると、学習セルは学習を行いません（`if not os.path.exists(...)`、事実）。再学習するときは新しい版・出力先を使ってください。

### 5.3 出力物

| train での出力（`model/model_j.<版>/`） | core のプロパティ | core 内のパス |
|------------------------------|------------------|---------------|
| `best.pth`（チェックポイント） | — | （`build.ipynb` はコピーしない） |
| `model_scripted_j_<版>.pt` | `AI_CLASSIFY_J` | `/ai_j/model_scripted_j_<版>.pt` |
| `params_j_<版>.json`（`char2id` を除くパラメータ） | `AI_CLASSIFY_J_PARAM` | `/ai_j/params_j_<版>.json` |
| `char2id_j_<版>.json` | `AI_CLASSIFY_J_VOCAB` | `/ai_j/char2id_j_<版>.json` |
| `char2id.json`、`*_extend.csv.gz` など | — | 中間ファイル（`char2id.json` は `build.ipynb` がコピーする） |

外国人用は `_j` を `_e` に読み替えます（`/ai_e/`、`AI_CLASSIFY_E*`）。TorchScript 化のダミー入力の長さは `max_len=20` で、日本人用は全要素 1、外国人用は先頭だけ 1 のテンソルを使います（事実）。

## 6. 実行方法

### 6.1 必要環境

| 項目 | 内容 |
|------|------|
| [../../requirements.txt](../../requirements.txt) | beautifulsoup4、ipykernel、lxml、mojimoji、numpy、pandas、regex、requests、torch、tokenizers、tensorboard、matplotlib、arviz、seaborn、Cython、jaconv（版の指定なし） |
| ノートブック内で追加するもの | `pip install arpakana`（`dataset_e.ipynb`）、`wget`（同） |
| Python | 3.11 を想定（[../INTERNAL_SPEC.md](../specifications/INTERNAL_SPEC.md)） |

`requirements.txt` に Jupyter 本体は含まれません。ノートブックを開く環境（VS Code、JupyterLab など）は別途用意してください（推測）。

### 6.2 実行手順（未検証）

```bash
# リポジトリ root で
python -m venv venv && . venv/bin/activate
pip install -r requirements.txt
cd train
# 生成モデル: dataset.ipynb → training.ipynb（漢字→カナ）/ training_r.ipynb（カナ→漢字）
# 2 値分類:   dataset_j.ipynb → training_j.ipynb、dataset_e.ipynb → training_e.ipynb
```

- ノートブックは `train/` をカレントディレクトリとし、`../dict/data/data.<版>` を参照します。先に [dict.md](dict.md) の手順で辞書を作ってください。
- 版を変えるときは、各ノートブック先頭の `ver` と [../../core/build.ipynb](../../core/build.ipynb) の `version` を揃えます。
- 既存の `model/`・`dataset/` を上書きしないよう、新しい版名（出力先）を使うことを勧めます。
- 生成モデルの TorchScript 変換は 4.2 節の `version.txt` の問題に注意してください。
- 学習後、`core/` で `build.ipynb` を実行して jar を作ります（[core.md](core.md)）。

### 6.3 ファインチューニング（`finetuning.ipynb`）

`https://kktg.digital.go.jp/public/core/1.6.1o/` から `ai/checkpoint_best.pt` と `dataset/valid.jsonl` を `curl` で取得し、難読名 7 組を 30,000 件に増やした train で再学習する例です（事実）。ただし現在のリポジトリでは次の理由でそのままでは動かないと推測します（未検証）。

- `from generate import KanjiKanaTransformerTest, Result, Args` の `Result`、`Args` は `generate.py` に定義されていません。
- 学習セルが呼ぶ `char_model.py` は `train/` にありません（同等の引数を持つのは `transformer_model.py`）。
- `format.py` に `--src_key`・`--tgt_key` 引数はありません。
