# 氏名漢字カナ突合モデルWeb API

[ドキュメント目次](../docs/README.md)

氏名漢字カナ突合モデルをSpring Bootで提供するWeb APIである。

## 開発用Notebook
- [build.ipynb](./build.ipynb)
- [execute.ipynb](./execute.ipynb)

## 起動方法
コンテナは Amazon Corretto 25 を使用する。ソースから API をビルドする場合は、JDK 25（LTS）と Maven 3 を用意する。Dockerを起動し、[Dockerfile](./Dockerfile)の `COPY` が参照する次の資材を `api/` 配下に用意する。

- `lib/kanjikana_api-2.0o-20260929-jar-with-dependencies.jar`：依存ライブラリを同梱したAPIのJAR。ソースから作成する場合は、先に [coreのビルド手順](../core/README.md#コンパイル)を実施する。次に [build.ipynb](./build.ipynb) の `YMD` を `core/lib/` にあるコアJARのファイル名の日付に合わせ、`api/` を作業ディレクトリとして実行する。Notebookは `target/` とPOMを再生成するため、既存の成果物を保持する場合は別の作業コピーを用いる。別の日付のAPI JARを使用する場合は、Dockerfileの `COPY` を実際のファイル名に合わせる。
- `.djl.ai/` と `.cache/`：Dockerfileがイメージにコピーするキャッシュ用ディレクトリ。オフライン実行には、コンテナと同じOS・CPUアーキテクチャで取得したDJL・PyTorchのキャッシュを用意する。

リポジトリルートから実行する。

```sh
docker build -t kanjikanaweb:latest api
docker run --rm --name kanjikanaweb -p 127.0.0.1:8080:8080 -it kanjikanaweb:latest
```

## REST形式でのアクセス
起動後、別のターミナルから呼び出すとJSON形式で応答する。初回は辞書やモデルの読み込みに時間がかかる場合がある。

```sh
curl -G 'http://127.0.0.1:8080/detail' \
  --data-urlencode 'kanji=山田　太郎' \
  --data-urlencode 'kana=ヤマダ　タロウ'
```

`/simple` と `/ai` も同じ引数で呼び出せる。`/kana` は `kanji`、`/kanji` は `kana` を受け取り、候補数 `max` の既定値は5である。

このローカルAPIは認証を行わない。公開サービスの仕様は、[氏名突合支援サービスサポートサイト](https://kktg.digital.go.jp/support/index.html)の「氏名突合支援サービスAPI」を参照。