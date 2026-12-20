# mc-network

Minecraft Java Edition **26.4.1** のマルチサーバーネットワークを [enderpin](https://github.com/aomona/enderpin) で管理するワークスペース。

SMP とクリエイティブを掛け合わせた構成: Velocity プロキシ / サバイバル（Fabric）/ クリエイティブ2種（Fabric）、加えてこのMac用のFabricクライアント。Paperロビー（`lobby` ターゲット）はmanifestに定義済みだが、初期デプロイではcalciteハブに役割を譲って未デプロイ（inventoryに1エントリ追加すればデプロイ可能）。

## デプロイ済み構成（opc@129.225.132.162 / Oracle Linux 9 aarch64）

| サービス | ターゲット | Listen | 用途 |
| --- | --- | --- | --- |
| `enderpin-proxy` | `proxy` (Velocity 4.4.1) | `10.77.0.3:25575` | 入り口。online-mode=true、modern forwarding |
| `enderpin-survival` | `survival` (Fabric) | `127.0.0.1:25572` | サバイバル（シード固定） |
| `enderpin-creative_flat` | `creative-flat` (Fabric) | `127.0.0.1:25573` | クリエイティブ（superflat・構造物なし） |
| `enderpin-creative_seed` | `creative-seed` (Fabric) | `127.0.0.1:25574` | クリエイティブ（survivalと同一シード） |
| `mc-wss-server-2` | calcite nightly-2026-12-20 | WS `10.77.0.3:25580` / TCP `127.0.0.1:25581` | MonaLauncher WSSハブ（superflat・creative） |
| `mc-wss-server`（既存） | calcite 26.4 | WS `10.77.0.3:25565` / TCP `127.0.0.1:25566` | 既存サーバー（無変更で稼働継続） |

- **シード値**: `1437543890183167021`（survival と creative-seed で共通）
- Velocity の `[servers]` 名は `survival` / `creative_flat` / `creative_seed`、`try = ["survival"]`
- ホストは 2vCPU / 10GB RAM のためメモリは控えめ（proxy 512 / survival 1536 / creative-flat 1024 / creative-seed 1536 MiB）
- firewalld の rich rule でゲートウェイ `10.77.0.1` から `25565`（既存）・`25575`・`25580` のみ許可（10月時点の既存ルールに倣って追加）
- SELinux: `/srv/enderpin` ツリーに `usr_t` ラベルを付与済み（`/srv` のデフォルト `var_t` ではサービスから実行できない）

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
/gamerule doMobSpawning false    # creative-flat（およびcalciteハブ）で実行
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
- `enderpin_root`（`/srv/enderpin`）は事前に `root:root` モード `0711` で作成すること（プレイブックが暗黙作成すると最初 のインスタンスユーザー所有・0700 になり他インスタンスから traverse できなくなる）
- SELinux Enforcing のホストではデプロイ後に `semanage fcontext -a -t usr_t "/srv/enderpin(/.*)?" && restorecon -Rv /srv/enderpin` が必要

## プレイヤーの接続経路

- **calciteハブ（WSS）**: ゲートウェイのCaddyに追加するサイトブロック＋DNSレコードが必要。Caddy側設定例:
  ```
  mc2.aomona.com {
      tls { issuer acme { disable_http_challenge } }
      reverse_proxy 10.77.0.3:25580 {
          header_up X-Forwarded-Proto https
          header_up X-MonaLauncher-Wss-Token {$MONA_WSS_TOKEN_2}
      }
  }
  ```
  トークンはホストの `/etc/mc-wss-server-2.env`（`MONA_WSS_TOKEN`）とゲートウェイのCaddy環境変数で一致させること。ゲートウェイからの疎通は検証済み（正しいトークン＋`X-Forwarded-Proto: https` で 101、誤トークンで 403）
- **Velocityネットワーク（25575）**: 標準MCプロトコルのためCaddy（HTTP/WSS）では中継できない。VPNクライアント同士の直接通信はゲートウェイのFORWARD policy dropで遮断されているため、経路設計（ゲートウェイの転送開放・TCPリレー・公開ポートなど）が別途必要

## 既知の問題

- **calcite2 は停止時にSIGSEGV**（終了コード101）する。ワールド保存はクラッシュ前に完了するためデータは安全だが、monalauncher-wsプラグイン（12/13ビルド）とcalcite nightly-2026-12-20のABI不整合の可能性。クラッシュレポートはホストの `/opt/mc-server-2/crash-reports/`
- superflatワールドは `generator-settings` に明示的なプリセットJSONが必要（空 `{}` だと `No key layers` エラーで void ワールドになる）。`creative-flat`/`lobby` の `files/server.properties` に classic_flat 相当のJSONを設定済み
