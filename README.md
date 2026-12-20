# mc-network

Minecraft Java Edition **26.4.1** のマルチサーバーネットワークを [enderpin](https://github.com/aomona/enderpin) で管理するワークスペース。

SMP とクリエイティブを掛け合わせた構成: ロビー（Paper）/ サバイバル（Fabric）/ クリエイティブ2種（Fabric）/ Velocity プロキシ、加えてこのMac用のFabricクライアント。

## ターゲット構成

| ターゲット | 種別 | ローダー | ポート（デプロイ時） | メモリ | 用途 |
| --- | --- | --- | --- | --- | --- |
| `proxy` | proxy | Velocity 4.4.1 | `10.77.0.3:25575`（VPNのみ） | 512 MiB | 入り口。online-mode=true、modern forwarding |
| `lobby` | server | Paper build 79 | `127.0.0.1:25571` | 512 MiB | ロビー（superflat・構造物なし） |
| `survival` | server | Fabric | `127.0.0.1:25572` | 1536 MiB | サバイバル（シード固定） |
| `creative-flat` | server | Fabric | `127.0.0.1:25573` | 1024 MiB | クリエイティブ（superflat・構造物なし・モブスポーンなし） |
| `creative-seed` | server | Fabric | `127.0.0.1:25574` | 1536 MiB | クリエイティブ（survivalと同一シード） |
| `client` | client | Fabric | — | 2048 MiB | このMac用のクライアント |

- **シード値**: `1437543890183167021`（survival と creative-seed で共通）
- デプロイ先ホストは 2vCPU / 10GB RAM のためメモリは控えめ。`enderpin.toml` の `memory_mib` で調整可能
- Paper build 79 は 26.4.1 が ALPHA チャンネルのみのため明示固定。STABLE が出たら `enderpin update` で追従

## MOD構成

- **Fabricサーバー共通**: fabric-api, lithium, ferrite-core, carpet, fabricproxy-lite（Velocity転送に必須）
- **クライアント**: fabric-api, sodium, iris, immediatelyfast, entityculling, modmenu（beta）、xaeros-minimap, xaeros-world-map、masa mods（malilib, tweakeroo, item-scroller, litematica, minihud）

既知の制約（26.4.1時点）:
- Open Parties and Claims（Xaeroマップのサーバー側）は 26.3 までしかリリースがなく未導入。waypoint 共有などは使えない
- TweakerMore は 26.4 用のみで 26.4.1 非対応のため未導入
- modmenu は 26.4.1 向けが beta のみのため `prerelease = true` で許可

## ローカル起動

```sh
enderpin sync --target all          # 初回・構成変更時
enderpin run --target survival --accept-eula
enderpin run --target proxy
# クライアント（初回は Microsoft アカウントでログイン）
enderpin login
enderpin run --target client --connect <プロキシのアドレス>:25575
```

注意: Paper はパスに `+` や `!` を含むディレクトリで起動できない（このワークスペースを `U+26C4` のようなパスに置くと lobby がローカル起動できない）。デプロイ先の `/srv/enderpin` は問題なし。

## ゲーム内で設定するgamerule

`doMobSpawning` は server.properties ではなくワールド内gameruleのため、初回参加後にopで実行:

```
/gamerule doMobSpawning false    # creative-flat と lobby で実行
```

## デプロイ（Ansible）

`deploy/ansible/` に enderpin 公式テンプレートを配置済み。単一ホスト構成（バックエンドは loopback、プロキシはVPNインターフェースにバインド）。

```sh
# 1. inventory.yml の REPLACE_WITH_* を埋める（SSHユーザー・ホスト・LinuxバイナリのSHA-256）
# 2. bin/ に enderpin v0.4.3 の linux-arm64 バイナリを配置し SHA-256 を inventory に記入
# 3. EULA同意済みなら enderpin_accept_eula: true にする
python3 -m venv .venv && .venv/bin/pip install -r deploy/ansible/requirements.txt
cd deploy/ansible
../../.venv/bin/ansible-playbook -i inventory.yml deploy.yml \
  --ask-vault-pass -e @vault.yml -e "enderpin_revision=$(git rev-parse HEAD)"
```

- `vault.yml` は ansible-vault で暗号化済み（forwarding secret を格納）。パスワードは別途共有
- デプロイは `files/` の予約キー（server-ip/server-port/online-mode 等、velocity.toml の bind/servers 等）を自動生成する。`files/` にこれらを書かないこと（デプロイが拒否する）

## プレイヤーの接続経路（要設計）

プロキシは VPN インターフェース `10.77.0.3:25575` にバインドするが、VPNゲートウェイ（161.33.14.67）は FORWARD policy drop でVPNクライアント同士の直接通信を遮断している。既存calciteサーバーは Caddy（mc.aomona.com:443 → WSS → 10.77.0.3:25565）経由でのみ到達可能。本ネットワークへの接続経路（Caddy追加・ゲートウェイの転送開放・公開ポートなど）は別途決定が必要。
