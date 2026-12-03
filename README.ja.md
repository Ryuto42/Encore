# Encore

> [English](README.md)

<p align="center">
  <img src="docs/images/hero.jpg" alt="ホーム、トップソング、シェアカード、ランキング、ヒストリー" width="880">
</p>

Encore は、Spotify の再生履歴をふり返るための Android アプリです。Spotify からダウンロードした「拡張ストリーミング履歴」を読み込み、ランキング、ストーリー形式のリキャップ、カレンダーなどで表示します。データはすべて端末の中に保存します。

> Encore は Spotify の公式アプリではありません。Spotify AB とは関係がなく、承認も受けていません。

| トップソング | トップアルバム | シェアカード |
|:---:|:---:|:---:|
| <img src="docs/images/tracks.jpg" alt="年間リキャップのトップソング" width="260"> | <img src="docs/images/albums.jpg" alt="レコードが回るトップアルバム" width="260"> | <img src="docs/images/share.jpg" alt="共有用のまとめカード" width="260"> |

## できること

- **リキャップ**：年ごと・月ごとのまとめをストーリー形式で表示します。上下のスワイプでスライドを移動し、横のバーで進み具合がわかります。背景、色、切り替えの動き、文言は開くたびに変わります。
- **アーティストのカードパック**：トップ5のアーティストが入ったパックを自分で破り、カードを1枚ずつめくります。聴いた量によってレアリティ（C・R・SR・UR）と枠が変わります。
- **共有**：どのスライドも画像で共有できます。最後には、まとめ・ハイライト・タイプの3種類のカードから選べます。
- **ランキング**：週・月・半年・年・全期間・期間指定で、曲・アーティスト・アルバム・ポッドキャストを集計します。順位の変化も表示します。
- **ヒストリー**：端末内の AI（対応端末では Gemini Nano、それ以外はテンプレート）が、聴き方の特徴をカードにします。ピン留めと保存ができます。
- **検索と詳細**：曲・アーティスト・アルバムごとに、初めて聴いた日、再生回数、時間帯、一緒に聴いた曲などを表示します。Spotify で開くこともできます。
- **カレンダーと比較**：毎日の再生量をヒートマップで表示し、2つの期間を並べて比べます。
- **バックアップと復元**：アプリのデータを ZIP に書き出し、別の端末で読み込めます。新しい履歴ファイルは差分だけを読み込みます。
- **日本語と英語**：端末の言語に合わせます。Android の設定でアプリごとに選ぶこともできます。

| 新しく出会ったアーティスト | いちばん聴いた日 | 時間帯 | 記録 |
|:---:|:---:|:---:|:---:|
| <img src="docs/images/newartists.jpg" alt="今年初めて聴いたアーティスト" width="200"> | <img src="docs/images/topday.jpg" alt="いちばん再生した日" width="200"> | <img src="docs/images/daypart.jpg" alt="リキャップの時間帯別の再生" width="200"> | <img src="docs/images/milestones.jpg" alt="今年達成した記録" width="200"> |

| ホーム | ランキング | ヒストリー | 詳細 |
|:---:|:---:|:---:|:---:|
| <img src="docs/images/home.jpg" alt="ホーム画面" width="200"> | <img src="docs/images/rankings.jpg" alt="月間の曲ランキング" width="200"> | <img src="docs/images/history.jpg" alt="ヒストリーのカード" width="200"> | <img src="docs/images/detail.jpg" alt="曲の詳細" width="200"> |

スクリーンショットは英語表示で、架空のデモデータを使っています。

## ビルドとインストール

Encore は APK を配布していません。リポジトリをクローンして、自分でビルドしてください。

必要なもの：Android Studio（最新版）、JDK 25（Gradle の実行用。Android Studio の JBR でも構いません）、Android 12（API 31）以降のスマートフォン。AI カードの生成に Gemini Nano を使うには、対応端末（Galaxy S24 以降、Pixel 9 以降など）が必要です。非対応の端末では、テンプレートで文章を作ります。

```bash
git clone https://github.com/Ryuto42/Encore.git
cd Encore
```

USB デバッグを有効にしたスマートフォンをつないで、次を実行します。

```bash
./gradlew :app:installRelease
```

Android Studio でフォルダを開いて実行ボタンを押しても構いません。Gradle が Android SDK を見つけられないときは、`ANDROID_HOME` を設定するか、`local.properties` に `sdk.dir` を書いてください。

リリース版は最適化され、手元のデバッグ用の鍵で署名されます。あとで新しい変更を取り込むときは、`git pull` してから同じコマンドを実行します。データはそのまま残ります。

## 使い方

### 1. 再生履歴をダウンロードする

1. Spotify の[プライバシー設定](https://www.spotify.com/account/privacy/)を開きます。
2. 「拡張ストリーミング履歴」にチェックを入れて、データをリクエストします。
3. 数日から数週間でメールが届きます。ZIP ファイルをダウンロードしてください。

### 2. アプリに読み込む

設定の「再生履歴」で、「フォルダから読み込む」か「ZIP から読み込む」を押し、ダウンロードした ZIP ファイルか展開したフォルダを選びます。あとから新しい履歴をダウンロードしたときは、同じ手順で読み込めば、まだ入っていない分だけが追加されます。

### 3. Spotify API を登録する（任意）

ジャケット画像やアーティスト写真を取得するために、Spotify Web API を使えます。登録しなくても、再生履歴の集計はすべて使えます。API キーは利用者ごとに自分で作成します。

1. [Spotify for Developers のダッシュボード](https://developer.spotify.com/dashboard)でアプリを作成します。
2. 「Web API」を選びます。Redirect URI は必須ですが、このアプリでは使わないので `http://127.0.0.1:8888/callback` などで構いません。
3. 表示された Client ID と Client Secret を、Encore の設定画面に入力します。

Spotify アカウントへのログインは不要です。Client Secret は、端末の Android Keystore で暗号化して保存します。

Spotify API には回数の制限があります。制限中は、次の公開されている取得元で画像を補います。

| 対象 | 取得元 |
|---|---|
| ジャケット | Spotify oEmbed、iTunes Search API |
| アーティスト写真 | Spotify の埋め込みページと oEmbed、Deezer API |

画像の自動取得は Wi-Fi に接続しているときだけ行います。モバイル回線で取得するときは、毎回確認します。

## プライバシー

- 再生履歴、集計結果、AI カードは、すべて端末の中だけに保存します。開発者のサーバーや利用状況の収集はありません。
- 外部に送るのは、画像やメタデータを取得するための曲 ID、アーティスト名、曲名だけです。送り先は Spotify、Apple（iTunes）、Deezer です。
- AI カードは端末上で生成します。履歴を外部の AI に送ることはありません。
- Client Secret とアクセストークンは、Android の自動バックアップとバックアップ ZIP のどちらにも含めません。

## 使っている技術

Kotlin、Jetpack Compose、Room、WorkManager、DataStore、OkHttp、kotlinx.serialization、Coil、[Kyant Backdrop](https://github.com/Kyant0/AndroidLiquidGlass)（リキッドグラス）、ML Kit GenAI Prompt API（Gemini Nano）。詳しくは [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) を見てください。

## 開発に参加する

Issue と Pull Request は日本語でも英語でも受け付けています。[CONTRIBUTING.md](CONTRIBUTING.md) を読んでください。脆弱性の報告は [SECURITY.md](SECURITY.md) の方法でお願いします。

## ライセンス

[MIT License](LICENSE)　© 2026 Ryuto Kobayashi

Spotify は Spotify AB の商標です。
