# mc-network

Minecraft Java Edition **26.4.1** のマルチサーバーネットワークを [enderpin](https://github.com/aomona/enderpin) で管理するワークスペース。

Velocity プロキシの背後にゲームサーバーを並べる構成: サバイバル（Fabric）/ クリエイティブ2種（Fabric）。ロビーはVelocityのバックエンドとして後から追加する設計（`lobby` ターゲットはmanifestに定義済み・未デプロイ）。このMac用のFabricクライアントも同居。

## デプロイ済み構成（opc@129.225.132.162 / Oracle Linux 9 aarch64）

| サービス | ターゲット | Listen | 用途 |
| --- | --- | --- | --- |
| `enderpin-proxy` | `proxy` (Velocity 4.4.1) | `10.77.0.3:25575` | 入り口。online-mode=true、modern forwarding、`try=[survival]` |
| `enderpin-survival` | `survival` (Fabric) | `127.0.0.1:25572` | サバイバル（シード固定） |
| `enderpin-creative_flat` | `creative-flat` (Fabric) | `127.0.0.1:25573` | クリエイティブ（superflat・構造物なし・peaceful） |
| `enderpin-creative_seed` | `creative-seed` (Fabric) | `127.0.0.1:25574` | クリエイティブ（survivalと同一シード） |
| `mc-wss-server`（既存） | calcite 26.4 WSS | `10.77.0.3:25565` | 既存サーバー（無変更で稼働継続） |

- **シード値**: `1437543890183167021`（survival と creative-seed で共通）
- Velocity の `[servers]` 名: `survival` / `creative_flat` / `creative_seed`
- ホストは 2vCPU / 10GB RAM のためメモリは控えめ（proxy 512 / survival 1536 / creative-flat 1024 / creative-seed 1536 MiB）
- firewalld の rich rule でゲートウェイ `10.77.0.1` から `25565`（既存）・`25575`（Velocity）のみ許可
- SELinux: `/srv/enderpin` ツリーに `usr_t` ラベルを付与済み（`/srv` のデフォルト `var_t` ではサービスから実行できない）
- ロビーを足す時: `lobby`（Paper build 79）インスタンスを inventory に追加（`127.0.0.1:25571` 推奨）し `enderpin_backends` と `enderpin_try` を更新して再デプロイ

## MOD構成

- **Fabricサーバー共通**: fabric-api, lithium, ferrite-core, carpet, fabricproxy-lite（Velocity転送に必須）
- **クライアント**: fabric-api, sodium, iris, immediatelyfast, entityculling, modmenu（beta）、xaeros-minimap, xaeros-world-map、masa mods（malilib, tweakeroo, item-scroller, litematica, minihud）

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

`doMobSpawning` は server.properties ではなくワールド内gameruleのため、初回参加後にopで実行:

```
/gamerule doMobSpawning false    # creative-flat で実行
```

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

## プレイヤーの接続経路（未解決の設計事項）

Velocity は `10.77.0.3:25575` にバインド済みで、ゲートウェイ `10.77.0.1` からの疎通は検証済み（TCP接続確立を確認）。ただし**プレイヤーが実際に接続できる経路は未設計**:

- ゲートウェイの FORWARD は policy drop で、VPNクライアント同士の直接通信（プレイヤーPC → `10.77.0.3:25575`）は遮断される
- クライアント側firewalldもゲートウェイ `10.77.0.1` からのみ許可（既存 `25565` ルールに倣った rich rule）
- 選択肢: (a) ゲートウェイでVPNクライアント間フォワーディングを開放＋クライアント側firewalldをVPNサブネットに widen、(b) ゲートウェイ公開IPでTCPリレー、(c) Velocityを公開バインド＋OCIセキュリティリスト＋firewalldポート開放

## 既知の問題・メモ

- superflatワールドは `generator-settings` に明示的なプリセットJSONが必要（空 `{}` だと `No key layers` エラーでvoidワールドになる）。`creative-flat`/`lobby` の `files/server.properties` に classic_flat 相当のJSONを設定済み
- 以前試作したcalcite製WSSハブは「Velocity経由でないと意味がない」ため削除済み（`/opt/mc-server-2`・`mcserver2`ユーザー・25580のfirewalldルールも除去済み）
