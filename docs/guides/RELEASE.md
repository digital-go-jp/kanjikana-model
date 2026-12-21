# 2.0o の GitHub リリース手順

公開リポジトリ `digital-go-jp/kanjikana-model` の `2.0o` を対象とする。GitHub Release には、タグのソースから生成した CycloneDX 形式の SBOM を添付し、ライセンスの記録と脆弱性の追跡に利用する。サポートサイトへのリソース公開は別の手順である。

## 1. 添付するもの

| ファイル | 内容 | 生成ツール |
|---|---|---|
| `kanjikana-2.0o-source.cdx.json` | ソースの `requirements.txt` に宣言された Python 依存 | cyclonedx-bom |
| `kanjikana-2.0o-core.cdx.json` | Core の compile・runtime 依存 | cyclonedx-maven-plugin |
| `kanjikana-2.0o-api.cdx.json` | API の compile・runtime 依存 | cyclonedx-maven-plugin |
| `SHA256SUMS` | 上記ファイルの SHA-256 | `shasum` |

SBOM は CycloneDX 1.6 の JSON 形式である。GitHub の依存関係グラフの Export SBOM は、リリースタグではなく既定ブランチを対象とするため使わない。SBOM の対象と制約は[4章](#4-制約)を確認すること。

## 2. 前提

- `git`、書き込み権限でログイン済みの `gh`、Java 25、Maven、Python 3.11 以上、`shasum`
- Maven Central と PyPI に接続できること
- リリースするコミットを確認済みであること
- 既存のタグ・リリースを確認し、付け直しや上書きをしないこと

以下は同じシェルでリポジトリのルートから順に実行する。操作に失敗した場合は原因を解消してから続行する。

## 3. 手順

### 3.1 タグを確認・作成する

次は `v2.0o` ブランチの先頭をリリースする場合の例である。`git show` で対象コミットを確認する。別のコミットをリリースする場合は `COMMIT` を変更する。

```bash
VER=2.0o
REPO=digital-go-jp/kanjikana-model
git fetch origin v2.0o --tags
COMMIT=$(git rev-parse 'origin/v2.0o^{commit}')
git show --no-patch "$COMMIT"
git tag -l "$VER"
git ls-remote --tags origin "refs/tags/$VER"
```

ローカルおよびリモートに同名タグがないことを確認し、タグを作成する。既存のタグは付け直さず、対象コミットを確認して使用する。

```bash
git tag "$VER" "$COMMIT"
git push origin "refs/tags/$VER"
```

### 3.2 タグのソースと作業領域を用意する

既存の作業ツリーや出力を使わないよう、新しい一時ディレクトリと worktree を作る。以下では各パスに空白が含まれていてもよい。

```bash
ROOT=$(git rev-parse --show-toplevel)
WORK=$(mktemp -d "${TMPDIR:-/tmp}/kanjikana-${VER}.XXXXXX")
WT="$WORK/source"
OUT="$WORK/sbom"
M2="$WORK/m2"
git worktree add --detach "$WT" "refs/tags/$VER"
mkdir "$OUT" "$M2"
```

### 3.3 Core と API の SBOM

タグの `pom.xml` を使い、独立した Maven ローカルリポジトリに同じタグの Core をインストールする。これにより、既存のローカル JAR を API の依存解決に使わない。

```bash
mvn -B -f "$WT/core/pom.xml" -Dmaven.repo.local="$M2" \
  -DskipTests -Dassembly.skipAssembly=true install
mvn -B -f "$WT/core/pom.xml" -Dmaven.repo.local="$M2" \
  org.cyclonedx:cyclonedx-maven-plugin:2.9.1:makeBom \
  -DincludeTestScope=false -DincludeProvidedScope=false -DincludeSystemScope=false \
  -DoutputFormat=json -DoutputName=bom
cp "$WT/core/target/bom.json" "$OUT/kanjikana-$VER-core.cdx.json"

mvn -B -f "$WT/api/pom.xml" -Dmaven.repo.local="$M2" \
  org.cyclonedx:cyclonedx-maven-plugin:2.9.1:makeBom \
  -DincludeTestScope=false -DincludeProvidedScope=false -DincludeSystemScope=false \
  -DoutputFormat=json -DoutputName=bom
cp "$WT/api/target/bom.json" "$OUT/kanjikana-$VER-api.cdx.json"
```

ここでインストールする Core の JAR は、タグに含まれない辞書と学習済みモデルを含まない。そのハッシュは配布 JAR のものではないため、API の SBOM から削除する。

### 3.4 ソースの SBOM

```bash
python3 -m venv "$WORK/venv"
"$WORK/venv/bin/python" -m pip install 'cyclonedx-bom==9.0.2' 'cyclonedx-python-lib[json-validation]'
"$WORK/venv/bin/cyclonedx-py" requirements "$WT/requirements.txt" \
  --sv 1.6 --of JSON --output-reproducible --mc-type application \
  -o "$OUT/kanjikana-$VER-source.cdx.json"
```

バージョンを固定していないパッケージは警告が出て、バージョンなしで記録される。

### 3.5 タグとコミットの情報を加える

各 SBOM の `metadata.properties` にタグとコミットを記録する。source の SBOM には主コンポーネントを設定し、API の SBOM では Core のハッシュを削除する。

```bash
COMMIT=$(git -C "$WT" rev-parse HEAD)
"$WORK/venv/bin/python" - "$OUT" "$VER" "$COMMIT" <<'PY'
import json, sys, pathlib

out, ver, commit = pathlib.Path(sys.argv[1]), sys.argv[2], sys.argv[3]
for kind in ("source", "core", "api"):
    f = out / f"kanjikana-{ver}-{kind}.cdx.json"
    bom = json.loads(f.read_text(encoding="utf-8"))
    meta = bom.setdefault("metadata", {})
    if kind == "source":
        meta["component"] = {"type": "application", "bom-ref": "kanjikana",
                             "name": "kanjikana", "version": ver}
    meta.setdefault("properties", []).extend([
        {"name": "kanjikana:git:tag", "value": ver},
        {"name": "kanjikana:git:commit", "value": commit},
    ])
    if kind == "api":
        for component in bom.get("components", []):
            if component.get("name") == "kanjikana_core":
                component.pop("hashes", None)
    f.write_text(json.dumps(bom, ensure_ascii=False, indent=2), encoding="utf-8")
PY
```

### 3.6 検証とハッシュ

3 ファイルすべてのスキーマ検証に成功したことを確認する。失敗した場合はリリースしない。

```bash
"$WORK/venv/bin/python" - "$OUT" "$VER" <<'PY'
import sys, pathlib
from cyclonedx.schema import SchemaVersion
from cyclonedx.validation.json import JsonStrictValidator

out, ver = pathlib.Path(sys.argv[1]), sys.argv[2]
validator = JsonStrictValidator(SchemaVersion.V1_6)
failed = False
for kind in ("source", "core", "api"):
    f = out / f"kanjikana-{ver}-{kind}.cdx.json"
    error = validator.validate_str(f.read_text(encoding="utf-8"))
    print(f.name, "OK" if error is None else error)
    failed |= error is not None
sys.exit(1 if failed else 0)
PY
```

検証に成功した場合のみ、ハッシュを作成する。

```bash
(cd "$OUT" && shasum -a 256 \
  "kanjikana-$VER-source.cdx.json" "kanjikana-$VER-core.cdx.json" \
  "kanjikana-$VER-api.cdx.json" > SHA256SUMS)
```

### 3.7 リリースを作成する

[更新履歴](../../CHANGES.md)と SBOM の説明・制約をもとに、`$WORK/notes.md` にリリースノートを用意する。同名のリリースがないことを確認してから作成する。

```bash
gh release create "$VER" -R "$REPO" --verify-tag --title "$VER" \
  --notes-file "$WORK/notes.md" \
  "$OUT/kanjikana-$VER-source.cdx.json" \
  "$OUT/kanjikana-$VER-core.cdx.json" \
  "$OUT/kanjikana-$VER-api.cdx.json" \
  "$OUT/SHA256SUMS"
```

既にリリースがある場合は内容を確認し、必要なファイルだけを `gh release upload -R "$REPO" "$VER" <ファイル>` で添付する。同名ファイルを置き換える場合に限り `--clobber` を使う。

### 3.8 添付を確認する

```bash
mkdir "$WORK/download"
gh release download "$VER" -R "$REPO" -D "$WORK/download"
(cd "$WORK/download" && shasum -a 256 -c SHA256SUMS)
git -C "$ROOT" worktree remove "$WT"
```

`$WORK` 内の SBOM は必要な期間、リリースの証跡として保管する。不要になった作業領域は、パスと内容を確認してから削除する。

## 4. 制約

- SBOM はライセンスの適合や脆弱性がないことを保証しない。
- source の SBOM は `requirements.txt` の宣言のみを記録する。固定されていないバージョン、ライセンス、推移的依存は含まれない。
- Core と API の SBOM は Maven の依存解決結果であり、配布 JAR に実際に同梱される内容との一致は未検証である。辞書・学習済みモデルは含まない。
- MCP サーバやサンプルの依存はこれらの SBOM に含まれない。配布対象にする場合は別途 SBOM の対象とする。
- Maven の SBOM は生成時刻と `serialNumber` が実行ごとに変わるため、再生成するとハッシュも変わる。
