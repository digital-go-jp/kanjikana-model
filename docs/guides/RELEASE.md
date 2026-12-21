# GitHub へのリリース手順

> 非公開版 `2.0` のリリース時の記録である。コマンド、対象リポジトリ、環境は公開版 `2.0o` の現行手順として検証していない。

本リポジトリ（`digital-go-jp/kanjikana-private`）の GitHub Release を作る手順です。リリースには CycloneDX 形式の SBOM を必ず添付します。SBOM はライセンスの記録と脆弱性の追跡に使います。

サポートサイトと S3 へのリソース公開は別の手順です。

## 1. 添付するもの

SBOM は**タグのソース**から生成します。GitHub の依存関係グラフ（Dependency graph の Export SBOM）は使いません。既定ブランチの状態を表し、タグのソースと一致しないためです。

| ファイル | 内容 | 生成ツール |
|---|---|---|
| `kanjikana-<版>-source.cdx.json` | ソース全体の Python 依存。`requirements.txt` と `requirements_torch.txt` の宣言 | cyclonedx-bom（`cyclonedx-py`） |
| `kanjikana-<版>-core.cdx.json` | `kanjikana_core` の JAR にリンクされるモジュール（compile・runtime スコープ） | cyclonedx-maven-plugin |
| `kanjikana-<版>-api.cdx.json` | `kanjikana_api` にリンクされるモジュール（compile・runtime スコープ） | cyclonedx-maven-plugin |
| `SHA256SUMS` | 上記ファイルの SHA-256 | `shasum` |

形式は CycloneDX 1.6 の JSON です。AI モデルや辞書などのデータは含みません。

## 2. 前提

- `git`、`gh`（`repo` の書き込み権限でログイン済み）、Java 21、Maven、Python 3
- ネットワークに接続できること（Maven Central と PyPI から取得します）

## 3. 手順

以下の例は版 `2.0` の場合です。コマンドはリポジトリ root から実行します。

### 3.1 タグを作る

リリースするコミット（例：`v2.0` ブランチの先頭）にタグを付けて push します。既存のタグは付け直しません。

```bash
VER=2.0
git fetch origin --tags
git tag "$VER" origin/v2.0      # タグが既にあれば不要
git push origin "$VER"
```

### 3.2 タグのソースを取り出す

作業ツリーの変更が SBOM に混ざらないよう、別の worktree に取り出します。出力先は既存のものを上書きしないよう、新しいディレクトリにします。

```bash
WT=/tmp/kk-$VER
OUT=/tmp/sbom-$VER
git worktree add --detach "$WT" "$VER"
mkdir "$OUT"                     # 既にあればエラーで止まる
```

### 3.3 core の SBOM

`pom.xml` はテンプレートの `VER` を置き換えて作ります（`core/01_build.ipynb` と同じ処理）。

```bash
cd "$WT/core"
sed "s/VER/$VER/" pom.xml.template > pom.xml
mvn -q -B org.cyclonedx:cyclonedx-maven-plugin:2.9.1:makeBom \
  -DincludeTestScope=false -DincludeProvidedScope=false -DincludeSystemScope=false \
  -DoutputFormat=json -DoutputName=bom
cp target/bom.json "$OUT/kanjikana-$VER-core.cdx.json"
```

### 3.4 api の SBOM

api は `kanjikana_core` に依存します。`~/.m2` にある手元の JAR を使わないよう、一時的なローカルリポジトリに、同じタグの core をインストールしてから生成します。

```bash
M2=/tmp/m2-$VER
cd "$WT/core"
mvn -q -B -Dmaven.repo.local="$M2" -DskipTests -Dassembly.skipAssembly=true install
cd "$WT/api"
sed "s/VER/$VER/;s/WEB/$VER/" pom.xml.template > pom.xml
mvn -q -B -Dmaven.repo.local="$M2" org.cyclonedx:cyclonedx-maven-plugin:2.9.1:makeBom \
  -DincludeTestScope=false -DincludeProvidedScope=false -DincludeSystemScope=false \
  -DoutputFormat=json -DoutputName=bom
cp target/bom.json "$OUT/kanjikana-$VER-api.cdx.json"
```

ここでインストールした core の JAR には辞書と AI モデルが入っていません。そのため、api の SBOM にある `kanjikana_core` のハッシュは、配布する JAR と一致しません。2.0 では、このハッシュを SBOM から削除しました（3.6）。

### 3.5 ソース全体の SBOM

```bash
python3 -m venv /tmp/cdx-venv
/tmp/cdx-venv/bin/pip install cyclonedx-bom==9.0.2
cat "$WT/requirements.txt" "$WT/requirements_torch.txt" > /tmp/req-$VER.txt
/tmp/cdx-venv/bin/cyclonedx-py requirements /tmp/req-$VER.txt \
  --sv 1.6 --of JSON --output-reproducible --mc-type application \
  -o "$OUT/kanjikana-$VER-source.cdx.json"
```

バージョンを固定していないパッケージは、警告が出てバージョンなしで記録されます。

### 3.6 タグの情報を加える

どのソースから作ったかを追えるように、各 SBOM の `metadata.properties` にタグとコミットを加えます。source の SBOM は主コンポーネントがないため、`kanjikana` / `<版>` を設定します。api の `kanjikana_core` のハッシュも削除します。

```bash
COMMIT=$(git -C "$WT" rev-parse HEAD)
python3 - "$OUT" "$VER" "$COMMIT" <<'PY'
import json, sys, pathlib
out, ver, commit = pathlib.Path(sys.argv[1]), sys.argv[2], sys.argv[3]
for f in sorted(out.glob("*.cdx.json")):
    bom = json.loads(f.read_text(encoding="utf-8"))
    meta = bom.setdefault("metadata", {})
    if f.name.endswith("-source.cdx.json"):
        meta["component"] = {"type": "application", "bom-ref": "kanjikana",
                             "name": "kanjikana", "version": ver}
    meta.setdefault("properties", []).extend([
        {"name": "kanjikana:git:tag", "value": ver},
        {"name": "kanjikana:git:commit", "value": commit},
    ])
    if f.name.endswith("-api.cdx.json"):
        for c in bom.get("components", []):
            if c.get("name") == "kanjikana_core":
                c.pop("hashes", None)
    f.write_text(json.dumps(bom, ensure_ascii=False, indent=2), encoding="utf-8")
PY
```

### 3.7 検証とハッシュ

スキーマ検証に失敗したら、リリースせずに原因を調べます。

```bash
/tmp/cdx-venv/bin/pip install 'cyclonedx-python-lib[json-validation]'
/tmp/cdx-venv/bin/python - "$OUT" <<'PY'
import sys, pathlib
from cyclonedx.schema import SchemaVersion
from cyclonedx.validation.json import JsonStrictValidator
v = JsonStrictValidator(SchemaVersion.V1_6)
failed = False
for f in sorted(pathlib.Path(sys.argv[1]).glob("*.cdx.json")):
    err = v.validate_str(f.read_text(encoding="utf-8"))
    print(f.name, "OK" if err is None else err)
    failed |= err is not None
sys.exit(1 if failed else 0)
PY
cd "$OUT" && shasum -a 256 *.cdx.json > SHA256SUMS
```

### 3.8 リリースを作る

リリースノートには、変更点（`core/CHANGES.md`）と SBOM の説明・制約を書きます。2.0 のリリースノートを雛形にしてください。

```bash
gh release create "$VER" --verify-tag --title "$VER" --latest \
  --notes-file notes.md \
  "$OUT"/kanjikana-$VER-source.cdx.json \
  "$OUT"/kanjikana-$VER-core.cdx.json \
  "$OUT"/kanjikana-$VER-api.cdx.json \
  "$OUT"/SHA256SUMS
```

既にリリースがある場合は `gh release upload "$VER" <ファイル>` で添付します。同名のファイルを置き換えるときだけ `--clobber` を付けます。

### 3.9 添付を確認して後片付けする

```bash
mkdir /tmp/dl-$VER && cd /tmp/dl-$VER
gh release download "$VER" -R digital-go-jp/kanjikana-private
shasum -a 256 -c SHA256SUMS
cd - && git worktree remove --force "$WT"
rm -rf "$M2" /tmp/cdx-venv /tmp/req-$VER.txt /tmp/dl-$VER
```

`$OUT` は、リリースの証跡として必要な期間は残します。

## 4. 2.0 の実績

2026-12-18 に上記の手順で [2.0](https://github.com/digital-go-jp/kanjikana-private/releases/tag/2.0) を作りました。タグのコミットは `79fb6f2` です。

| ファイル | コンポーネント数 | ライセンス情報あり |
|---|---:|---:|
| `kanjikana-2.0-source.cdx.json` | 20 | 0 |
| `kanjikana-2.0-core.cdx.json` | 89 | 89 |
| `kanjikana-2.0-api.cdx.json` | 123 | 122（`kanjikana_core` のみなし） |

- 3 本とも CycloneDX 1.6 のスキーマ検証に通りました。
- ダウンロードした添付ファイルが `SHA256SUMS` と一致することを確認しました。
- 生成環境は macOS（arm64）、Java 21、Maven 3.10、cyclonedx-bom 9.0.2、cyclonedx-maven-plugin 2.9.1 です。

## 5. 制約

- SBOM はライセンスの記録と脆弱性の追跡の材料です。ライセンスの適合や脆弱性がないことを保証しません。
- source の SBOM は宣言だけを記録します。バージョンを固定していないパッケージは、バージョンとライセンスを含みません。推移的な依存も含みません。
- `webapp/`、`mcp/`、`sample/`、`papers/` の依存は、2.0 の SBOM に含めていません。SBOM の対象を core の JAR と API に絞ったためです。
- core と api の SBOM は Maven の依存解決の結果です。`jar-with-dependencies` に実際に同梱されるものと一致するかは確認していません。
- 生成時刻と `serialNumber` は実行ごとに変わります。そのため、Maven の SBOM のハッシュは再生成すると変わります。
