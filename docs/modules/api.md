# api モジュール（REST API）

`api/` は、`core` モジュール（`kanjikana_core`）を組み込んだ Spring Boot アプリケーションです。漢字姓名とカナ姓名の一致判定と、漢字・カナの候補生成を HTTP の GET API として提供します。

- 対外仕様の全体像: [../EXTERNAL_SPEC.md](../EXTERNAL_SPEC.md)
- 内部構造: [../INTERNAL_SPEC.md](../INTERNAL_SPEC.md)
- 初回手順: [../QUICKSTART.md](../QUICKSTART.md)
- モジュール README: [../../api/README.md](../../api/README.md)
- 関連モジュール: [core.md](core.md)（判定・生成ロジック）、[mcp.md](mcp.md)（MCP 版）

> 本書の記述は 2026-12-18 時点のソースを静的に読んで作成しました。ビルド、起動、HTTP 呼び出し、テストは実行していません。手順はすべて**未検証**です。ソースから読み取った事実と推測は区別して書きます。推測には「（推測）」と付けています。

---

## 1. ディレクトリ構成

| パス | Git 管理 | 役割 |
|------|----------|------|
| [build.ipynb](../../api/build.ipynb) | ○ | ビルド手順です（Jupyter）。`ver="2.0o"`、`YMD="20260929"`、`TODAY`（実行日）を設定し、`sed` で `pom.xml.template` の `VER`・`WEB` を版番号に置換して `pom.xml` を生成します。続いて `../core/lib/kanjikana_core-${VER}-${YMD}-jar-with-dependencies.jar` を `mvn install:install-file` でローカルリポジトリへ登録し、`mvn dependency:copy-dependencies`、`mvn clean install package -Dmaven.test.skip=true`、`mvn javadoc:javadoc` を実行します。最後に `target/kanjikana_api-${VER}-${TODAY}-jar-with-dependencies.jar` を `lib/kanjikana_api-${VER}-${YMD}-jar-with-dependencies.jar` へ移動します。実行前に `target/` を削除します。 |
| [execute.ipynb](../../api/execute.ipynb) | ○ | 起動手順です（Jupyter）。`lib/*2.0o*.jar` をファイル名順に並べた最後の JAR を選び、`Dockerfile.template` の `JAR` をそのファイル名に置換して `Dockerfile` を生成します。続いて `docker build -t kanjikanaapi:$VER .` と `docker run --rm --name kanjikanaapi -p 127.0.0.1:8080:8080 -it kanjikanaapi:$VER` を実行します。 |
| [exec.py](../../api/exec.py) | ○ | 負荷・精度検証用の HTTP クライアントです（Python 標準ライブラリのみ）。CSV の `--kanji_idx`（既定 1）・`--kana_idx`（既定 2）列を `--thread_num`（既定 2）個のプロセスに分割し、`--url`（既定 `http://localhost:8080/detail`）へ `debug=1` を付けて GET します。入力の既定値は `../core/input.txt` です。結果はプロセスごとに `{outfile}.{procid}`（既定 `out.txt.N`）へ `kanji,kana,status,開始時刻,終了時刻` の形式で追記します。 |
| [Dockerfile.template](../../api/Dockerfile.template) | ○ | Amazon Linux 2023 と Java 21（Corretto）のイメージです。`conf/log4j2.xml` を `/log4j2.xml` に、`lib/JAR` を `/app.jar` に、`.djl.ai/` を `/root/.djl.ai/` に、`.cache/` を `/root/.cache/` にコピーします。`ENTRYPOINT` は `java -Xmx8192M -Dlog4j.configurationFile=/log4j2.xml -jar /app.jar` です。 |
| [Dockerfile](../../api/Dockerfile) | ○ | テンプレートの `JAR` を `kanjikana_api-2.0o-20260929-jar-with-dependencies.jar` に置換した生成済みファイルです。`execute.ipynb` を実行すると上書きされます。 |
| [conf/log4j2.xml](../../api/conf/log4j2.xml) | ○ | Log4j2 の設定です。Root レベルは `debug` で、コンソールと `/tmp/app.log`（コンテナ内）の両方に出力します。 |
| [pom.xml.template](../../api/pom.xml.template) | ○ | Maven POM のテンプレートです。`WEB`（API の版）と `VER`（core の版）を `sed` で置換して `pom.xml` を作ります。 |
| [pom.xml](../../api/pom.xml) | ○ | テンプレートから生成した `2.0o` 版の POM です。`sourceDirectory` などを指定していないため、Maven の既定ディレクトリ（`src/main/java`、`src/test/java`）を使います。 |
| `src/main/java/` | ○ | API のソースです。一致判定 API（`api/match/`）と生成 API（`api/generate/`）を含みます。 |
| `src/test/java/` | ○ | テストです。既存の `DetailControllerTest` と、辞書・モデルなしで実行できる `@Tag("nodata")` のテスト（HTTP の契約。7 クラス）があります。 |
| [README.md](../../api/README.md) | ○ | 起動に必要な資材、Docker での起動方法、REST の呼び出し例を記載しています。 |
| `lib/`, `target/`, `data*`, `.djl.ai/` | ×（`api/.gitignore` 対象） | 順に、ビルド成果物（API JAR）、Maven の出力、実行結果、DJL（PyTorch ネイティブライブラリ）のキャッシュです。 |
| `.cache/` | （作業ツリーには存在しません） | `Dockerfile` がイメージへコピーするキャッシュ用ディレクトリです。ビルド前に用意する必要があります。 |

---

## 2. Java パッケージとクラス

ルートパッケージは `jp.go.digital.kanjikana.api` です。判定・生成ロジックはすべて `kanjikana_core`（`jp.go.digital.kanjikana.core.*`）にあり、api モジュールのコードは薄いコントローラ層だけです。

| クラス | パス | 内容 |
|--------|------|------|
| `App` | [api/App.java](../../api/src/main/java/jp/go/digital/kanjikana/api/App.java) | `@SpringBootApplication` のエントリポイントです。起動直後に `StrategyEnsemble.newInstance()` を呼び、辞書と AI モデルを事前ロードします（初回起動が遅い理由）。 |
| `HomeController` | [api/HomeController.java](../../api/src/main/java/jp/go/digital/kanjikana/api/HomeController.java) | `/` に空文字を返します。 |
| `HealthController` | [api/HealthController.java](../../api/src/main/java/jp/go/digital/kanjikana/api/HealthController.java) | `/health` に `status: "OK"` とサーバ時刻 `date` を返します。 |
| `VersionController` | [api/VersionController.java](../../api/src/main/java/jp/go/digital/kanjikana/api/VersionController.java) | `/version` に `status: "OK"` を返します。版は共通フィールド `version` に入ります。 |
| `DebugController` | [api/DebugController.java](../../api/src/main/java/jp/go/digital/kanjikana/api/DebugController.java) | `/debug` は常に例外を投げ、エラー処理（`/error`）を確認するために使います。 |
| `CustomErrorController` | [api/CustomErrorController.java](../../api/src/main/java/jp/go/digital/kanjikana/api/CustomErrorController.java) | Spring の `ErrorController` を実装し、`/error` で HTTP 404 を `E404`、500 を `E500`、それ以外を `E100` に変換します。 |
| `match.SimpleController` | [api/match/SimpleController.java](../../api/src/main/java/jp/go/digital/kanjikana/api/match/SimpleController.java) | `/simple` を担当し、`StrategyBasic`（辞書のみ）で判定します。 |
| `match.DetailController` | [api/match/DetailController.java](../../api/src/main/java/jp/go/digital/kanjikana/api/match/DetailController.java) | `/detail` を担当し、`StrategyEnsemble` で判定します。まず簡易モデルで判定し、一致しなければ辞書・統計・AI の結果を総合します。 |
| `match.AiController` | [api/match/AiController.java](../../api/src/main/java/jp/go/digital/kanjikana/api/match/AiController.java) | `/ai` を担当し、`StrategyOnlyAi`（AI のみ）で判定します。 |
| `generate.KanaController` | [api/generate/KanaController.java](../../api/src/main/java/jp/go/digital/kanjikana/api/generate/KanaController.java) | `/kana` を担当し、`Kanji2Kana` で漢字からカナ候補を生成します。 |
| `generate.KanjiController` | [api/generate/KanjiController.java](../../api/src/main/java/jp/go/digital/kanjikana/api/generate/KanjiController.java) | `/kanji` を担当し、`Kana2Kanji` でカナから漢字候補を生成します。 |
| `DetailControllerTest`（テスト） | [api/match/DetailControllerTest.java](../../api/src/test/java/jp/go/digital/kanjikana/api/match/DetailControllerTest.java) | `@SpringBootTest` と MockMvc で、`kana` を省略して `/detail` を呼ぶと HTTP 200 と `response` = `E002` が返ることを確認します。 |

コントローラは、どれもクラスまたはメソッドに `@CrossOrigin`（引数なし、つまり全オリジン許可）を付けています。

---

## 3. エンドポイント一覧

すべて GET で使えます。`/simple`・`/detail`・`/ai`・`/kanji`・`/kana` は `method = RequestMethod.GET` を明示しています。その他は `@RequestMapping` にメソッド指定がないため、全メソッドを受け付けます。

| パス | パラメータ | 備考 |
|------|------------|------|
| `/` | なし | 空のボディを返します。 |
| `/health` | なし | `result.status`、`result.date` |
| `/version` | なし | `result.status` |
| `/simple` | `kanji`, `kana`, `debug`（任意） | 辞書による簡易判定 |
| `/detail` | `kanji`, `kana`, `debug`（任意） | アンサンブル判定（推奨） |
| `/ai` | `kanji`, `kana`, `debug`（任意） | AI のみの判定 |
| `/kana` | `kanji`, `max`（既定 5） | 漢字からカナ候補を生成 |
| `/kanji` | `kana`, `max`（既定 5） | カナから漢字候補を生成 |
| `/debug` | なし | 例外を発生させます。**本番では公開すべきではありません**。 |
| `/error` | なし | Spring のエラー転送先 |

### 3.1 リクエスト

- パラメータはクエリ文字列で渡します。値は UTF-8 で URL エンコードしてください。
- `kanji` と `kana` は既定値が空文字です。未指定または空のときは、core 側で `E001`・`E002` を返します（判定系は `kanji` を先に検査します）。
- `debug` は**空でなければ**どんな値でも有効です。有効なときは `result.notes`（内部判定の説明）が残ります。空なら `notes` を削除します。生成系（`/kana`・`/kanji`）は `debug` を受け付けません。

```
GET /detail?kanji=山田　太郎&kana=ヤマダ　タロウ
```

### 3.2 レスポンス

JSON の形は core の `Output` クラス（`response`、`result`、`version`）で決まります。`version` は core の `kanjikana.properties` に書かれた `VERSION` で、確認時点の値は `2.0o` です。

```json
{
  "response": "OK",
  "result": { "status": 90 },
  "version": "2.0o"
}
```

| フィールド | 内容 |
|------------|------|
| `response` | `OK` またはエラーコード（`E001` など） |
| `result.status`（判定系） | 0〜90 の整数です（core の `PROB_MAX=0.9` による上限）。50 未満は不一致を表します（`StatusMatch.THRESHOLD = 50`）。`/simple` は辞書だけで判定するため `90`（一致）または `0`（不一致）になります。 |
| `result.notes` | `debug` 指定時のみ含まれます。 |
| `result.status`（生成系） | `"OK"` または `"NG"`（`StatusGen`）。候補がなければ `NG` です。 |
| `result.kana` / `result.kanji`（生成系） | 候補文字列の配列 |
| `result.probability`（生成系） | 候補ごとの確率の配列 |

エラーのときも `result` は空オブジェクト `{}` として出力されます（推測。`Output` のコンストラクタで `new Result()` を代入しているため）。

### 3.3 認証・API キー

- **api モジュールのコードには、認証処理も API キーの検証もありません。** `key` などのパラメータは受け付けず、Spring は未知のクエリパラメータを無視します。
- README と `execute.ipynb` の `docker run` は `-p 127.0.0.1:8080:8080` でホストのループバックにだけ公開します。ポートの公開先を変えると、到達できる誰もが認証なしで呼び出せます。外部に公開する場合は、前段で認証、レート制限、TLS 終端を必ず行ってください。
- 公開サービスの API 仕様は、[氏名突合支援サービスサポートサイト](https://kktg.digital.go.jp/support/index.html)の「氏名突合支援サービスAPI」を参照してください（README の案内による）。公開サービスの認証方式は本リポジトリからは確認できません。

### 3.4 タイムアウト

- core の `KanjiKanaMatch.exec`、`Kanji2Kana`、`Kana2Kanji` は、Guava の `SimpleTimeLimiter` で処理時間を制限しています。上限は `kanjikana.properties` の `TIMEOUT_SECOND` で、**確認時点の値は 1200 秒**です。超過すると `E101` を返します。
- api モジュール側（Spring／Tomcat）では、タイムアウトを設定していません。`application.properties` がないため、各種タイムアウトは Spring Boot の既定値になります。
- 処理は、リクエストのたびに `newSingleThreadExecutor()` を生成して実行し、終了後に `shutdownNow()` で破棄します。

### 3.5 エラーコード

コードの定義は core の `jp.go.digital.kanjikana.core.executor.Response` 列挙型にあります。

| コード | 意味（定義文字列） | 発生箇所 |
|--------|--------------------|----------|
| `E001` | kanji not set | `KanjiKanaMatch.exec`（kanji が null または空）、`Kanji2Kana.exec`（kanji が空）。モデル内部の `ModelStatus.E001` も `OutputMaker` で `E001` に変換されます（`StrategyExecutor`）。 |
| `E002` | kana not set | `KanjiKanaMatch.exec`（kana が null または空）、`Kana2Kanji.exec`（kana が空）。`ModelStatus.E002` も同様に変換されます。 |
| `E010` | max is not between 0 to 10 | `Kanji2Kana`・`Kana2Kanji` で `max <= 0` または `max > 10` のとき（`/kana`・`/kanji`）。有効範囲は 1〜10 です。 |
| `E100` | internal error | 各コントローラの `catch (Exception)`。`/kana`・`/kanji` で `max` が数値でない場合の `NumberFormatException` もここに含まれます。ほかに `CustomErrorController` で 404・500 以外のエラー、`ModelStatus.E100`（異体字モデルで漢字が長すぎる場合。`IDictCharModel`）。 |
| `E101` | timeout error | core のタイムアウト（`TIMEOUT_SECOND` 超過）。 |
| `E404` | not found | `CustomErrorController`（HTTP 404）。 |
| `E500` | application error | `CustomErrorController`（HTTP 500。`/debug` で再現できます）。 |

HTTP ステータスについて、コントローラ内で返すエラー（`E001`・`E002`・`E010`・`E100`・`E101`）は HTTP 200 のまま、ボディの `response` だけでエラーを表します（`E002` が HTTP 200 で返ることは `DetailControllerTest` で確認する設計です）。`/error` 経由の `E404`・`E500` では、元のステータス（404・500）が維持されると考えられます（推測。未検証）。

---

## 4. 設定値

| 項目 | 値・場所 | 備考 |
|------|----------|------|
| 待ち受けポート | 8080 | Spring Boot の既定値です。`application.properties` はありません。 |
| JVM ヒープ | `-Xmx8192M` | `Dockerfile` の `ENTRYPOINT` で指定します。ホストまたはコンテナに 8GB 以上のメモリを割り当ててください（README には記載なし）。 |
| Java | コンパイルは 17（POM の `maven.compiler.source/target`）、実行は 21（Corretto。`Dockerfile`） | |
| Spring Boot | 親 POM `3.2.2` | `spring-boot-starter-web` / `-log4j2` / `-thymeleaf` などを個別の版で指定しています。 |
| core 依存 | `jp.go.digital.kanjikana:kanjikana_core:${VER}`（`2.0o`） | ローカル Maven リポジトリから解決します。`build.ipynb` の `mvn install:install-file` で core JAR を事前に登録します。POM 内の `system` スコープ指定と `maven-install-plugin` はコメントアウトされています。 |
| 出力 JAR 名 | `${artifactId}-${version}-${maven.build.timestamp}-jar-with-dependencies.jar`（日付は `yyyyMMdd`） | `maven-assembly-plugin` が生成し、`mainClass` は `jp.go.digital.kanjikana.api.App` です。 |
| ログ | `conf/log4j2.xml` → コンテナ内 `/log4j2.xml` | Root は `debug` で、出力先はコンソールと `/tmp/app.log` です。各コントローラは **入力された氏名を debug ログに出力します**。本番では、ログレベルの引き上げやマスキングを検討してください。 |
| タイムアウト | core `kanjikana.properties` の `TIMEOUT_SECOND=1200` | api 側からは変更できません。core を再ビルドする必要があります。 |
| 判定スコア上限 | core `kanjikana.properties` の `PROB_MAX=0.9` | `result.status` の最大値 90 に対応します。 |
| DJL ネイティブ | `.djl.ai/` → `/root/.djl.ai/`、`.cache/` → `/root/.cache/` | オフライン環境でも PyTorch ネイティブライブラリを使えるよう、コンテナと同じ OS・CPU アーキテクチャで取得したキャッシュを事前に配置します（README による）。 |

---

## 5. ビルド・起動手順（未検証）

前提として、`core` モジュールで `core/lib/kanjikana_core-<VER>-<YMD>-jar-with-dependencies.jar` を生成済みであることが必要です（[../../core/README.md](../../core/README.md) の「コンパイル」、[core.md](core.md) を参照）。

1. **ビルド**: `api/` を作業ディレクトリとして `build.ipynb` を開き、`YMD` を core JAR の日付に合わせてから全セルを実行します。生成物は `api/lib/kanjikana_api-<VER>-<YMD>-jar-with-dependencies.jar` です。Notebook は `target/` と `pom.xml` を再生成するため、既存の成果物を残す場合は別の作業コピーを使います。
2. **キャッシュ**: `api/.djl.ai/` と `api/.cache/` を用意します。`Dockerfile` がこれらを `COPY` するため、存在しないと `docker build` が失敗すると考えられます（推測）。
3. **起動**: リポジトリルートで README のとおり `docker build -t kanjikanaweb:latest api` と `docker run --rm --name kanjikanaweb -p 127.0.0.1:8080:8080 -it kanjikanaweb:latest` を実行します。`execute.ipynb` を使う場合は、`Dockerfile` を再生成したうえでイメージ名 `kanjikanaapi:<VER>` で起動します。別の日付の API JAR を使う場合は、`Dockerfile` の `COPY` を実際のファイル名に合わせます。
4. **確認**: `curl 'http://127.0.0.1:8080/health'` を実行します。続いて、`curl -G 'http://127.0.0.1:8080/detail' --data-urlencode 'kanji=山田　太郎' --data-urlencode 'kana=ヤマダ　タロウ'` のように `/detail` を呼び出します。起動時にモデルをロードするため、初回の応答までに時間がかかります。
5. **テスト（任意）**: core JAR をローカルリポジトリへ登録したうえで（`mvn -f core/pom.xml install -Dgroups=nodata` など）、`mvn -B -f api/pom.xml test -Dgroups=nodata` を実行します（実測。JDK 21 で 77 件、モデルが必要な 9 件はスキップ）。テストは、ステータスコード、Content-Type、JSON のキーと順序、エラーコード（E001・E002・E010・E100・E404・E500）、CORS を確認します。モデルの読み込みが必要な判定は、Mockito でモデルを差し替えて確認します。既存の `DetailControllerTest` は、モデルを読み込んでから入力を検査する実装のため、モデルがないと `E002` ではなく `E100` になり失敗します（実測）。`build.ipynb` はテストを `-Dmaven.test.skip=true` で省略しています。
6. **一括検証（任意）**: `api/` で `python exec.py --input <CSV>` を実行し、`out.txt.N` を集計します。集計用のスクリプトは本リポジトリにありません。

---

## 6. README・ソースの既知の差異と注意点

| 箇所 | 内容 |
|------|------|
| イメージ名 | README は `kanjikanaweb:latest`、`execute.ipynb` は `kanjikanaapi:<VER>` を使います。どちらも同じ `Dockerfile` からビルドします。 |
| README の構成 | `/health`・`/version` について記載がありません。 |
| Javadoc（`SimpleController`） | 入力例が `/detail?...` になっています（正しくは `/simple`）。 |
| Javadoc（各コントローラ） | 出力例の `"version": "1.1"` は古い値です（実際は `2.0o`）。 |
| `KanjiController` のログ | `kana` の値を `kanji=` というラベルで debug ログに出力しています。 |
| `build.ipynb` の JAR 移動 | `mv` 元のファイル名はローカル日付 `TODAY` で組み立てますが、JAR 名の日付は `maven.build.timestamp` です。Maven のこの値は UTC のため、JST の 0〜9 時に実行すると日付がずれて `mv` が失敗する可能性があります（推測）。 |
| `Dockerfile` | Git 管理下の生成物で、`execute.ipynb` を実行すると上書きされます。 |
| API 仕様書 | 本リポジトリには API 仕様書の草案はありません。対外仕様は [../EXTERNAL_SPEC.md](../EXTERNAL_SPEC.md) と、公開サービスのサポートサイトを参照してください。 |

---

## 7. セキュリティ上の注意

- 認証がなく、CORS は全オリジンを許可しています。外部公開する場合は、前段のゲートウェイで認証、許可オリジンの制限、TLS、レート制限を行ってください（第 3.3 節）。
- `/debug` は意図的に例外を発生させるエンドポイントです。本番で公開しないことを推奨します。
- 入力された氏名（個人情報）が debug レベルでログ（コンソールと `/tmp/app.log`）に出力されます（第 4 節）。
- `exec.py` の既定入力 `core/input.txt` などの入力ファイルには氏名データが含まれる可能性があります。取り扱いと配布範囲に注意してください。本書では内容を確認していません。
- 入力長の上限は api 側で設けていません。長い入力の処理時間は、core のタイムアウト（1200 秒）でしか制限されません。
