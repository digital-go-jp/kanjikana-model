# 氏名漢字カナ突合モデル ドキュメント

[English README](../README.md) | [日本語 README](../README_ja.md)

氏名の漢字（外国人はアルファベット）表記と、その読みであるカタカナ表記が一致しているかを判定するモデルのドキュメントです。
対象は公開版 `2.0o` です。

`guides/` は利用・運用、`specifications/` は仕様、`design/` は設計、`modules/` はモジュール別解説、`Archive/` は旧資料を収めています。初回手順は `QUICKSTART.md` に置いています。

## はじめて使う

- [概要](guides/OVERVIEW.md) — 何ができるか、提供形態、リポジトリの地図。
- [クイックスタート](QUICKSTART.md) — 配布JARで最初の突合を試す。REST API・MCPサーバの起動。

## 実行・連携

| 文書 | 内容 |
|------|------|
| [コア / CLI](../core/README.md) | Javaライブラリのビルド、突合・推計の引数と入出力 |
| [Coreのベンチマーク](guides/BENCHMARK.md) | 非公開データを使ったストラテジー別・表記別の精度集計 |
| [REST API](../api/README.md) | Dockerでの起動、HTTPリクエスト、ビルド・実行用Notebook |
| [MCPサーバ](../mcp-server/README.md) | Streamable HTTP、提供ツール、クライアントの設定と実行（[開発メモ](../mcp-server/.github/copilot-instructions.md)） |
| [外部仕様](specifications/EXTERNAL_SPEC.md) | 入力データ、コマンドライン、REST API、出力、エラーコード |

## 仕様・設計

| 文書 | 内容 |
|------|------|
| [内部仕様](specifications/INTERNAL_SPEC.md) | アーキテクチャ、ストラテジ、モデル、エンジン、確率計算、辞書、設定、ビルド |
| [モデル](design/MODEL.md) | 辞書、外国人、統計、AI（生成・2 値分類）、難読名、学習、評価 |
| [エンジン仕様書](specifications/SPECIFICATION.md)、[図版集](design/kanjikana_diagrams.md) | コアライブラリの詳細仕様と図 |
| [設計資料要約](design/DESIGN_DOCS.md) | 過去の設計資料の要約。非公開版の要件・運用を含む |

## 辞書・モデルを作る

- [辞書作成](../dict/README.md) — データソース、抽出スクリプト、辞書の作成・統合。異体字の文字優先順は[異体字の資料](../dict/daitai/README.md)を参照。
- [モデル学習](../train/README.md) — データセット作成、モデルの学習・検証・変換。
  - [生成モデルのアルゴリズム](../train/training_gen.md)
  - [二値分類の共通学習アルゴリズム](../train/training_bc.md)
  - [漢字氏名の二値分類](../train/training_j.md)
  - [アルファベット氏名の二値分類](../train/training_e.md)
  - [学習済みモデルのファインチューニング](../train/finetuning.ipynb)
- [学習・推論サンプル](../sample/README.md) — 翻訳用のサンプルデータセットと、Python・JavaのNotebook。

## モジュール別の解説

ソースコードを読んで、各ディレクトリの構成・処理・既知の注意点をまとめたものです。

| 文書 | 対象ディレクトリ |
|------|------------------|
| [modules/core.md](modules/core.md) | `core/`：判定エンジン本体（Java）、CLI |
| [modules/api.md](modules/api.md) | `api/`：Spring Boot の REST API |
| [modules/mcp.md](modules/mcp.md) | `mcp-server/`：Spring AI の MCP サーバ（Streamable HTTP） |
| [modules/dict.md](modules/dict.md) | `dict/`：辞書作成パイプライン |
| [modules/train.md](modules/train.md) | `train/`：AI モデル（生成・2 値分類）の学習 |
| [modules/sample.md](modules/sample.md) | `sample/`：学習・推論サンプル |

## 履歴

- [更新履歴](../CHANGES.md)
- [ライセンス](../LICENSE)
- [リリース手順](guides/RELEASE.md) — 公開版 `2.0o` の SBOM 生成と GitHub Release。
- [Archive — 旧資料](Archive/INDEX.md)

## 本書の根拠と注意

- 本書は、本リポジトリのソースコード・設定・ノートブックと、[氏名突合支援サービスのサポートサイト](https://kktg.digital.go.jp/support/index.html)（公開資料）をもとに作成しました。
- 「実測」「検証済み」と書いた項目以外は、ソースコードの読解に基づく記述で、実行確認はしていません。
