# mc-network

Minecraft Java Edition **26.4.1** のマルチサーバーネットワークを [enderpin](https://github.com/aomona/enderpin) で管理するワークスペース。

Velocity プロキシの背後にゲームサーバーを並べる構成: サバイバル（Fabric）/ クリエイティブ2種（Fabric）。入口はPaperの雪の広場。このMac用のFabricクライアントも同居。

## デプロイ済み構成（opc@129.225.132.162 / Oracle Linux 9 aarch64）

| サービス | ターゲット | Listen | 用途 |
| --- | --- | --- | --- |
| `enderpin-proxy` | `proxy` (Velocity 4.4.1) | `0.0.0.0:25575`（公開＋VPN） | 入り口。online-mode=true、modern forwarding、`try=[lobby, survival]` |
| `enderpin-lobby` | `lobby` (Paper build 79) | `127.0.0.1:25571` | 雪の広場（Adventure） |
| `enderpin-survival` | `survival` (Fabric) | `127.0.0.1:25572` | サバイバル（シード固定） |
| `enderpin-creative_flat` | `creative-flat` (Fabric) | `127.0.0.1:25573` | クリエイティブ（superflat・構造物なし・Mobスポーンなし〈gamerule〉） |
| `enderpin-creative_seed` | `creative-seed` (Fabric) | `127.0.0.1:25574` | クリエイティブ（survivalと同一シード） |
| `mc-wss-server`（既存） | calcite 26.4 WSS | `10.77.0.3:25565` | 既存サーバー（無変更で稼働継続） |

- **シード値**: `1437543890183167021`（survival と creative-seed で共通）
- Velocity の `[servers]` 名: `survival` / `creative_flat` / `creative_seed`
- ホストは 2vCPU / 10GB RAM のためメモリは控えめ（proxy 512 / lobby 512 / survival 1536 / creative-flat 2560 / creative-seed 1536 MiB）
- firewalld: public ゾーンで `25575/tcp` を開放。既存calcite用に rich rule `10.77.0.1 → 25565` を維持
- OCI セキュリティリスト（Default Security List for mona）に TCP 25575 from 0.0.0.0/0 を追加済み（OCI CLIで適用）
- SELinux: `/srv/enderpin` ツリーに `usr_t` ラベルを付与済み（`/srv` のデフォルト `var_t` ではサービスから実行できない）

## サーバーごとの地図

Xaero’s World Map と Minimap はクライアントの任意機能。両方なしでも参加でき、配布クライアントには従来どおり両方を同梱する。World Map のサーバー側のIDを無視する設定はオフにする。

Fabric 3台とPaperロビーは `map-id/` の小さなMod・プラグインで、クライアントが受信登録したチャンネルにだけ識別番号を送る。入室、チャンネル登録、復活、ディメンション移動で通知する。地図そのものやプレイヤー位置の同期は行わない。Velocityへの追加設定は不要。

IDはメインワールドの `xaeromap.txt` に保存する。既存ファイルはそのまま引き継ぎ、ない場合だけ初回起動時に作成する。ワールドのバックアップにはこのファイルを含める。別サーバーとしてワールドを複製する際はIDの重複に注意。ファイルが壊れている場合は上書きせず通知を停止する。

Java 25で `./map-id/build.sh` を実行すると両方のJARを生成し、保存形式と手元のXaeroクライアントJARでのデコードをテストする。事前にEnderpinでclient・survival・lobbyを同期し、FabricサーバーとPaperの展開済みライブラリを用意する。

## LitematicaのServux再接続修正

Litematica 0.30.2 は、Servuxのないサーバー（Paperロビーなど）に入ると接続を諦め、ゲームを再起動するまでServuxを使わなくなる。クライアント用の小さなMod `client/files/mods/aomona-litematica-fix.jar` で、切断・サーバー移動・`entityDataSync` の切り替え時に必ず再接続できるようにする。Litematica側で修正されたら削除する。

Servuxを使うには、クライアントのLitematicaで `entityDataSync` をオンにする（初期値はオフ）。

クライアントを同期した状態で、Java 25で `./litematica-fix/build.sh` を実行するとJARを生成し、実際のFabric LoaderとLitematicaで不具合の再現と修正をテストする。Litematicaの更新時にも実行する。

## 再起動の予告と投票

本番CDでは変更対象が確定した時点で、最初の停止までの5分間を全サーバーで共有する。5分・1分・30秒前と途中参加時にゲーム内チャットで通知する。各台は表示された順に更新される。オンラインの全員が **[今すぐ再起動]** を押すと前倒しする。未投票者がいれば予定時刻まで待つ。退出で票は消え、接続者がゼロならすぐに進む。チャットのボタンは進行中の投票だけに有効で、プレイヤーが再起動処理を開始することはできない。

survival・creative-flat・creative-seed の再起動時には対象のプレイヤーをロビーへ移す。ロビーが未登録の場合や8秒以内に移動できなかった場合は切断する。ロビー自体の再起動ではロビーのプレイヤー、プロキシの再起動では全員が切断される。

手動メンテナンスは手元から `./deploy/restart.sh survival`、複数台なら `./deploy/restart.sh creative_flat creative_seed`。ほかに `lobby`、`proxy` を指定可能。SSHとsudoが必要。同じ予告・投票を行い、対象の接続者に再起動を知らせてsystemdで順に再起動する。CDと同時に実行しない。OCIの強制再起動・直接のsystemctl・ゲーム内stopはこの手順を通らない。

## Velocityの機能更新

Java 25で `./build-plugins.sh` を実行する。常駐JARはVelocityのイベント、ログイン判定、リンク・認証コード、JDA接続を保持する。Discordハンドラーと再起動投票は `bridge/dist/features.jar` と同名の `.sha256` を一緒にコミットする。機能のみの変更時、CDは稼働中のプロキシに新しいJARを転送し、投票終了後に別のクラスローダーで起動してから切り替える。初期化失敗時は旧版で継続する。常駐部分、API境界、依存やプロキシ設定が変わる場合は通常の再起動を行う。単体でプロキシを構築する場合も `plugins/aomonabridge/features.jar` に機能JARを配置する。

## Discordでの運用

- 指定チャンネルに入室・移動・退室を通知し、オンライン一覧を同じ投稿に反映する（変更時、約5秒間隔）。投稿IDはプロキシの `plugins/aomonabridge/players.id` に保存する。`/players` は本人だけに現在の一覧を表示する。
- 指定ギルドの Admin ロール（`discord.properties` の `adminRole` ID）だけが `/mc server:survival command:list` を実行できる。選択先は lobby、survival、creative_flat、creative_seed。先頭の / は省略可。**コンソール権限で実行される**ためロール付与は慎重に行う。応答は本人限定で先頭パケットの約1900文字まで。コマンド自体のゲーム内通知やサーバーログは残る場合がある。
- 本番inventoryの `discord_console: true` で127.0.0.1のバックエンドにのみRCONを設定する。ポートはゲーム用+1000（26571〜26574）。Botトークンからサーバーごとに別のパスワードを導出する。トークン変更時は全台を再デプロイする。生成されたserver.propertiesとバックアップは秘密情報として扱う。

## 雪の広場とDiscord連携

初回接続時に表示された5桁の番号を、指定Discordサーバーで `/whitelist code:12345` のように入力して再接続する。番号は発行から5分有効で、再試行は30秒ごと。1人1アカウント。Discordメンバー全員が登録可能。登録後はDiscord脱退時にも自動解除されない。解除はプロキシ停止中に `proxy/run/plugins/aomonabridge/links.properties` の該当Discord IDの行を削除して再起動する。

| コマンド | 移動先 |
|---|---|
| `/hub`、`/lobby` | 雪の広場 |
| `/s1` | 正面の緑のゲート、Survival |
| `/c1` | 左の水色のゲート、Creative Flat |
| `/c2` | 右の紫のゲート、Creative Seed |

通常チャットは全サーバーとDiscordの指定チャンネル間で共有される。同じサーバー内は元のチャットを使う。DiscordのBot・Webhook・添付のみの投稿は転送しない。Discord側の投稿は500文字まで。発言はバックエンド側でのフィルタリング前にVelocityが受け取る。

### 管理者向け

- `proxy/files/plugins/aomonabridge/discord.properties` にguildとchannelを指定。Botを `bot` と `applications.commands` で招待し、Message Content Intent、チャンネルの閲覧・メッセージ送信を許可する。管理者権限は不要。
- GitHub ActionsのRepository secret `DISCORD_BOT_TOKEN` にBotトークンを設定する。ローテーション時は `ENDERPIN_SECRET_REVISION` も更新し、手動実行。Ansibleがプロキシにのみ権限0600で配布する。ローカル手動デプロイ時も同名の環境変数を設定する。
- `SnowLobby` は専用ワールド `snow_plaza` の中央を起動時に再構築する。手動建築用ワールドには使用しない。
- Java 25、Gradle 9とローカルのVelocity・Paperキャッシュを用意して `./build-plugins.sh` でテストとJAR作成を行う。ソースと更新した両JARを一緒にコミットする。

## MOD構成

- **creative-flat 限定**: [Axiom](https://modrinth.com/mod/axiom)（Fabric版・クライアント側任意導入で高速ブロック配置転送・スキーマティック貼り付けに対応）
- **creative-flat / creative-seed 限定**: [WorldEdit 7.4.7-beta-01](https://modrinth.com/plugin/worldedit/version/Fgorsc3u)（Fabric版）
- **Fabricサーバー共通**: fabric-api, lithium, ferrite-core, carpet, [Servux](https://modrinth.com/mod/servux), Aomona Map ID, fabricproxy-lite（Velocity転送に必須）
- **クライアント**: fabric-api, carpet, sodium, iris, immediatelyfast, entityculling, modmenu（beta）、xaeros-minimap, xaeros-world-map、masa mods（malilib, tweakeroo, item-scroller, litematica, minihud）

既知の制約（26.4.1時点）:
- Open Parties and Claims（Xaeroマップのサーバー側）は 26.3 までしかリリースがなく未導入
- TweakerMore は 26.4 用のみで 26.4.1 非対応のため未導入
- modmenu は 26.4.1 向けが beta のみのため `prerelease = true` で許可
- Paper build 79 は 26.4.1 が ALPHA チャンネルのみのため明示固定（`lobby` ターゲット）

## ローカル起動（このMac）

```sh
enderpin sync --target all          # 初回・構成変更時
enderpin run --target survival --accept-eula
enderpin run --target proxy
# クライアント（初回は Microsoft アカウントでログイン）
enderpin login
enderpin run --target client --connect <プロキシのアドレス>:25575
```

注意: Paper はパスに `+` や `!` を含むディレクトリで起動できないため、このワークスペース（`U+26C4`）では `lobby` のローカル起動ができない。デプロイ先の `/srv/enderpin` は問題なし。

## ゲーム内で設定するgamerule

モブスポーン抑制はgameruleで設定済み（**26.4.1ではgamerule IDがsnake_case化**しており、旧 `doMobSpawning` は `spawn_mobs` に改名）:

```
gamerule spawn_mobs false    # creative-flat に設定済み・world/data/minecraft/game_rules.dat に保存済み（CI再デプロイ後も保持を確認）
```

creative-flat は高速飛行やGC停止後の巻き戻しを防ぐため、移動チェックも無効にしている（`gamerule player_movement_check false`）。

構造物なしは `generate-structures=false`（ワールド生成設定。gameruleには構造物生成の項目はない）で対応済み。creative-seed にも同じgameruleを適用する場合は同様に `gamerule spawn_mobs false` を実行

## デプロイ（Ansible）

`deploy/ansible/` に enderpin 公式テンプレートを配置済み。単一ホスト構成（バックエンドは loopback、プロキシはVPNインターフェースにバインド）。

```sh
python3 -m venv .venv && .venv/bin/pip install -r deploy/ansible/requirements.txt
cd deploy/ansible
../../.venv/bin/ansible-playbook -i inventory.yml deploy.yml \
  --ask-vault-pass -e @vault.yml -e "enderpin_revision=$(git rev-parse HEAD)"
```

- `vault.yml` は ansible-vault で暗号化済み（forwarding secret を格納）
- デプロイは `files/` の予約キー（server-ip/server-port/online-mode 等、velocity.toml の bind/servers 等）を自動生成する。`files/` にこれらを書かないこと
- `enderpin_root`（`/srv/enderpin`）は事前に `root:root` モード `0711` で作成すること（プレイブックが暗黙作成すると最初のインスタンスユーザー所有・0700 になり他インスタンスから traverse できなくなる）
- SELinux Enforcing のホストではデプロイ後に `semanage fcontext -a -t usr_t "/srv/enderpin(/.*)?" && restorecon -Rv /srv/enderpin` が必要
- インスタンス名は `[a-z][a-z0-9_]{0,23}`（ハイフン不可。manifestのターゲット名とは別）

## CI/CD（main push で自動デプロイ）

`main` への push で GitHub Actions が **plan → apply** を自動実行する（`.github/workflows/deploy.yml`、ランナーは GitHub-hosted `ubuntu-latest`）。`README.md` / `docs/**` / `client/**` / `.gitignore` の変更はデプロイをトリガーしない（`paths-ignore`）。Actions タブから `workflow_dispatch` で手動実行も可能。

- 各 run はクリーンな ephemeral VM 上で、inventory にピン留めされた**リテラルのコントローラパス**を再作成する：enderpin v0.4.6 リリース資産（linux-x64 inspector / linux-arm64 サーバー用バイナリ）をダウンロード→SHA256検証→配置
- 前回デプロイ記録 `last.json` は `actions/cache`（`enderpin-state-*`）で run 間に永続化され、plan の diff（Added/Changed/Unchanged）に使われる
- SSH は **CD専用鍵**（GitHub secret `ENDERPIN_SSH_KEY`。サーバーの `authorized_keys` には `restrict` 付きで登録済み）。ローカルコピー: `~/.enderpin-cd/ssh/enderpin_cd_ed25519`
- GitHub Secrets: `ENDERPIN_VAULT`（暗号化vault.yml全文）/ `ENDERPIN_VAULT_PASSWORD` / `ENDERPIN_SSH_KEY`。Vars: `ENDERPIN_SECRET_REVISION`（vaultをローテーションしたら更新）/ `ENDERPIN_MANAGE_VPN=false`
- `minecraft-production` environment は承認者なし＝pushで即デプロイ。手動承認を挟みたくなったら required reviewers を追加する
- `enderpin.toml` と `enderpin.lock` の変更時は、plan で各サーバーが使う設定・グループ・パッケージ・ランタイムを前回の適用時と比較する。クライアントだけの変更なら全台が `Unchanged` になり、deploy を省略する。前回の記録や比較に必要な Git 履歴がない場合は実機照合に進む。
- 変更があれば実機の管理ファイルを一括照合し、差分があるか照合できない台のみ並列でステージングする。各台の入力は圧縮してまとめて転送し、実機と同じファイルは現地でコピーする。全ファイルの SHA-256 と全台の準備結果を確認してから順番に切り替える。対象別の設定・lock・配布ファイル・バイナリ・systemd unit に差分がある台だけ再起動する。
- Macから手動デプロイする場合は override inventory `~/.enderpin-cd/inventory-mac.yml`（darwin-arm64 inspector ピン）を使う: `ansible-playbook -i ~/.enderpin-cd/inventory-mac.yml deploy.yml ...`

### ゲームを止めずにEnderpinだけ更新する

1. リリースの版と実行ファイルのSHA-256をinventoryとworkflowで更新する。通常の自動デプロイを避けるため、この変更は単独でコミットし、mainに入るコミットのメッセージに `[skip ci]` を付ける。
2. Actionsで「Deploy Minecraft network」を開き、mainで `binary_only` にチェックして実行する。CLIなら `gh workflow run deploy.yml --ref main -f binary_only=true` を使う。Macからの手動実行は `cd deploy/ansible && ansible-playbook -i ~/.enderpin-cd/inventory-mac.yml upgrade.yml`。
3. 5台の実行ファイル、PIDと起動時刻を確認する。現在のEnderpinプロセスは次回の通常起動まで旧版を使い続ける。設定やMOD、通常デプロイの記録は更新されない。通常デプロイと並行実行しないこと。

## プレイヤーの接続経路（解決済み）

Velocity は `0.0.0.0:25575` にバインドされ、**公開アクセス可能**。このMacから `129.225.132.162:25575` へのTCP疎通を検証済み。プレイヤーは初回登録後に `lobby` へ接続する。ロビーが利用できない場合は `survival` を試す。

- OCI: セキュリティリストに TCP 25575（0.0.0.0/0）を追加済み
- ホスト: firewalld public ゾーンに 25575/tcp を開放済み
- VPN経由（`10.77.0.3:25575`）でも到達可能

### 接続アドレス（⛄サブドメイン）

DNSは **aomona.me**（Cloudflare）に設定済み：

- A `xn--58h.aomona.me`（⛄のpunycode）→ `129.225.132.162`
- SRV `_minecraft._tcp.xn--58h.aomona.me` → `0 0 25575 xn--58h.aomona.me`

**クライアントに入力するアドレスは `xn--58h.aomona.me` が確実**（SRVレコードが自動的にポート25575へ誘導。Java実験で疎通確認済み）。

絵文字そのままの `⛄.aomona.me` は注意が必要：JavaのJNDIは非ASCIIラベルのSRV参照を `InvalidNameException` で拒否するため、デフォルトポート25565へフォールバックして接続失敗になる。回避策：
- `⛄.aomona.me:25575` とポートを明記する（SRV参照をスキップ。macOSのgetaddrinfoがIDN変換するのでMacでは接続可）
- またはVelocityを25565でもlistenさせる（要firewalld/OCI開放。Linux/glibcはIDN変換しないため他OSでは絵文字A参照自体が失敗する可能性あり）

## 既知の問題・メモ

- superflatワールドは `generator-settings` に明示的なプリセットJSONが必要（空 `{}` だと `No key layers` エラーでvoidワールドになる）。`creative-flat` は classic_flat、`lobby` は雪原用のレイヤーを指定
- 以前試作したcalcite製WSSハブは「Velocity経由でないと意味がない」ため削除済み（`/opt/mc-server-2`・`mcserver2`ユーザー・25580のfirewalldルールも除去済み）
