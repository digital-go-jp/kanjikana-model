# 漢字カナ MCP Server (Spring AI)

[ドキュメント目次](../docs/README.md)

Spring AI MCP Server Boot Starterで実装したStreamable HTTP形式のMCPサーバである。漢字カナモデルのコアJavaライブラリを呼び出し、REST APIを経由しない。開発時の前提・規約は[開発メモ](./.github/copilot-instructions.md)を参照。

## 構成

Spring BootがHTTPサーバを起動し、MCPクライアントと `/mcp` エンドポイントでMCPメッセージを交換します。サーバ側ではSpring AIが `@McpTool` を検出してツールとして登録し、各ツールは既存の `core` Javaクラスに処理を委譲します。

```mermaid
flowchart LR
	client["MCPクライアント<br/>LM Studio / Java / Python"] <-->|"Streamable HTTP<br/>JSON-RPC"| app["Spring Bootプロセス<br/>Spring AI MCP Server"]
	app --> scan["アノテーションスキャン<br/>@McpTool"]
	scan --> tools["KanjikanaTools"]
	tools --> match["KanjiKanaMatch<br/>StrategyBasic / Ensemble / OnlyAi"]
	tools --> generate["Kanji2Kana / Kana2Kanji"]
	tools --> version["Resources<br/>モデル設定"]
	match --> core["漢字カナ core Javaライブラリ"]
	generate --> core
```

既定では `127.0.0.1:8080` のみで待ち受け、MCPエンドポイントは `http://localhost:8080/mcp` です。HTTP transportは認証なしでツールを公開するため、外部ネットワークへ公開する場合は認証・アクセス制御を別途設定してください。

## ツール処理の流れ

クライアントはツール名と引数を送ります。照合ツールは指定された戦略で `KanjiKanaMatch` を呼び出し、候補生成ツールは対応する生成クラスを呼び出します。結果はMCPのテキストコンテンツとして返します。

```mermaid
flowchart TD
	request["ツール名 + 引数"] --> dispatch{"ツール"}
	dispatch -->|"match_name_simple"| simple["StrategyBasic"]
	dispatch -->|"match_name_ai"| ai["StrategyOnlyAi"]
	dispatch -->|"match_name_detail"| detail["StrategyEnsemble"]
	simple --> match["KanjiKanaMatch.exec"]
	ai --> match
	detail --> match
	match --> normalize["氏名を正規化・分割"]
	normalize --> basic{"簡易モデルで一致?"}
	basic -->|"はい"| output["Output JSON<br/>response / result / version"]
	basic -->|"いいえ: 詳細モデル"| groups["辞書・統計・AIモデル群"]
	groups --> vote["モデルの結果を集約<br/>一致度を算出"]
	vote --> output

	dispatch -->|"generate_kana_candidates"| toKana["Kanji2Kana.exec"]
	dispatch -->|"generate_kanji_candidates"| toKanji["Kana2Kanji.exec"]
	toKana --> candidates["候補・確率を含むOutput JSON"]
	toKanji --> candidates
	dispatch -->|"get_model_version"| modelVersion["Resourcesからバージョン取得"]
```

`match_name_detail` はまず簡易モデルで判定し、不一致の場合に辞書・統計・AIモデル群の判定結果を集約する。`match_name_simple` と `match_name_ai` はそれぞれ簡易モデルとAIモデルのみを使う。`result.status` が50以上なら一致である。

## ビルド

JDK 25（LTS）と Maven 3 が必要である。辞書と学習済みモデルを含むコアJARを `core/lib/kanjikana_core-2.0o-20260929-jar-with-dependencies.jar` に配置する。[サポートサイト](https://kktg.digital.go.jp/support/index.html)の「リソース」または [coreのビルド手順](../core/README.md#コンパイル)を参照。別の日付のJARを使用する場合は [server/pom.xml](./server/pom.xml) の `systemPath` を合わせる。

リポジトリルートで実行する。

```sh
mvn -f mcp-server/pom.xml package
```

このビルドはコアJARを使用し、coreの再ビルドやテストは行わない。実行時にはコアJARから辞書・モデル資材を読み込む。初回のAI推論では、DJLによるネイティブライブラリの取得にインターネット接続が必要な場合がある。

## 起動

```sh
java -jar mcp-server/server/target/kanjikana-mcp-server-1.0.0.jar
```

起動後、MCPクライアントから `http://localhost:8080/mcp` に接続する。[サーバ設定](./server/src/main/resources/application.properties)により、既定の待受先はループバックである。

## LM Studio

LM Studioの **Program > Install > Edit mcp.json** を開き、`mcpServers` に次の設定を追加します。

```json
{
	"mcpServers": {
		"kanjikana": {
			"url": "http://localhost:8080/mcp"
		}
	}
}
```

先に上記の手順でMCPサーバを起動し、LM Studioのチャットで `kanjikana` のツールを有効にしてください。

## 提供ツール

- `match_name_detail`: 詳細モデルによる氏名照合
- `match_name_simple`: 簡易モデルによる氏名照合
- `match_name_ai`: AIモデルによる氏名照合
- `generate_kana_candidates`: 漢字氏名からカナ候補を生成（`max`: 1〜10、既定値5）
- `generate_kanji_candidates`: カナ氏名から漢字候補を生成（`max`: 1〜10、既定値5）
- `get_model_version`: コアモデルのバージョンを取得

Spring AIのバージョンは2.0.0、Spring Bootのバージョンは4.0.0です。ツールは `@McpTool` アノテーションで登録されます。

照合ツールは `kanji` と `kana` を受け取り、任意の `debug: true` で判定メモも返します。

## VS Code

VS CodeのMCP設定に `http://localhost:8080/mcp` を登録し、先にMCPサーバを起動してください。

## Javaクライアントサンプル

上記の手順でサーバを起動してから、別のターミナルでリポジトリルートからクライアントを実行する。

```sh
java -jar mcp-server/client-sample/target/kanjikana-mcp-client-sample-1.0.0.jar
```

クライアントはHTTPで接続し、ツール一覧を取得して `match_name_simple` を呼び出す。実装は [KanjikanaClientSample.java](client-sample/src/main/java/jp/go/digital/kanjikana/mcp/sample/KanjikanaClientSample.java)、接続先は [クライアント設定](./client-sample/src/main/resources/application.properties)を参照。

## Pythonクライアントサンプル

`client-sample-python/` に公式MCP Python SDKを使う同等の例があります。Python 3.11以上が必要です。サーバを別のターミナルで起動してから、リポジトリルートで実行します。

```sh
java -jar mcp-server/server/target/kanjikana-mcp-server-1.0.0.jar
```

別のターミナルでクライアントを実行します。

```sh
uv run --project mcp-server/client-sample-python python mcp-server/client-sample-python/client.py
```

このクライアントもHTTPでツール一覧を表示し、`match_name_simple` を呼び出します。サーバはcoreのJARに同梱された辞書・モデル資産を使用します。