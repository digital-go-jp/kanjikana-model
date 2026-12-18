# ドキュメント

[English README](../README.md) | [日本語 README](../README_ja.md)

## はじめて使う

- [クイックスタート](./QUICKSTART.md) — 配布JARで最初の突合を試す。

## 実行・連携

- [コア / CLI](../core/README.md) — Javaライブラリのビルド、突合・推計の引数と入出力。
- [REST API](../api/README.md) — Dockerでの起動、HTTPリクエスト、ビルド・実行用Notebook。
- [MCPサーバ](../mcp-server/README.md) — Streamable HTTP、提供ツール、クライアントの設定と実行。

## 辞書・モデルを作る

- [辞書作成](../dict/README.md) — データソース、抽出スクリプト、辞書の作成・統合。異体字の文字優先順は[異体字の資料](../dict/daitai/README.md)を参照。
- [モデル学習](../train/README.md) — データセット作成、モデルの学習・検証・変換。
  - [生成モデルのアルゴリズム](../train/training_gen.md)
  - [二値分類の共通学習アルゴリズム](../train/training_bc.md)
  - [漢字氏名の二値分類](../train/training_j.md)
  - [アルファベット氏名の二値分類](../train/training_e.md)
  - [学習済みモデルのファインチューニング](../train/finetuning.ipynb)
- [学習・推論サンプル](../sample/README.md) — 翻訳用のサンプルデータセットと、Python・JavaのNotebook。

## 開発・履歴

- [MCPサーバの開発メモ](../mcp-server/.github/copilot-instructions.md)
- [更新履歴](../CHANGES.md)
- [ライセンス](../LICENSE)
- [Archive — 旧資料](../Archive/README.md)
