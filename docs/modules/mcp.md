# mcp-server モジュール（Spring AI MCP Server）

`mcp-server/` は、漢字カナモデルを **Model Context Protocol（MCP）** のツールとして LLM クライアントから呼び出せるようにする Java 製 MCP サーバです。Spring AI MCP Server Boot Starter を使い、**Streamable HTTP** 形式で `/mcp` エンドポイントを公開します。各ツールは REST API を経由せず、core の Java クラスを直接呼び出します。

- モジュール README: [../../mcp-server/README.md](../../mcp-server/README.md)
- 開発メモ: [../../mcp-server/.github/copilot-instructions.md](../../mcp-server/.github/copilot-instructions.md)
- 関連: [api.md](api.md)（REST 版）、[core.md](core.md)、[../EXTERNAL_SPEC.md](../EXTERNAL_SPEC.md)、[../INTERNAL_SPEC.md](../INTERNAL_SPEC.md)

> 本書は 2026-12-18 時点のソースを静的に読んで作成しました。以下では、ソースで確認した内容を **事実**、ソースからの推定を **推測**、実行して確かめていない手順を **未検証** と記します。`mvn package`、サーバ、クライアントはいずれも実行していないため、ビルド・起動手順はすべて**未検証**です。

---

## 1. 目的と位置づけ

- 目的（事実）: 漢字氏名とカナ氏名の照合、漢字からカナ／カナから漢字の候補生成、モデルバージョンの取得を MCP ツールとして公開することです（`KanjikanaTools.java`、README）。
- 方針（事実）: 開発メモには、ツール実装は core の Java ライブラリを直接呼び、REST API を呼ばないこと、認証がないため既定の待受先をループバックに保つことが記されています。
- 想定クライアント（事実）: README には LM Studio、VS Code、Java サンプル、Python サンプルからの接続方法が記載されています。

---

## 2. 構成

### 2.1 Maven モジュール（事実）

| パス | artifactId | 内容 |
|------|------------|------|
| `mcp-server/pom.xml` | `kanjikana-mcp-parent`（1.0.0、`pom`） | 親 POM です。`maven.compiler.release=17`、Spring Boot `4.0.0`（`spring-boot-dependencies`）と Spring AI `2.0.0`（`spring-ai-bom`）を BOM として import します。モジュールは `server` と `client-sample` です。 |
| `mcp-server/server/pom.xml` | `kanjikana-mcp-server` | MCP サーバ本体です。依存は `spring-ai-starter-mcp-server-webmvc`、`jackson-annotations` 2.21、`logback-classic` / `logback-core` 1.5.25、`kanjikana_core` 2.0o（`system` スコープ、`${project.basedir}/../../core/lib/kanjikana_core-2.0o-20260929-jar-with-dependencies.jar`）です。`spring-boot-maven-plugin` の `repackage` で実行可能 JAR `kanjikana-mcp-server-1.0.0.jar` を作り、`includeSystemScope=true` で core JAR を同梱します。 |
| `mcp-server/client-sample/pom.xml` | `kanjikana-mcp-client-sample` | Java クライアントサンプルです。依存は `spring-ai-starter-mcp-client` と `jackson-annotations` 2.21 で、`kanjikana-mcp-client-sample-1.0.0.jar` を作ります。 |
| `mcp-server/client-sample-python/` | `kanjikana-mcp-client-sample`（`pyproject.toml`） | Python クライアントサンプルです（Maven 対象外）。 |

補足（事実）: `server/dependency-reduced-pom.xml` も Git 管理されていますが、`server/pom.xml` には maven-shade-plugin の設定がありません。過去のビルドの名残と考えられます（推測）。

### 2.2 サーバの Java ソース（事実）

| クラス | 内容 |
|--------|------|
| `jp.go.digital.kanjikana.mcp.KanjikanaMcpApplication` | `@SpringBootApplication` のエントリポイントです。`logback.statusListenerClass` に `NopStatusListener` を設定してから `SpringApplication.run` を呼びます。 |
| `jp.go.digital.kanjikana.mcp.KanjikanaTools` | `@Component` です。6 つのメソッドに `@McpTool`（`org.springframework.ai.mcp.annotation`）を付け、Spring AI がツールとして登録します。結果は Jackson の `ObjectMapper` で JSON 文字列にして返します。 |

### 2.3 設定（事実）

`server/src/main/resources/application.properties`:

```properties
server.address=127.0.0.1
spring.ai.mcp.server.protocol=STREAMABLE
```

- ポートは指定していないため、Spring Boot の既定値 8080 になります（README の `127.0.0.1:8080` と一致）。
- エンドポイント `/mcp` は設定ファイルに明記されておらず、Spring AI の Streamable HTTP の既定値です（README と開発メモの記載に基づく。推測）。
- `mcp-server/.gitignore` により、`server/src/main/resources/` と `client-sample/src/main/resources/` の配下は `application.properties` 以外が Git 管理外です。

---

## 3. 提供ツール

すべてのツールに `readOnlyHint=true`、`destructiveHint=false`、`idempotentHint=true`、`openWorldHint=false` の注釈が付いています（事実）。

| ツール名 | 入力 | 処理（core の呼び出し先） |
|----------|------|---------------------------|
| `match_name_detail` | `kanji`（必須）、`kana`（必須）、`debug`（任意、Boolean） | `KanjiKanaMatch(StrategyEnsemble)` の `exec(kanji, kana)` |
| `match_name_simple` | 同上 | `KanjiKanaMatch(StrategyBasic)` の `exec(kanji, kana)` |
| `match_name_ai` | 同上 | `KanjiKanaMatch(StrategyOnlyAi)` の `exec(kanji, kana)` |
| `generate_kana_candidates` | `kanji`（必須）、`max`（任意、Integer、1〜10、省略時 5） | `Kanji2Kana().exec(kanji, max)` |
| `generate_kanji_candidates` | `kana`（必須）、`max`（任意、Integer、1〜10、省略時 5） | `Kana2Kanji().exec(kana, max)` |
| `get_model_version` | なし | `Resources.getProperty(Resources.PropKey.VERSION)` を `{"version": ...}` で返す |

動作の詳細（事実）:

- 照合ツールは core の `Output`（`response`、`result` など）を JSON にして返します。`debug` が `true` でない場合、`result` の追加プロパティから判定メモ（`OutputMaker.ADDITIONAL_KEY_NOTES`）を削除します。
- README によれば、`result.status` が 50 以上なら一致と判定します。`match_name_detail` は簡易モデルで一致しない場合に辞書・統計・AI モデル群の結果を集約します（README の記載。詳細は [core.md](core.md) を参照）。
- `max` が 1〜10 の範囲外なら `IllegalArgumentException`（「maxは1から10の整数で指定してください。」）を送出します。
- core の処理で例外が起きた場合は `IllegalStateException`（「漢字カナモデルの処理に失敗しました。」）に包んで送出します。MCP のエラー応答への変換は Spring AI に委ねています。
- `kanji` / `kana` が空の場合、core 側がエラーコード付きの `Output`（`E001` / `E002`）を返します。`KanjiKanaMatch`、`Kanji2Kana`、`Kana2Kanji` は core の `TIMEOUT_SECOND`（`kanjikana.properties` では 1200 秒）でタイムアウトし、`E101` を返します。

---

## 4. クライアント

### 4.1 LM Studio / VS Code（README の記載。未検証）

LM Studio では **Program > Install > Edit mcp.json** の `mcpServers` に次を追加します。VS Code では MCP 設定に同じ URL を登録します。いずれも先にサーバを起動しておきます。

```json
{
  "mcpServers": {
    "kanjikana": {
      "url": "http://localhost:8080/mcp"
    }
  }
}
```

### 4.2 Java クライアントサンプル（事実）

- クラス: `jp.go.digital.kanjikana.mcp.sample.KanjikanaClientSample`（`@SpringBootApplication`）
- 設定（`client-sample/src/main/resources/application.properties`）:

  ```properties
  spring.main.web-application-type=none
  spring.ai.mcp.client.streamable-http.connections.kanjikana.url=http://localhost:8080
  spring.ai.mcp.client.streamable-http.connections.kanjikana.endpoint=/mcp
  ```

- 処理: Bean `mcpSyncClients` から最初の `McpSyncClient` を取得し、ツール一覧を表示したあと、`match_name_simple` を `kanji="山田　太郎"`、`kana="ヤマダ　タロウ"` で呼び出して `TextContent` を表示します。`isError` が真なら `IllegalStateException` を送出します。

### 4.3 Python クライアントサンプル（事実）

- ファイル: `client-sample-python/client.py`、`pyproject.toml`（`requires-python = ">=3.11"`、依存 `mcp>=2.0,<3`）、`uv.lock`
- 処理: `mcp.Client("http://localhost:8080/mcp")` で接続し、ツール一覧を表示したあと、Java サンプルと同じ引数で `match_name_simple` を呼びます。`structured_content`（なければ `content`）を表示し、`is_error` なら終了コード 1 を返します。非同期実行には `anyio` を使います。

---

## 5. ビルド・起動（未検証）

前提（README の記載）: JDK 17 以上と Maven 3 が必要です。辞書と学習済みモデルを含む core JAR を `core/lib/kanjikana_core-2.0o-20260929-jar-with-dependencies.jar` に配置します。入手方法はサポートサイトの「リソース」、または [core の README](../../core/README.md) の「コンパイル」節を参照してください。別の日付の JAR を使う場合は `server/pom.xml` の `systemPath` を合わせます。

- 事実: 本書作成時のチェックアウトには `core/lib/` が存在しません。`core/.gitignore` が `*.jar` を除外しているため、利用者が用意する必要があります。

リポジトリルートで実行します。

```bash
# ビルド（core の再ビルドやテストは行わない）
mvn -f mcp-server/pom.xml package

# サーバ起動（http://localhost:8080/mcp で待ち受け）
java -jar mcp-server/server/target/kanjikana-mcp-server-1.0.0.jar

# 別ターミナルで Java クライアント
java -jar mcp-server/client-sample/target/kanjikana-mcp-client-sample-1.0.0.jar

# 別ターミナルで Python クライアント（uv を使用）
uv run --project mcp-server/client-sample-python python mcp-server/client-sample-python/client.py
```

テストは `mvn -B -f mcp-server/pom.xml verify -Dgroups=nodata` で実行します（実測。JDK 21 で server 33 件中 3 件スキップ、client-sample 5 件）。server のテストは、ツールクラスの入力検査（`max` の範囲、`E001`・`E002`）と、ランダムなポートで起動したサーバへの MCP クライアント接続（ツール 6 個の名前・説明・パラメータ、呼び出し結果）と `main()` の起動を確認します。client-sample のテストは、テスト内で立てた最小の MCP サーバに対して `main()` を実行します。辞書が必要な確認は、辞書がなければスキップします。

README によれば、実行時は core JAR から辞書・モデル資材を読み込みます。初回の AI 推論では、DJL がネイティブライブラリを取得するためにインターネット接続が必要になる場合があります。

---

## 6. 公開範囲・権限に関するセキュリティ注意

- **認証・認可がありません**（事実）。HTTP transport はツールを認証なしで公開します。既定の待受先 `server.address=127.0.0.1` を維持してください。開発メモもループバックでの待受を求めています。
- 外部ネットワークへ公開する場合は、認証・認可、TLS、公開範囲の制限、レート制限を別途設計してください。現状の実装にはどれもありません（事実）。
- ループバック限定でも、同じホスト上の他のプロセスやブラウザ経由の要求からは到達できます。Origin 検証などの DNS リバインディング対策が Spring AI 側でどう扱われるかは確認していません（**未検証**）。
- 入力の検証（事実）: `max` は 1〜10 に制限され、core 側で空文字のチェックとタイムアウト（既定 1200 秒）があります。一方、`kanji` / `kana` の文字列長の上限は `KanjikanaTools` では検証していません。タイムアウトが長いため、大量・長大な入力を受けると CPU を長時間占有するおそれがあります（推測）。必要に応じて長さの上限や同時実行数の制限を追加してください。
- 例外は `IllegalStateException` に原因例外を付けて送出しています。クライアントへ返る内容に内部情報がどこまで含まれるかは Spring AI の実装に依存します（**未検証**）。
- 氏名（個人情報）を扱うため、サーバやクライアントのログ、LLM クライアントの会話履歴に入力が残る点に注意してください。
- サーバプロセスには最小限の権限を与えてください。core JAR の資材読み込み以外に、ファイルアクセスは不要です（推測）。初回の DJL ネイティブライブラリ取得を除き、外部ネットワークへの接続も不要です（README の記載に基づく推測）。
