# dict モジュール（辞書の作成）

`dict/` は、漢字（またはアルファベット）とカナの対応を集めた辞書 JSON を作るノートブックとスクリプトの置き場です。
作った辞書は Java の `core/` がルールベースの判定に使い、`train/` が AI モデルの学習データにも使います。

関連文書: [../../dict/README.md](../../dict/README.md)（辞書作成の手順とスクリプトの説明）、[../INTERNAL_SPEC.md](../INTERNAL_SPEC.md)（内部仕様。辞書の使われ方）、[../MODEL.md](../MODEL.md)、[core.md](core.md)、[train.md](train.md)。

> この文書はリポジトリのコードとノートブックのセルを読んで書きました。**ノートブックは実行していません**。手順はすべて「未検証」です。
> 「事実」はコード・ファイルから読み取れる内容、「推測」はコードから確定できない解釈です。

## 1. 全体像

辞書は次の 5 ファイルにまとめ、`dict/data/data.<版>/` に置きます（事実、[merge.ipynb](../../dict/merge.ipynb)）。このリポジトリの版は `2.0o`（OSS 版）で、ノートブックに `ver='2.0o'` と直接書いています。

| ファイル | 内容 | 元の中間ファイル | core のプロパティ |
|----------|------|------------------|------------------|
| `reliable_<版>.json` | 信頼度の高い漢字とカナの組 | `jlis2_o.json` ＋ `oss2_o.json` ＋ `crawl2_o.json` | `DIC_RELIABLE` |
| `unreliable_<版>.json` | 信頼度の低い漢字とカナの組 | `seimei2_o.json`（Wikipedia の人名） | `DIC_UNRELIABLE` |
| `itaiji_<版>.json` | 異体字 → 代表字の対応 | `itaiji_o.json`（東文研、mozc、SKK） | `DIC_ITAIJI` |
| `tankanji_<版>.json` | 単漢字の読み | `tankanji_o.json`（OSS 辞書、MJ 文字情報） | `DIC_TANKANJI` |
| `statistics_<版>.json` | 漢字とカナの組の出現頻度 | `statistics2_o.json`（OSS 版では空） | `DIC_STATISTICS`（`DIC_STATISTICS_MINFREQ=4`、`DIC_STATISTICS_MAXFREQ=103`） |

**OSS 版で空になるもの（事実）**:

- [statistics.ipynb](../../dict/statistics.ipynb) は `echo "{}" > statistics_o.json` で空の統計辞書を作るだけです。
- [replace.ipynb](../../dict/replace.ipynb) は `jlis_o.json` と `crawl_o.json` を読みますが、このリポジトリにはこれらを作るノートブックもスクリプトもありません。実行前に空の辞書（`{}`）を用意する必要があると推測します（未検証）。

`dict/data/` と中間 JSON は [dict/.gitignore](../../dict/.gitignore)（`*.json`、`data*`）で Git の管理外です。リポジトリには成果物が含まれていません（事実）。

## 2. ノートブックとスクリプト

[dict/README.md](../../dict/README.md) が示す実行順は 1 → 5 の順です（事実。実行結果は未検証）。

| 順 | ノートブック | 役割 | 主な出力（`dict/` 直下） |
|----|-------------|------|------------------------|
| 1 | [dictionary.ipynb](../../dict/dictionary.ipynb) | `oss/` 下で各 OSS 辞書（canna、freewnn、ipadic、kakasi、mj、mozc、neologd、skk）と Wikipedia のダンプをダウンロードし、各ディレクトリのスクリプトで `dict.txt`（単語）、`tankanji.txt`（単漢字）、`itaiji.txt`（異体字）を作る。最後に [merge2.py](../../dict/merge2.py) で JSON に統合 | `oss_o.json`、`tankanji_o.json`、`itaiji_o.json`、`seimei_o.json` |
| 2 | [itaiji.ipynb](../../dict/itaiji.ipynb) | 異体字の組を集め、グループごとに代表字を決める（7 章） | `itaiji_o.json`（1 の同名ファイルを**上書き**） |
| 3 | [statistics.ipynb](../../dict/statistics.ipynb) | 空の統計辞書を作る | `statistics_o.json`（`{}`） |
| 4 | [replace.ipynb](../../dict/replace.ipynb) | `itaiji_o.json` で各辞書の見出し（漢字）の異体字を代表字に置き換える。置換で重複した組は `dics` を和集合で統合 | `jlis2_o.json`、`oss2_o.json`、`crawl2_o.json`、`seimei2_o.json`、`statistics2_o.json` |
| 5 | [merge.ipynb](../../dict/merge.ipynb) | `reliable` = jlis2 ＋ oss2 ＋ crawl2、`unreliable` = seimei2。itaiji・tankanji・statistics2 は版名を付けてコピー。最後に `crawl2_o.json`、`jlis2_o.json`、`oss2_o.json` を削除 | `data/data.2.0o/*_2.0o.json`、`reliable_o.json` |

スクリプト（事実）:

| スクリプト | 役割 |
|-----------|------|
| [merge2.py](../../dict/merge2.py) | 1 行 1 組のテキスト（`漢字,カナ` またはタブ区切り）を `--jsonfile` の JSON に追記する。漢字は `mojimoji.han_to_zen().upper()` で全角・大文字に、カナは `jaconv.hira2kata` でカタカナにする。先頭が `name` の行は読み飛ばす。`dics` の重複は除く |
| [oss/merge.py](../../dict/oss/merge.py) | `merge2.py` と同じ形式の JSON を作るが、漢字の全角化・大文字化をしない。ノートブックからは呼ばれていない |
| [oss/tankan.py](../../dict/oss/tankan.py) | `dict.txt` から漢字側が 1 文字の組だけを抜き出して `tankanji.txt` を作る |
| [oss/cat.py](../../dict/oss/cat.py) | 2 つのテキストファイルを連結する。ノートブックからは呼ばれていない |
| [count.py](../../dict/count.py) | 辞書 JSON の組（漢字×カナ）の数を数える。`--infile` の既定値 `seimei/seimei.json` は現在の配置と合っていない |

各 OSS 辞書の抽出スクリプト（`oss/<辞書名>/*.py`）の説明は [dict/README.md](../../dict/README.md) にあります。

## 3. 辞書作成パイプライン

```mermaid
flowchart TD
  subgraph SRC[出典]
    O["oss/<br/>canna, freewnn, ipadic, kakasi,<br/>mj, mozc, neologd, skk"]
    W["oss/wikipedia/<br/>jawiki ダンプ"]
    TB["東文研の異体字リスト<br/>(itaiji/tobunken/)"]
    DT["daitai/*.dat<br/>JIS 水準・学年の一覧<br/>(別途用意)"]
  end
  O -- dictionary --> OJ["oss_o.json<br/>tankanji_o.json"]
  W -- dictionary --> SJ["seimei_o.json"]
  TB -- itaiji --> IJ["itaiji_o.json"]
  O -- "mozc / skk の itaiji.txt" --> IJ
  DT -- itaiji --> IJ
  E["statistics (空)"] --> STJ["statistics_o.json"]
  X["jlis_o.json / crawl_o.json<br/>(作成するノートブックなし)"]
  IJ -- replace --> R2["jlis2 / oss2 / crawl2 /<br/>seimei2 / statistics2 _o.json"]
  OJ --> R2
  SJ --> R2
  STJ --> R2
  X --> R2
  R2 -- merge --> OUT["data/data.2.0o/<br/>reliable_2.0o.json<br/>unreliable_2.0o.json<br/>itaiji_2.0o.json<br/>tankanji_2.0o.json<br/>statistics_2.0o.json"]
  IJ -- merge --> OUT
  OJ -- "merge (tankanji)" --> OUT
  OUT -- "core/build.ipynb でコピー" --> CORE["core/src/main/resources/dict/"]
  CORE -- DictPoolMain --> POOL["dict_2.0o.dat"]
  OUT --> TR["train/ の学習データ"]
```

## 4. サブディレクトリ

| ディレクトリ | リポジトリにある内容（事実） | 備考 |
|-------------|----------------------------|------|
| [oss/](../../dict/oss) | OSS 辞書ごとのサブディレクトリ（`canna`、`freewnn`、`ipadic`、`kakasi`、`mj`、`mozc`、`neologd`、`skk`、`wikipedia`）と抽出スクリプト、共通スクリプト（`tankan.py`、`merge.py`、`cat.py`）。ダウンロードしたデータは含まない | README はない。説明は [dict/README.md](../../dict/README.md) |
| [oss/wikipedia/](../../dict/oss/wikipedia) | Wikipedia の本文冒頭から「人名（読み）」の形を抜き出すスクリプト（`extract_wiki.py`、`extract_name.py`、`select_name.py`、`dict_name.py`）と照合用の `check_dict.py`、`check_tankanji.py` | `dictionary.ipynb` は `check_dict.py` で `dict_add.txt` を作るが、`seimei_o.json` には `dict.txt` を使う（事実） |
| [daitai/](../../dict/daitai) | [README](../../dict/daitai/README.md) のみ | 代表字の選定に使う `jisdai1〜4.dat`、`syogaku.dat`、`cyugaku.dat`、`koukou.dat` は「別途用意すること」とされ、`.gitignore`（`*dat`）で管理外 |
| [itaiji/](../../dict/itaiji) | `.gitignore` と空のサブディレクトリ `mozc/`、`skk/`（それぞれ `.gitignore` のみ） | `itaiji.ipynb` が使う `itaiji/tobunken/` と `extract.py` はリポジトリにない（事実）。`mozc/`、`skk/` はノートブックから使われていない（`itaiji.ipynb` は `../oss/mozc/itaiji.txt`、`../oss/skk/itaiji.txt` を読む） |

## 5. 中間 JSON の意味

`dict/` 直下に作られる JSON です（事実。いずれも Git の管理外）。

| ファイル | 意味 | 作成 | 使われ方 |
|----------|------|------|----------|
| `oss_o.json` | OSS 辞書（canna、freewnn、ipadic、kakasi、mozc、neologd、skk）の漢字とカナの組 | dictionary | replace → reliable |
| `tankanji_o.json` | 単漢字の読み（上記 OSS 辞書＋`mj`） | dictionary | merge → `tankanji_<版>.json`（異体字の置換はしない） |
| `itaiji_o.json` | dictionary では kakasi、mozc、skk の異体字の組。itaiji が同じパスに異体字 → 代表字の辞書を**上書き**する | dictionary、itaiji | replace の置換、merge → `itaiji_<版>.json` |
| `seimei_o.json` | Wikipedia の人名 | dictionary | replace → unreliable |
| `statistics_o.json` | 空の辞書 | statistics | replace → statistics |
| `jlis_o.json`、`crawl_o.json` | replace の入力。作成するノートブックはない | — | replace → reliable |
| `*2_o.json` | 異体字を代表字に置き換えた後の辞書 | replace | merge の入力。`crawl2`、`jlis2`、`oss2` は merge で削除。`seimei2`、`statistics2` は残る |
| `reliable_o.json` | merge が作る reliable の作業ファイル | merge | `data/data.<版>/reliable_<版>.json` にコピー |

## 6. 出力ファイルの形式

### 6.1 reliable / unreliable / tankanji / 中間辞書（共通形式）

```json
{
  "<漢字>": {
    "<カナ>": { "dics": ["<出典名>", "..."] }
  }
}
```

- 漢字: 全角・英大文字。カナ: 全角カタカナ。正規化は [merge2.py](../../dict/merge2.py) が行います（事実）。
- `dics` の出典名は `merge2.py` の `--dicname`（`canna`、`freewnn`、`ipadic`、`kakasi`、`mozc`、`neologd`、`skk`、`mj`、`wikipedia`）です。`merge2.py` は重複を除きますが、`merge.ipynb` の `merge()` は重複を除かずに連結します（事実）。

### 6.2 itaiji_<版>.json

```json
{ "<異体字>": { "<代表字>": { "dics": ["tobunken_itaiji", "mozc_itaiji", "skk_itaiji"] } } }
```

### 6.3 statistics_<版>.json

core は次の形式を読めます（`DictPool.load`、事実）。OSS 版では中身が空です。

```json
{ "<漢字>": { "<カナ>": { "freq": 11, "dics": ["statistics"] } } }
```

`freq` があり `DIC_STATISTICS_MINFREQ`（4）未満の組は読み飛ばし、`freq` が正なら `DictProbs.calcStatisticsProbs` で確率に変換します（事実）。`replace.ipynb` は置換で見出しが重複した組を `{'dics': …}` だけで作り直すため、その組の `freq` は落ちます（事実）。

## 7. 異体字の代表字の選び方（itaiji.ipynb、事実）

1. 東文研（`tobunken/tobunken_itaiji.txt`）、mozc（`../oss/mozc/itaiji.txt`）、SKK（`../oss/skk/itaiji.txt`）の異体字の組を双方向で集める（`pair`。ファイルには保存しない）。kakasi の異体字は使わない。
2. 組をたどって異体字のグループを作る（線形の走査で、Union-Find ではない）。
3. グループの中から代表字を 1 つ選ぶ。
   - 各字の「水準」を求める: ひらがな・カタカナ（旧仮名などを除く）は 0、小学校・中学校・高校で習う字は 1〜3、JIS 第 1〜4 水準は 4〜7、どれでもなければ 7。
   - 水準が最も小さい字を選ぶ。ただし初期値が 5 のため、グループ内に水準 4（JIS 第 1 水準）以下の字がなければ、コードポイントが最小の字を選ぶ。
4. 特定の 1 字（`䨠`）を含む組は除外する。

[daitai/README.md](../../dict/daitai/README.md) は「JIS 水準の低い方を優先し、同じ水準なら小・中・高の順」と書いていますが、`itaiji.ipynb` は学年を JIS 水準より先に比べます（コードを比較、事実）。また、初期値 5 のため JIS 第 2〜4 水準の字は区別されません（コードを読んだ所見、未検証）。

## 8. core での読み込み

1. [../../core/build.ipynb](../../core/build.ipynb) が `../dict/data/data.<版>/*json` を `core/src/main/resources/dict/` にコピーします（`version='2.0o'`）。リポジトリの `core/src/main/resources/dict/` は空です（事実）。
2. [../../core/kanjikana.properties](../../core/kanjikana.properties) の `DIC_RELIABLE=/dict/reliable_${project.version}.json` などで読み込み先を指定します。`build.ipynb` は `${project.version}` を版に置き換えて `core/src/main/resources/kanjikana.properties` に書き出します（事実）。
3. `build.ipynb` は jar を作った後、`DictPoolMain`（`core/src/main/java/jp/go/digital/kanjikana/core/engine/dict/DictPoolMain.java`）で 5 辞書を正規化あり・なしの両方で読み込み、`ObjectOutputStream` で `src/main/resources/dict_<版>.dat`（`DIC_POOL=/dict_${project.version}.dat`）に保存して、jar を作り直します（事実）。統計辞書だけは `DIC_STATISTICS_MINFREQ` で絞り込みます。
4. 実行時は `DictPool` が `DIC_POOL` をクラスパスから読み込み、プールにない辞書はクラスパスの JSON から読みます（事実）。`DictPoolMain` が保存するキーは `<リソース>_<正規化>`、`DictPool.load` が探すキーは `<リソース>_<正規化>_<最小頻度>` で形式が違うため、プールが使われず毎回 JSON を読んでいる可能性があります（コードを読んだ所見、未検証）。
5. 読み込むクラスは `core/src/main/java/jp/go/digital/kanjikana/core/engine/dict/impl/` の `DictReliable`、`DictUnReliable`、`DictItaiji`、`DictTankanji`、`DictStatistics` と、その `Normalized` 版です（ほかに `DictAsIs`、`DictItaijiDummy`）。判定での使われ方は [../INTERNAL_SPEC.md](../INTERNAL_SPEC.md) と [core.md](core.md) を参照してください。

## 9. train での利用（事実）

`train/` のノートブック（`dataset.ipynb`、`dataset_j.ipynb` など）は `../dict/data/data.<版>/` の `reliable_<版>.json`、`unreliable_<版>.json`、`tankanji_<版>.json` を学習データに使います。詳しくは [train.md](train.md) を参照してください。

## 10. ライセンス・出典と公開の注意

| 出典 | 注意 |
|------|------|
| OSS 辞書（canna、freewnn、ipadic、kakasi、mozc、neologd、skk） | 辞書ごとにライセンスが違います。リポジトリ内には個別のライセンス記載がないため、利用前に各配布元で確認してください（ルートの README も「各データのライセンスを確認すること」としています） |
| MJ 文字情報一覧表（`mji.00602.xlsx`） | CC BY-SA 2.1 JP（[dict/README.md](../../dict/README.md) に記載、事実） |
| Wikipedia | 一般には CC BY-SA（一般的な情報、要確認）。抽出に誤りを含む可能性があるため unreliable に入れます |
| 東文研の異体字リスト | 利用条件はリポジトリ内に記載がありません（未確認） |
| JIS 水準・学年の一覧（`daitai/*.dat`） | 入手元はリポジトリ内に記載がありません（未確認） |

その他の注意（事実）:

- `dictionary.ipynb` と `itaiji.ipynb` のダウンロードは `wget --no-check-certificate` を使う箇所があり、TLS の証明書検証を無効にしています。リポジトリのセキュアコーディング規約に反するため、再実行時は証明書検証を有効にすることを推奨します。
- `dictionary.ipynb` の mozc のセルは `MOZC='3.33.6133'` をダウンロードしますが、`unzip 2.31.5851.102.zip` と別の版のファイル名を展開しています。そのままでは展開に失敗すると推測します（未検証）。
- `itaiji.ipynb` は `itaiji/tobunken/extract.py` と `daitai/*.dat` を前提とします。いずれもリポジトリにないため、事前に用意する必要があります。
- 必要環境: Python 3.11、[../../requirements.txt](../../requirements.txt)。ノートブック内で `pip install wget xlsx2csv` を実行し、`nkf`、`wget`、`curl`、`unzip`、`xz` などのコマンドも使います。
