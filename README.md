# Silent Installer（確認なしインストール用の管理者アプリ）

Redmi 14C は SIM スロットが壊れていて、Xiaomi の「USB 経由でインストール」をオンにできない。
そのため `adb install` で新しいアプリを入れるたびに、スマホで「インストール」を押す必要がある。

このアプリを端末の管理者（デバイス オーナー）にすると、PC から確認なしでインストール・アンインストールできる。
Redmi は PC からの管理者登録（`dpm set-device-owner`）を拒むので、**初期化して最初の設定画面で QR コードから登録する**。

## 中身

| ファイル | 役目 |
|---|---|
| `app/` | 管理者アプリ本体（jp.dngg.silentinstaller、約 15 KB、ライブラリなし） |
| `silent-installer.jks` / `keystore.properties` | 署名の鍵。**なくすと QR の照合も更新もできなくなる。リポジトリに入れない。別の場所にも控える** |
| `make-qr.py` | 登録用の QR コード（`provisioning-qr.png`）と中身（`provisioning.json`）を作る |

QR が読み込む APK は Release v1.0.0 の `silent-installer.apk`（https://github.com/DNGG-studio/silent-installer/releases/download/v1.0.0/silent-installer.apk）。
QR を作り直すとき：`python make-qr.py <APK の URL>`。同じ鍵で署名していれば、APK を差し替えても照合値は変わらない。
| `../adb-install.ps1` | `adb install` の代わり。管理者アプリが管理者なら確認なしで入れる |

## PC から呼ぶコマンド

```powershell
adb install -r app.apk                       # プロファイルの adb 関数 → adb-install.ps1 → 管理者アプリ
adb shell am instrument -w -e cmd status jp.dngg.silentinstaller/.Command
adb shell am instrument -w -e cmd uninstall -e pkg <パッケージ名> jp.dngg.silentinstaller/.Command
adb shell am instrument -w -e cmd lock jp.dngg.silentinstaller/.Command      # 画面を消してロックする（v1.1.0 から）
adb shell am instrument -w -e cmd wake jp.dngg.silentinstaller/.Command      # 画面をつけてロック画面を外す（v1.2.0 から）
adb shell am instrument -w -e cmd grant -e pkg <パッケージ名> -e perms BLUETOOTH_SCAN,NEARBY_WIFI_DEVICES jp.dngg.silentinstaller/.Command  # 実行時の許可を与える（v1.3.0 から）
adb shell am instrument -w -e cmd release jp.dngg.silentinstaller/.Command   # 管理者を外す（初期化は要らない）
```

## エミュレータで確かめたこと（2026-11-27、Android 16 の Play 入りイメージ、AVD「DO_Test」）

- `dpm set-device-owner` で登録 → 新しいアプリ（ゆびラケ 10 MB）が確認なしで約 4 秒で入った
- アンインストールも確認なしでできた
- `release` で管理者を外せた。外したあと `adb-install.ps1` は今までのやり方（普通の adb install）に戻った
- 管理者になっても、アカウントの追加やアプリの入手元の制限は付かない（`dumpsys user` で確認）

## Redmi 14C で確かめたこと（2026-11-27、HyperOS・Android 16）

- 初期化 →「ようこそ」画面を 6 回タップ → QR を読ませて登録できた（`result=device-owner`）
- `adb install`（プロファイルの adb 関数経由）で、新しいアプリが確認なしで入った。約 20 秒（Play プロテクトの検査が約 8 秒）
- 初期化の直後は、Play の復元や Google Play 開発者サービスの更新の順番待ちで、90% のまま約 6 分止まった。落ち着けば普通に入る

## 画面を消す `lock`（v1.1.0、2026-12-07）

Redmi は `input keyevent KEYCODE_SLEEP` が拒否され、USB 給電中は「スリープモードにしない」で時間がたっても画面が消えない。
そのため管理者アプリの `lockNow()` で消す（`device_admin.xml` に `force-lock` を足した）。

- 管理者アプリの更新は、普通の `adb install -r` で入った（Redmi でも更新は拒否されない）。鍵は NAS の `04_鍵\01_アプリの署名鍵\silent-installer\`
- **更新しただけでは `force-lock` が効かない**（`No active admin ... for policy #3`）。管理者の権限は起動時に読み直されるので、**端末を 1 回再起動する**
- 再起動後、Redmi で `lock` → 画面が消えた（Awake → Asleep）。USB 給電中でも消えたまま
- QR が読み込む Release v1.0.0 の APK は `force-lock` なし。初期化して登録し直したときは、この版に更新して再起動する

## 画面をつける `wake`（v1.2.0、2026-12-09）

Redmi は USB 給電中に一度寝ると、PC からつけられなかった（`input keyevent KEYCODE_WAKEUP` は INJECT_EVENTS がなくて拒否される）。
そこで管理者アプリが透明な画面（`WakeActivity`）を開き、`setTurnScreenOn` で画面をつけ、`requestDismissKeyguard` でロック画面を外す。
デバイス オーナーなので、裏からでもこの画面を開ける。何も表示せず、すぐ閉じる。

- 結果は `result=awake（dismissed）`（寝ていた → つけてロック画面を外した）か `result=awake（not-locked）`（もともと起きていた）。どちらも `ok=true`
- 画面がつかなかったときは `ok=false` で `result=screen-off（…）`、ロック画面が残ったときは `result=screen-on-but-locked（…）`
- **PIN などのロックをかけているときは外せない**（`…、PIN などのロックあり` と出る）。Redmi は今ロックなし（スワイプだけ）
- `force-lock` のような管理者の権限は使わないので、**更新のあと再起動しなくても効く**
- Redmi で確かめたこと：`lock` → Asleep・ロック画面あり → `wake` → Awake・ロック画面なし → `am start` で設定アプリが前に出た。寝かせて 1 分以上たってからでも同じ。もともと起きているときに呼んでも、前のアプリはそのまま

## 実行時の許可を与える `grant`（v1.3.0、2026-12-13）

Redmi は `pm grant` が拒否され（`GRANT_RUNTIME_PERMISSIONS` がない。MIUI の「USB デバッグ（セキュリティ設定）」は SIM が要るので入れられない）、許可の確認の画面も PC からタップできない。
そこでデバイス オーナーの `DevicePolicyManager.setPermissionGrantState` で与える。

- `perms` はコンマ区切り。`android.permission.` は省いてよい（`BLUETOOTH_SCAN` → `android.permission.BLUETOOTH_SCAN`）
- 結果は `result=BLUETOOTH_SCAN=granted,…`。1 つでも失敗すると `ok=false`（マニフェストにない許可・端末の Android にない許可は `failed`）
- 与えたあと「アプリ側で決める」（`PERMISSION_GRANT_STATE_DEFAULT`）に戻すので、許可は残ったまま、設定の画面やアプリから外せる（固定にはしない）
- 管理者の権限（policy）は増やしていないので、**更新のあと再起動しなくても効く**
- Redmi で確かめたこと：ジャイロカート（jp.dngg.gyrokart）に BLUETOOTH_SCAN・BLUETOOTH_ADVERTISE・BLUETOOTH_CONNECT・NEARBY_WIFI_DEVICES を与え、`dumpsys package` で `granted=true`。そのまま Nearby Connections で ZTE と対戦できた

## 初期化の前にやること

1. **写真・動画など残したいものを PC か Google フォトに移す**（初期化ですべて消える）
2. スマホで使っている Google アカウントのパスワードを手元に用意する。2 段階認証の手段も確認する
3. **Mi アカウントからサインアウトし、「デバイスを探す」をオフにする**。オンのまま初期化すると、起動時に Mi アカウントのパスワードを聞かれる
4. LINE などアプリごとの引き継ぎ（トーク履歴のバックアップなど）を済ませる
5. 自宅の Wi-Fi のパスワードを手元に用意する
6. PC で `provisioning-qr.png` を画面に大きく表示しておく

## 初期化と登録の手順

1. 設定 →「デバイス情報」→「工場出荷時の状態に戻す」→ すべてのデータを消去
2. 起動したら、**最初の画面（言語を選ぶ・「ようこそ」の画面）の何もないところを 6 回続けてタップ**する
   - QR コードの読み取り画面（またはカメラの準備のための Wi-Fi 接続）が出たら成功
   - 何も起きないとき：言語を選んで次の画面へ進み、そこでも 6 回タップを試す。Wi-Fi の選択画面まで進んでも出ないときは、この機種では QR 登録ができない（そのまま普通に設定を進めれば、元の使い方に戻る）
3. Wi-Fi に接続し、PC に表示した QR コードを読ませる
4. 「この端末は組織が管理します」と出るので進む。管理者アプリが自動でダウンロードされ、登録される
5. そのあとは普通の設定。Google アカウントでログインし、Play ストアからアプリを入れ直す
6. 開発者向けオプションと USB デバッグをオンにし直し、PC を許可する
7. PC で `adb shell am instrument -w -e cmd status jp.dngg.silentinstaller/.Command` → `result=device-owner` なら完了

## 元に戻すとき

`adb shell am instrument -w -e cmd release jp.dngg.silentinstaller/.Command` で管理者を外せる（初期化は要らない）。
外したあとはアプリとしてアンインストールできる。
