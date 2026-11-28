# Splatoon - Paper 26.1.2 ターフウォー・ミニゲーム

Paper **26.1.2** で動く、ハブサーバー向けのスプラトゥーン風ミニゲームプラグインです。
2 チームに分かれてインクで床を塗り、制限時間終了時に塗装率の高いチームが勝ちます。

- 参加待機キュー → 自動カウントダウン → 試合 → 結果表示 → ハブへ戻る、まで自動で進行
- 最大 **4v4**（`game.team-size` で 1v1〜4v4 に変更可能）
- **GeyserMC + Floodgate 完全対応**: Geyser v2 カスタムアイテム（全 214 モデル）＆ Bedrock 3D リソースパックを自動生成・自動同期。Bedrock プレイヤーは 3D モデル表示・ホットバー 3 スロット操作（メイン / サブ / スペシャル）・左クリック射撃に対応
- **Java 26.1.2 3D 武器モデルパック同梱・自動配信**: 発射・チャージ・振り・傘開閉アニメーション付き 3D モデルパックを内蔵 HTTP サーバー（または外部 URL）で Java プレイヤーへ自動送信（Bedrock プレイヤーには自動スキップ）
- **WorldGuard 必須連携**: 既存の建築をそのままステージとして登録（Schematic 不要、床は自動走査）
- **広場（イカ化エリア）＆鉄格子・柵すり抜け**: WorldGuard リージョンを広場として登録（`/splatoon plaza set`）すると、そのエリア内でスニーク（しゃがみ）するだけで**イカ状態**に変身可能。試合中・広場のイカ状態では**鉄格子・柵・銅の格子を横＆下にすり抜け**でき、すり抜けられたくないブロックは専用ワンド（`/splatoon grate wand`：右クリック適用・左クリック解除）で指定＆パーティクル可視化 ON/OFF 可能
- **ステージ保存 / 自動リセット / ローテーション / 塗り設定ワンド**: 試合終了ごとに保存した状態へ戻し、複数登録時は次のステージへ自動切替。専用ワンド（`/splatoon wand`）で個別のブロックごとに「🟢 塗れる / 🔴 塗れない」を右クリック選択・左クリック解除し、緑/赤パーティクルでリアルタイム可視化可能
- **Citizens 任意連携**: 参加 / 装備 / 退出 NPC に加え、**ブキ屋（カンブリアームズ）・アタマ屋・フク屋・クツ屋** の店舗 NPC をコマンドまたは GUI から設置可能
- **本家スプラトゥーン3風 ショップ UI・通貨・`?` ギア成長システム**:
  - **ブキ屋（`/splatoon shop weapon`）**: ランクアップ等で獲得できる **ブキチケット**（ランク到達済み 1 枚 / 先行購入 3 枚）で全 181 ブキを購入
  - **アタマ屋・フク屋・クツ屋（`/splatoon shop head|clothing|shoes`）**: 試合報酬の **コイン** で全 36 種のギア装備を購入・レア度アップ。各装備は「固定メインギア 1 つ ＋ `?` サブギア枠（初期 ★0 は最大 1 枠 → ★1 で 2 枠 → ★2 で最大 3 枠）」を持ち、試合のギア EXP で `?` ギアが実サブギアへ解放され試合に反映
  - **常時表示ロビー通貨 HUD & ショップ内所持数 HUD**: コイン・ブキチケット・ランクを常時表示（`/splatoon balance` / `/splatoon hud [on|off]`）
- **クロスプラットフォーム・ネイティブ UI（共通 UI 基盤）**: 接続エディションを自動判定し、Java 版は **Paper 26.1.2 公式 Dialog API**（3D ブキプレビュー・キーワード検索欄・スライダー・チェックボックス・ドロップダウン対応）、Bedrock 版は **Floodgate Cumulus フォーム**（3D ブキアイコン付き）で表示。`plugins/Splatoon/ui/custom_menus.json` で独自共通 JSON メニュー（`/splatoon ui [メニューID]`）も作成可能。従来のチェスト GUI にも切替可能
- **カスタム Bitmap Font HUD（`splatoon:hud`）**: Java 版リソースパックに 52 種の HUD スプライト（インク残量タンク・スペシャルゲージ・サブアイコン・ウデマエバッジ・コイン・ブキチケット・`?` ギアスロット・★アイコン・ロゴ）を同梱しアクションバーをグラフィカルに表示（Bedrock 版は自動でカラー Unicode HUD へフォールバック）
- プログラムで建築する対称アリーナ（ステージ未選択時のフォールバック）
- **スプラトゥーン3 全 181 ブキ完全実装**: 11 カテゴリ（シューター / ローラー / チャージャー / スロッシャー / スピナー / マニューバー / シェルター / ブラスター / フデ / ストリンガー / ワイパー）＋バンカラコレクション 30 種＋ヒーロー / オーダー / オクタレプリカ＋クマサン印 8 種。カテゴリ別・ページ送り付き装備 GUI で選択可能
- **全 14 サブウェポン / 全 19 スペシャルウェポン**: 各ブキに公式準拠のサブ / スペシャルを固定割当し、全 214 種類の 3D モデルに対応
- **本家スプラトゥーン3風 ランク & ウデマエシステム（ブキ必要ランク解放対応）**: プレイヤーランク（Lv.1〜99 / ★プレステージ＋EXP）、**全 181 ブキへの必要ランク制限（Lv.1 初期ブキ 12 種 → Lv.2〜28 通常・派生ブキ → Lv.30 レプリカ → Lv.35〜50 クマサン印、ランクアップ時の新ブキ解放通知付き）**、ウデマエ（`C-`〜`S+50`・ウデマエポイント制・`C+`/`B+`/`A+`/`S` での3勝先取 **昇格戦**）、試合ごとの **金/銀表彰メダルボーナス**、ウデマエ基準の自動チームバランス、タブリストのウデマエバッジ表示、ランキング TOP 10 GUI（`/splatoon top` / `/splatoon rank`）を搭載
- **装備 3 セット保存**: 武器 + ギア（アタマ / フク / クツ、本家参考の 26 能力）を 3 セットまで保存し、ワンクリックで切替（旧 12 武器 ID からの自動移行に対応）
- **リアルタイム戦況マップ＆スーパージャンプ（Java / Bedrock 両対応）**: 試合中ホットバー 4 番に配布される「戦況マップ（`FILLED_MAP`）」で塗り状況・味方・ジャンプビーコン・マーク中の敵・着地マーカーをリアルタイム確認。マップをクリック（または `/splatoon jump`）すると Java は Dialog API、Bedrock は Cumulus フォームでジャンプ先選択 UI が開き、**生存中の味方・ジャンプビーコン・自陣リスポーン**へ放物線スーパージャンプ可能（`スパ短` / `ステジャン` / `受け身術` ギア完全連動）
- 塗りで溜まるスペシャル（F キー / 3 番スロット / 自動発動）、サブウェポン（スニーク + クリック / 2 番スロット）
- 塗装率・残り時間・インク残量・K/D・チャージ・スペシャルゲージの HUD
- リスポーン、無敵時間、敵インク上のダメージ・移動速度変化
- 試合前のインベントリ・ゲームモード・位置・体力などを保存し、試合後に完全復元
- 日本語のメッセージ / コマンド / README

---

## 動作環境

| 項目 | 内容 |
| --- | --- |
| サーバー | Paper 26.1.2（`api-version: '26.1.2'`） |
| Java | 25 |
| ビルド | Maven 3.9+ |
| 必須 | **WorldGuard**（+ その依存の WorldEdit） |
| 任意 | Citizens（NPC 設置）、GeyserMC + Floodgate（Bedrock プレイヤー対応） |

> Paper 26.3 以降でも `api-version` が許容される範囲で動作しますが、本プラグインは 26.1.2 で検証しています。

---

## ビルドと導入

```bash
mvn -q package
```

`target/Splatoon-1.0.0.jar` をサーバーの `plugins/` にコピーしてサーバーを起動してください。

```text
plugins/
  Splatoon-1.0.0.jar
  WorldGuard.jar
  WorldEdit.jar
```

- **WorldGuard は必須**です（`plugin.yml` の `depend: [WorldGuard]`）。WorldGuard が無いとプラグインは有効化されません。
- WorldGuard は WorldEdit に依存するため、両方を入れてください。
- 本 README は WorldGuard **7.0.18** / WorldEdit **7.4.6**（Minecraft 26.1.x 対応）で検証しています。26.3 系では WorldGuard 7.0.21 以降を使ってください。

初回起動時に `plugins/Splatoon/config.yml` が生成されます。
ステージを 1 つも選択していない場合のみ、`splatoon_arena` ワールドが自動作成され、組み込みアリーナが **Y=100** に建築されます（すぐ遊びたいとき用のフォールバック）。

### Citizens（NPC）と一緒に使う場合

```text
plugins/
  Splatoon-1.0.0.jar
  WorldGuard.jar
  WorldEdit.jar
  Citizens.jar
```

- Citizens は**任意**です。無くてもプラグインは動作し、`/splatoon npc` だけが無効になります。
- 本 README は Citizens **2.0.44-SNAPSHOT (build 4276)** で検証しています。
- NPC は右クリックで「参加 / 装備メニュー / 退出」を実行します。

### GeyserMC / Floodgate と一緒に使う場合

```text
plugins/
  Splatoon-1.0.0.jar
  WorldGuard.jar
  WorldEdit.jar
  Geyser-Spigot.jar
  floodgate.jar
```

- Geyser の Bedrock 用ポート（既定 `19132/UDP`）を開放してください。
- 本プラグインは `loadbefore: [Geyser-Spigot]` で Geyser より先に起動し、初回起動時から自動的に以下を `plugins/Geyser-Spigot/` へ同期配備します。
  - `plugins/Geyser-Spigot/custom_mappings/splatoon_weapons.json`（Geyser v2 形式・全 214 アイテム）
  - `plugins/Geyser-Spigot/packs/Splatoon-Bedrock-Pack.zip`（全 214 種の Bedrock 3D ジオメトリ / Attachables / 3D レンダリングアイコン）
- Geyser の `config.yml` で `enable-custom-content: true`（既定 true）になっていることを確認してください。
- Floodgate を入れると、Bedrock プレイヤーは Java 版と同じように参加できます（Floodgate が無くても Geyser API で自動検出します）。
- `/splatoon pack info` で Geyser 連携・API 検出・Java パック配信状態を確認できます。`/splatoon pack sync` で手動再同期も可能です。

---

## ステージ登録（WorldGuard）

既存の建築をそのままターフウォーのステージにできます。Schematic の用意は不要です。

### 手順

1. **WorldEdit で範囲を選択**します（`//wand` で木の斧を持ち、左下と右上をクリック）。
2. **WorldGuard リージョンを作成**します。

   ```text
   /rg define my_stage
   ```

   リージョンは**ステージ全体（床と、その上数ブロック）を囲む**ように作ってください。
   範囲が広すぎると走査に時間がかかるため、`stages.max-scan-blocks`（既定 200 万ブロック）を超えると読み込みを中止します。

3. **プラグインにステージを登録**します（プレイヤーがそのワールドで実行）。

   ```text
   /splatoon stage create my_stage my_stage
   ```

   2 つ目の引数を省略すると、ステージ名と同じ名前のリージョンを使います。

   ```text
   /splatoon stage create my_stage
   ```

4. **スポーンを設定**します（任意）。未設定の場合はリージョンの両端から自動配置されます。
   実際に立ってから、チームごとに追加してください（最大 4 箇所まで推奨）。

   ```text
   /splatoon stage spawn my_stage orange
   /splatoon stage spawn my_stage blue
   ```

   - `/splatoon stage spawn my_stage orange list` … 設定済みスポーンの一覧
   - `/splatoon stage spawn my_stage orange clear` … 削除（次回読み込み時に自動配置へ）
   - 1 チームに複数設定した場合、参加者は順番に各スポーンへ割り当てられます。
   - スポーンはリージョンの内側で設定してください。外側だとエラーになります。

5. **ステージを選択**して読み込みます。

   ```text
   /splatoon stage select my_stage
   ```

   最初に登録したステージは、他に選択中ステージが無ければ自動で選択されます。

6. **確認**します。

   ```text
   /splatoon stage info
   /splatoon stage list
   ```

### 床の自動走査

- リージョン内の全 Y 層について、**上に空気がある露出した固体ブロック**（バリアブロック・ライトブロック・ストラクチャーボイド・岩盤および「塗れない」設定ブロックを除く）をすべて塗装可能ブロックとして自動登録します。
- 床だけでなく、立体構造・段差・障害物の上面もデフォルトで塗れます。「塗れない」ブロックだけ専用ワンド（`/splatoon wand unpaintable`）で除外してください。
- `stages.paintable-materials` が空なら、露出した固体ブロックすべてが対象です。
  特定のブロックだけにしたい場合は、次のように指定します。

  ```yaml
  stages:
    paintable-materials:
      - GRASS_BLOCK
      - STONE
      - WHITE_CONCRETE
  ```

- 床の Y 座標は、最も多い表面の高さから自動検出します。固定したい場合は `stages.yml` の `floor-y` を編集してください。
- リージョン内のブロックは**試合中も破壊・設置されません**（塗装のみ）。試合終了時・プラグイン停止時に元のブロックへ復元されます。

### ステージ管理コマンド

| コマンド | 説明 |
| --- | --- |
| `/splatoon stage create <名前> [リージョン名]` | 現在のワールドの WorldGuard リージョンを登録 |
| `/splatoon stage spawn <名前> <orange\|blue\|alpha\|bravo> [add\|set <1-4>\|remove <1-4>\|tp <1-4>\|clear\|list\|color <色>]` | 最大 4\|4 のチームスポーン管理（スロット 1〜4 指定・確認・チーム固定色設定） |
| `/splatoon stage color <名前> [default\|random\|<パレットID>\|<色1> <色2>]` | ステージごとの固定インクカラーを設定（全 12 色・15 公式ペア・カスタム 2 色対応） |
| `/splatoon stage landing <名前> <radius <数値>\|height <数値>\|<orange\|blue> [add\|clear\|list]>` | スポナー着地指定の半径・待機高度・固定着地候補を設定 |
| `/splatoon stage select <名前>` | ステージを選択して読み込む |
| `/splatoon stage unselect` | 選択を解除して組み込みアリーナへ戻す |
| `/splatoon stage list` | 登録ステージ一覧 |
| `/splatoon stage info [名前]` | 範囲・床・スポーン・塗装可能数・スナップショットを表示 |
| `/splatoon stage save [名前]` | 現在のブロック配置をリセット用スナップショットとして保存 |
| `/splatoon stage reset [名前]` | 保存したスナップショットへ戻す（未保存ならインクのみ消去） |
| `/splatoon stage next` | 次の登録ステージへ手動ローテーション |
| `/splatoon stage remove <名前>` | 登録とスナップショットを削除（WorldGuard リージョン自体は残ります） |
| `/splatoon stage reload` | `stages.yml` を読み直して再読み込み |

- 登録内容は `plugins/Splatoon/stages.yml` に保存されます。
- 試合中はステージの選択・削除・スポーン変更はできません。先に `/splatoon stop` してください。
- ステージを切り替えると、前のステージのインクは自動で元のブロックに戻ります。
- ステージモードでは、そのワールドのゲームルールや既存ブロックを変更しません（塗装と復元のみ）。

#### ステージの保存とリセット

- ステージを初めて読み込むとき（`stages.snapshot-on-load: true`）、リージョン内の全ブロックが `plugins/Splatoon/snapshots/<ステージ名>.snap.gz` に自動保存されます。
- 試合が終了するたびに、選択中ステージは自動でスナップショットへ戻ります。手動で戻す場合は `/splatoon stage reset` を使います。
- ステージを建築し直したときは、**試合前**に `/splatoon stage save` を実行して基準状態を更新してください。
- 複数ステージを登録し `stages.rotate: true` にすると、試合終了ごとに次のステージへ自動で切り替わります（登録順の循環）。1 ステージのみの場合はリセットのみ行います。
- 保存できるブロック数は `stages.snapshot-max-blocks`（既定 150 万）までです。超える場合は範囲を狭めてください。
- スナップショットにはブロックの種類と向きのみ保存されます。チェストの中身や看板の文字などブロックエンティティの内容は復元されません。

`plugins/Splatoon/stages.yml` の形式は次のとおりです（手で編集して `/splatoon stage reload` でも反映できます）。

```yaml
selected: my_stage
stages:
  my_stage:
    world: world
    region: my_stage
    floor-y: 64            # 省略すると表面から自動検出
    spawns:
      orange:
        - "0.5,65.0,0.5,0.0,0.0"    # x,y,z,yaw,pitch
      blue:
        - "20.5,65.0,20.5,180.0,0.0"
```

### NPC 設置（Citizens）

Citizens が入っている場合、ハブに NPC を置けます。管理者が NPC を置きたい場所に立って実行します。

```text
/splatoon npc create join           # ターフウォー参加 NPC
/splatoon npc create loadout        # 装備メニュー NPC
/splatoon npc create leave          # 退出 NPC
/splatoon npc create weapon_shop    # ブキ屋（ブキチケット購入）NPC
/splatoon npc create head_shop      # アタマ屋（コイン購入）NPC
/splatoon npc create clothing_shop  # フク屋（コイン購入）NPC
/splatoon npc create shoes_shop     # クツ屋（コイン購入）NPC
/splatoon npc create join &a受付    # 表示名を指定
/splatoon npc list                  # 登録 NPC 一覧
/splatoon npc remove                # 5 ブロック以内の NPC を削除
```

- NPC は右クリックで動作します。試合中は利用できません。
- NPC の登録情報は `plugins/Splatoon/npcs.yml` に保存され、Citizens 側の NPC データと紐づきます。
- Citizens を後から導入した場合はサーバーを再起動してください。

---

## 遊び方

1. `/splatoon menu`（一般用パネル）または `/splatoon loadout` で武器・サブ・スペシャル・ギア・3 セットを確認する
2. `/splatoon join`（または参加用コンパスを右クリック）で参加待機に入る
3. 最低人数に達するとカウントダウンが始まり、試合が開始
4. 制限時間内に床を塗る
5. 終了後、結果が表示されて自動的にハブへ戻る（ステージは自動リセット / ローテーション）

### 操作

| 操作 | 動作 |
| --- | --- |
| 右クリック（長押し対応） / 左クリック | 選択中のメインウェポンで攻撃（Java 版では発射・チャージ・振り・傘開閉の 3D アニメーション再生） |
| スニーク + クリック または **2 番スロット**でクリック | ブキ固定のサブウェポンを発動 |
| 持ち替えキー（F） または **3 番スロット**でクリック | ブキ固定のスペシャルを発動（ゲージ満タン時） |
| **4 番スロット「戦況マップ」**をクリック（または `/splatoon jump`） | 戦況マップから **生存中の味方 / ジャンプビーコン / 自陣リスポーン** へ放物線スーパージャンプ |
| 自分のインクの上 | 移動速度アップ、インク回復量アップ |
| 敵のインクの上 | 移動速度ダウン、継続ダメージ |

- 試合中はホットバーに **1 番: メインウェポン / 2 番: サブウェポン / 3 番: スペシャルウェポン / 4 番: 戦況マップ（スーパージャンプ）** が配られます。Bedrock（スマホ・Switch 等）でもスロット切替＋タップだけでサブ・スペシャル・味方ジャンプを直感的に使えます。
- 武器ごとの挙動は異なります。チャージャー / ストリンガーはクリックでチャージ開始 → 完了後に自動発射、スピナー / リールガンはバースト連射、ローラー / フデ / ワイパーは前方を近接塗り攻撃、ブラスター / スロッシャーは弾を投げます。
- Bedrock（Geyser）では攻撃ボタンが左クリックとして扱われるため、そのまま攻撃できます。
- インクは時間経過で回復します。自分のインクの上ではさらに速く回復します。
- やられた場合は即座にチームのスポーンへリスポーンします（短時間の無敵付き）。
- 試合中はブロック破壊・設置、アイテムドロップ、インベントリ操作などは無効化されます。
- 試合中は装備を変更できません。ハブ（待機中）で変更してください。

### 武器一覧（全 181 種）

スプラトゥーン3 の全メインブキ **181 種**（バンカラコレクション 30 種・ヒーロー / オーダー / オクタレプリカ・クマサン印 8 種を含む）を 12 カテゴリで収録しています。すべてのブキに専用の 3D モデルと公式準拠のサブ / スペシャルが割り当てられています。

| カテゴリ | 収録数 | 代表ブキ・特徴 |
| --- | --- | --- |
| シューター | 39 | わかばシューター、スプラシューター（コラボ/煌）、.52ガロン、N-ZAP85/89、プライムシューター、L3/H3リールガン、ボトルガイザー 等 |
| ローラー | 14 | カーボンローラー（デコ/ANGL）、スプラローラー、ダイナモローラー（テスラ/冥）、ヴァリアブルローラー、ワイドローラー 等 |
| チャージャー | 19 | スクイックリンα/β、スプラチャージャー / スプラスコープ、リッター4K / 4Kスコープ、14式竹筒銃、ソイチューバー、R-PEN/5H・5B 等 |
| スロッシャー | 15 | バケットスロッシャー、ヒッセン（ヒュー/ASH）、スクリュースロッシャー、オーバーフロッシャー、エクスプロッシャー、モップリン 等 |
| スピナー | 15 | スプラスピナー（コラボ/PYTN）、バレルスピナー、ハイドラント（カスタム/圧）、クーゲルシュライバー、ノーチラス47/79、イグザミナー 等 |
| マニューバー | 16 | スパッタリー（ヒュー/OWL）、スプラマニューバー（コラボ/耀）、ケルビン525、デュアルスイーパー、クアッドホッパー、ガエンFF 等 |
| シェルター | 11 | パラシェルター、キャンピングシェルター（ソレーラ/CREM）、スパイガジェット（ソレーラ/繚）、24式張替傘・甲/乙 等 |
| ブラスター | 17 | ノヴァブラスター、ホットブラスター（カスタム/艶）、ロングブラスター、クラッシュブラスター、ラピッドブラスター、Rブラスターエリート、S-BLAST92/91 等 |
| フデ | 9 | パブロ（ヒュー）、ホクサイ（ヒュー/彗）、フィンセント（ヒュー/BRNZ）、オーダーブラシ レプリカ |
| ストリンガー | 9 | トライストリンガー（コラボ/燈）、LACT-450（デコ/MILK）、フルイドV（カスタム）、オーダーストリンガー レプリカ |
| ワイパー | 9 | ドライブワイパー（デコ/RUST）、ジムワイパー（ヒュー/封）、デンタルワイパーミント / スミ、オーダーワイパー レプリカ |
| クマサン印 | 8 | クマサン印のブラスター / シェルター / チャージャー / マニューバー / ローラー / スロッシャー / ワイパー / ストリンガー |

- `/splatoon weapon` でカテゴリ選択 GUI、`/splatoon weapon <武器ID>`（タブ補完対応）で直接装備変更ができます。
- `スプラシューター`（`splattershot`）の数値は `config.yml` の `weapons.shooter` で調整できます。
- 旧 12 武器 ID（`ink_shooter` 等）が `loadouts.yml` に残っている場合は、対応する本家ブキへ自動移行されます。

### ギア一覧

本家スプラトゥーンのギアパワーを参考にした **26 種類** です。装備メニューで **アタマ / フク / クツ** の 3 スロットを選べます。同じ能力を複数装備すると効果が重複します。

**インク**

| ギア能力 | 効果 |
| --- | --- |
| インクセーブ（メイン） | メイン武器のインク消費 -15% |
| インクセーブ（サブ） | ボムのインク消費 -15% |
| インク回復アップ | インクの回復速度 +25% |

**移動**

| ギア能力 | 効果 |
| --- | --- |
| ヒト移動速度アップ | ヒト状態の移動速度 +8% |
| イカ速アップ | スニーク中の移動速度アップ |
| イカニンジャ | スニーク中は敵インクの鈍足を受けない |
| アクション強化 | 射撃のブレ -30% |
| 受け身術 | スーパージャンプ着地＆復活時に足元を塗り高速回避 |

**防御・復活**

| ギア能力 | 効果 |
| --- | --- |
| サブ抵抗アップ | ボムのダメージ -30% |
| インク抵抗アップ | 敵インクの鈍足・ダメージ -50% |
| 復活時間短縮 | 復活後の無敵時間 +30 ticks |
| スーパージャンプ時間短縮 | スーパージャンプの溜め・飛行時間を短縮 |
| ステルスジャンプ | 遠距離の敵からスーパージャンプ着地マーカーを隠す |

**スペシャル**

| ギア能力 | 効果 |
| --- | --- |
| スペシャル増加量アップ | スペシャルゲージの溜まり +25% |
| スペシャル減少量ダウン | やられた時にゲージを温存 |
| スペシャル性能アップ | スペシャルの塗り範囲・ダメージアップ |
| 復活ペナルティアップ | 倒した相手のスペシャルゲージを減らす |
| オブジェクト破壊 | ボムがシールドを無視し威力 +15% |

**状況・その他**

| ギア能力 | 効果 |
| --- | --- |
| カムバック | 復活後 20 秒間 インク・移動強化 |
| ラストスパート | 残り30秒 or 劣勢時にインク強化 |
| テンション | 劣勢時にスペシャル・インク回復アップ |
| スタートダッシュ | 開始30秒間 移動・インク・SP強化 |
| ゴースト | やられた相手を 8 秒間発光させる |
| サーマルインク | ダメージを与えた相手を 5 秒間発光 |
| サブ性能アップ | ボムの威力・塗り +20% |
| ギアパワー2倍 | 他のギア能力の効果を2倍 |

- 初期装備は アタマ=インクセーブ（メイン） / フク=インク回復アップ / クツ=ヒト移動速度アップ です。
- 装備は **3 セット**まで保存できます。装備メニュー下部のセット 1 / 2 / 3 をクリックすると、武器とギアをまとめて切り替えられます。
- 選択内容は `plugins/Splatoon/loadouts.yml` の `players.<UUID>.sets.<0|1|2>` に保存され、次回参加時も引き継がれます。
- 装備中のギアは試合中の防具（チームカラーの革防具）の名前と説明に表示されます。
- 本家に無いシステム（スーパージャンプ・オブジェクト）は、このミニゲーム向けに近い効果へ置き換えています（上表の説明どおり）。

### サブウェポン / スペシャル

サブウェポンとスペシャルは**ブキごとに固定**です。装備メニューや武器の説明に組み合わせが表示されます。

**サブウェポン 全 14 種（スニーク + クリック / 2 番スロット）**

| サブ | 特徴 |
| --- | --- |
| スプラッシュボム / キューバンボム / クイックボム | 標準 / 大爆風 / 軽量連投の 3 種ボム |
| カーリングボム / ロボットボム | 床を塗りながら滑走 / 敵を自動追尾 |
| タンサンボム / トーピード | 3 連続ホップ爆発 / 追尾＋飛沫拡散 |
| トラップ / スプリンクラー | 足元設置の地雷＋マーキング / 継続塗り装置 |
| スプラッシュシールド / ジャンプビーコン | 味方防御バリア展開 / 戦況マップから味方がスーパージャンプ可能＋周囲回復 |
| ポイントセンサー / ポイズンミスト / ラインマーカー | 広範囲発光マーキング / 減速＆インク減少霧 / 即着弾レーザー |

**スペシャル 全 19 種（F キー / 3 番スロット / 満タン後 5 秒で自動発動）**

- ウルトラショット / グレートバリア / ショクワンダー / マルチミサイル / アメフラシ / ナイスダマ / ホップソナー / キューインキ / メガホンレーザー5.1ch / ジェットパック / ウルトラハンコ / カニタンク / サメライド / トリプルトルネード / エナジースタンド / デコイチラシ / スミナガシート / ウルトラチャクチ / テイオウイカ

- 塗り（新しく塗ったブロック）と敵の撃破でスペシャルゲージが溜まります。満タンになるとアクションバーに `SP!` と表示されます。
- やられるとゲージの一部を失います。スペシャル減少量ダウン / 復活ペナルティアップが影響します。
- サブのインク消費・クールダウン・威力・塗り範囲は種類ごとに異なります。サブ性能アップ / インクセーブが影響します。

---

## コマンド

| コマンド | 説明 | 権限 |
| --- | --- | --- |
| `/splatoon join` | 参加待機に入る | `splatoon.play` |
| `/splatoon leave` | 待機 / 試合から退出する | `splatoon.play` |
| `/splatoon status` | 試合・待機状況を表示 | `splatoon.play` |
| `/splatoon item` | 参加用コンパスと装備メニューを取得 | `splatoon.play` |
| `/splatoon menu [dialog\|chest]` | 本家スプラトゥーン3風 Xメニュー（マップ / ステージ情報 / プレイヤー情報 / オプション）を開く | `splatoon.play` |
| `/splatoon customize` / `/splatoon loadout` | 本家風カスタマイズ画面（所持ブキ・アタマ・フク・クツ・マイコーデ 3 セット）を開く | `splatoon.play` |
| `/splatoon match` | 本家風ロビーマッチ選択画面（レギュラー / バンカラ / プライベートマッチ）を開く | `splatoon.play` |
| `/splatoon friend [add\|accept\|deny\|remove\|list]` | フレンド一覧・申請承認・合流 GUI を開く（引数指定でコマンド操作も可） | `splatoon.play` |
| `/splatoon private [create\|join\|invite\|team\|stage\|color\|pass\|start\|leave\|list]` | プライベートマッチ部屋の作成・招待・ステージ/色/チーム設定・試合開始 | `splatoon.play` |
| `/splatoon ui [メニューID]` | `plugins/Splatoon/ui/custom_menus.json` の共通 JSON メニューを開く（省略時は一覧表示） | `splatoon.play` |
| `/splatoon loadout` | 装備メニュー（武器・ギア・3 セット）を開く | `splatoon.play` |
| `/splatoon weapon [search\|武器ID]` | 武器検索・カテゴリ選択 UI を開く / ID 指定で直接装備 | `splatoon.play` |
| `/splatoon gear` | ギア・3 セット設定 UI を開く（`loadout` と同じ） | `splatoon.play` |
| `/splatoon pack [apply\|info\|sync]` | Java 3D モデルパック適用 / パック＆Geyser 連携状態確認 / Geyser 手動同期（`sync` は管理者） | `splatoon.play` / `splatoon.admin` |
| `/splatoon rank [プレイヤー]` | 自分・指定プレイヤーのランク / ウデマエ / 昇格戦 / 戦績を表示 | `splatoon.play` |
| `/splatoon top [udemae\|rank\|wins\|paint]` | サーバーランキング TOP 10 を表示（別名 `/splatoon ranking`） | `splatoon.play` |
| `/splatoon jump` | 試合中に戦況マップから味方・ビーコン・自陣へスーパージャンプ | `splatoon.play` |
| `/splatoon rank set\|setlevel\|addpoint\|addexp\|reset ...` | プレイヤーのウデマエ・ランク Lv 設定・ポイント/経験値付与・戦績リセット | `splatoon.admin` |
| `/splatoon help` | ヘルプ | - |
| `/splatoon admin [chest]` | 管理者メニュー（試合操作・ステージ管理・設定スライダー / `chest` で従来チェスト GUI） | `splatoon.admin` |
| `/splatoon start` | 待機者で試合を強制開始（1 人でも可） | `splatoon.admin` |
| `/splatoon stop` | 進行中の試合を終了 | `splatoon.admin` |
| `/splatoon reload` | 設定を再読み込みし、アリーナ / ステージを再読み込み | `splatoon.admin` |
| `/splatoon setlobby` | 現在地を試合後の戻り先に設定 | `splatoon.admin` |
| `/splatoon arena rebuild` | アリーナ（または選択中ステージ）を再読み込み | `splatoon.admin` |
| `/splatoon arena tp` | アリーナ（オレンジスポーン）へ移動 | `splatoon.admin` |
| `/splatoon arena info` | アリーナ・ステージ・連携状況を表示 | `splatoon.admin` |
| `/splatoon stage ...` | ステージの登録・選択・スポーン設定 | `splatoon.admin` |
| `/splatoon wand [on\|off\|paintable\|unpaintable\|view\|list\|only-selected\|clear]` | 塗れる/塗れないブロック指定用ワンド ON/OFF・モード切替・パーティクル可視化・一覧確認 | `splatoon.admin` |
| `/splatoon plaza <set [リージョン]\|clear\|on\|off\|info>` | イカになれる広場（WorldGuard リージョン）の設定・解除・ON/OFF・確認 | `splatoon.admin` (`info` は全員) |
| `/splatoon lobby <set [リージョン]\|setspawn\|wand\|reset\|test\|on\|off\|clear\|info>` | WorldGuard ロビー設定・ロビー専用塗りワンド（`/splatoon lobbywand`）・ロビー内試し打ち・インク復元 | `splatoon.admin` (`test`/`info` は全員) |
| `/splatoon grate <wand [on\|off]\|particle [on\|off]\|list\|clear>` | 鉄格子・柵のすり抜け禁止ワンド ON/OFF（右適用・左解除）＆パーティクル表示 ON/OFF | `splatoon.admin` |
| `/splatoon npc ...` | Citizens NPC の作成・削除・一覧 | `splatoon.admin` |

エイリアス: `/spl`、`/turf`

権限:

- `splatoon.play`（デフォルト: 全員）
- `splatoon.admin`（デフォルト: OP）
- `splatoon.unlockall`（デフォルト: なし。付与すると必要ランク制限を無視して全ブキ装備可能）

---

## 設定 (`config.yml`)

```yaml
arena:
  world: splatoon_arena      # アリーナのワールド。無ければフラット（虚空）で自動作成
  center-x: 0
  center-z: 0
  floor-y: 100               # 床の高さ
  radius: 20                 # 20 → 41x41 の床
  build-on-startup: true     # 起動時に自動建築
  configure-world: true      # 組み込みアリーナのワールド設定を変更（ステージでは無視。ハブワールドでは false 推奨）
  clear-height: 8            # 建築時に床から上を空気で消す高さ

game:
  team-size: 4               # 1 チームの最大人数（4 → 最大 4v4、1〜4 で設定可能）
  min-players: 2             # 試合開始に必要な人数
  max-players: 8             # 1 試合の最大人数（team-size * 2 が上限）
  queue-countdown-seconds: 20
  pre-game-countdown-seconds: 3
  duration-seconds: 120
  results-seconds: 10       # 結果画面を表示する秒数
  spawn-protection-ticks: 20 # リスポーン後の無敵時間
  broadcast-results: true

ink:
  max: 100
  shot-cost: 2.5
  bomb-cost: 45
  regen-per-second: 7.0
  regen-in-own-ink-per-second: 22.0
  enemy-ink-damage-per-second: 2.0

weapons:
  shooter:
    damage: 4.0
    range: 22.0
    paint-radius: 1.9
    cooldown-ms: 260
    knockback: 0.25
    allow-left-click: true   # 左クリック（Bedrock の攻撃ボタン）でも射撃する
  bomb:
    damage: 8.0
    radius: 4.0
    paint-radius: 3.6
    cooldown-ms: 7000

stages:
  load-on-startup: true      # 起動時に選択中ステージを読み込む
  auto-select-first: false   # 選択中ステージが無いとき最初のステージを自動選択
  rotate: true               # 試合終了ごとに次の登録ステージへ自動ローテーション
  snapshot-on-load: true     # 初回読み込み時にリセット用スナップショットを自動保存
  max-scan-blocks: 2000000   # 読み込み時に走査するリージョン体積の上限
  snapshot-max-blocks: 1500000 # スナップショット保存・復元を許可する体積の上限
  paintable-materials: []    # 塗装可能ブロック。空なら露出した固体ブロックすべて

hub:
  give-join-item: true       # サーバー参加時に参加用コンパスを配る
  give-loadout-item: true    # サーバー参加時に装備メニューアイテムを配る
  lobby: ""                  # 試合後の戻り先 "world,x,y,z,yaw,pitch"。空欄なら参加前の場所

integrations:
  floodgate:
    fallback-prefix: "."     # Floodgate API が使えない場合に名前から取り除くプレフィックス

resource-pack:
  enabled: true              # Java プレイヤー参加時に 3D パックを自動送信（Bedrock は自動スキップ）
  url: ""                    # GitHub Releases / raw.githubusercontent.com 等の外部 URL（空欄なら内蔵 HTTP サーバー）
  sha1: ""                   # 外部 URL 使用時の SHA-1（空欄なら auto-fetch-sha1 で自動取得）
  auto-fetch-sha1: true      # 起動・URL変更時に外部 URL から SHA-1 を自動取得
  bedrock-url: ""            # Bedrock パックも GitHub 等の外部 URL から取得する場合に指定（空欄なら JAR 同梱版）
  geyser-mappings-url: ""    # Geyser マッピング JSON も外部 URL から取得する場合に指定
  required: false
  prompt: "スプラトゥーン3 全214種 3D武器モデル＆全12色インクパックを適用しますか？"
  http-enabled: true         # url が空欄時のフォールバック用内蔵 HTTP サーバー（url 指定時は自動停止）
  http-port: 28080           # 内蔵 HTTP ポート（TCP 開放が必要）
  public-host: ""            # 公開ホスト名 / IP（空欄ならプレイヤー接続先ホストを使用）
  geyser-auto-install: true  # Geyser-Spigot へ custom_mappings と Bedrock 3D パックを自動同期
  geyser-folder: ""          # Geyser フォルダ明示指定（空欄なら plugins/Geyser-Spigot を自動検出）

rank:
  enabled: true              # ランク（Lv+EXP）＆ウデマエ（C-〜S+50・昇格戦・表彰）を有効化
  allow-solo-progress: false # 相手チーム不在の1人試合でも変動させるか
  balance-teams: true        # 3人以上の試合開始時にウデマエ基準で均等チーム分け
  win-points: 100            # 勝利時の基本ウデマエポイント
  draw-points: 20            # 引き分け時の基本ウデマエポイント
  win-exp: 300               # 勝利時の基本経験値
  lose-exp: 120              # 敗北時の基本経験値
  gold-medal-points: 15      # 金表彰 1 つあたりのウデマエポイントボーナス
  silver-medal-points: 5     # 銀表彰 1 つあたりのウデマエポイントボーナス
  promotion-series-enabled: true # C+/B+/A+/S からの昇格戦（3勝先取・3敗終了）
  allow-negative-points: true # 敗北時のマイナスポイントを許可（ウデマエ降格なし）
  weapon-rank-lock: true     # ランクに応じて高ランク武器の使用を制限 (Lv.1〜50 / splatoon.unlockall で回避可)
  show-badge-in-tab: true    # 試合中タブリストに [S+0] バッジを表示

ui:
  native-ui-default: true    # true: Java は Dialog API / Bedrock は Cumulus フォームを既定で使用（false でチェスト GUI）
  custom-hud-font: true      # true: Java 版の試合中アクションバーにカスタム Bitmap Font HUD (splatoon:hud) を使用

plaza:
  enabled: true              # 広場として設定した WorldGuard リージョン内でスニーク時にイカ化できる
  world: ""                  # 広場ワールド名 (/splatoon plaza set で自動設定)
  region: ""                 # 広場 WorldGuard リージョン名 (/splatoon plaza set [リージョン名])
  swim-speed-amplifier: 2    # イカ状態の移動速度ボーナス (2 = スピードIII)
  jump-boost-amplifier: 1    # イカ状態のジャンプ力ボーナス (1 = 跳躍II)
  squid-scale: 0.50          # イカ状態のプレイヤー縮小率 (0.35〜1.0)
```

### クロスプラットフォーム UI・共通 JSON メニュー・カスタム HUD

- **エディション自動判別 UI**: 同じ画面定義（`CrossPlatformUi`）から、Java プレイヤーには **Paper 26.1.2 Dialog API**（3D ブキプレビュー、ブキキーワード検索欄、ギア一括ドロップダウン、管理者設定スライダー＆チェックボックス）、Bedrock プレイヤーには **Floodgate Cumulus フォーム**（3D ブキアイコン付き SimpleForm / CustomForm）を自動生成して表示します。
- **共通 JSON メニュー（`plugins/Splatoon/ui/custom_menus.json`）**: 初回起動時にサンプルメニュー `hub` が自動生成されます。以下のような JSON を追加し `/splatoon reload` するだけで、Java / Bedrock 両対応のオリジナルメニューを `/splatoon ui <メニューID>` で開けます。

```json
{
  "menus": {
    "hub": {
      "title": "スプラトゥーン クイックハブ",
      "description": "Java版はDialog UI、統合版はBedrockフォームで自動表示されます",
      "columns": 2,
      "buttons": [
        { "text": "ターフウォーに参加", "tooltip": "待機列に参加します", "icon": "splattershot", "command": "splatoon join" },
        { "text": "ブキ検索・装備", "tooltip": "全181ブキから検索して装備", "icon": "splat_roller", "open": "builtin:weapon_search" },
        { "text": "管理者メニュー", "icon": "grizzco_blaster", "open": "builtin:admin", "permission": "splatoon.admin" }
      ]
    }
  }
}
```

- `open` には別の JSON メニュー ID のほか、組み込み画面（`builtin:main` / `builtin:weapon_search` / `builtin:gear` / `builtin:ranking` / `builtin:admin` / `builtin:admin_settings` / `builtin:chest`）を指定できます。
- **カスタム Bitmap Font HUD**: Java 版リソースパックに `assets/splatoon/font/hud.json` と 47 種の PNG スプライト（全 12 色インクへ自動着色されるティント対応インクタンク `U+E060..U+E06A`、オレンジ/ブルー予備タンク、スペシャルゲージ、サブ準備アイコン、ウデマエバッジ、ロゴ）を同梱しています。Bedrock プレイヤーには文字化けを防ぐため自動的にチーム RGB カラー付きの Unicode HUD へ切り替わります。

### チーム人数（1v1〜4v4）

`game.team-size` で 1 チームの最大人数を決めます。`max-players` は `team-size * 2` を超えられません。

```yaml
game:
  team-size: 4     # 最大 4v4
  min-players: 4   # 4 人揃ったらカウントダウン開始（おすすめ）
  max-players: 8
```

- 待機列は常に人数の少ないチームへ割り当てられ、両チームが `team-size` に達すると満員になります。
- 途中で退出して偏りが出た場合は、試合開始時に自動でチームを再調整します。
- `team-size` を変えた場合、アリーナのスポーン台も人数分に合わせて再建築されます（`/splatoon reload`）。

### GeyserMC / Floodgate（Bedrock 対応）

GeyserMC と Floodgate がサーバーに入っていれば、追加設定なしで Bedrock プレイヤーが参加できます。

- Floodgate API を検出すると、Bedrock プレイヤーを判別し、表示名から Floodgate のプレフィックス（既定は `.`）を除いて表示します。
- Bedrock の攻撃ボタンは左クリックとして扱われるため、射撃に使えます（`weapons.shooter.allow-left-click`）。
- `plugin.yml` に `loadbefore: [Geyser-Spigot]` と `softdepend: [Citizens, floodgate]` を設定済みです。Geyser より先に起動してマッピングと Bedrock 3D パックを自動同期するため、初回起動時からそのまま 3D モデルが反映されます。Geyser / Floodgate が無い Java 専用サーバーでもそのまま動作します。
- `/splatoon pack info` および `/splatoon arena info` で Bedrock / Geyser 連携の有効/無効を確認できます。

### ハブサーバーで使う場合

ハブワールド内の既存建築を WorldGuard リージョンで囲み、ステージとして登録するのがおすすめです。
ステージモードではリージョン内のブロックを建築・消去せず、塗装と復元だけを行います。

```yaml
hub:
  lobby: "world,0.5,65,0.5,0,0"
```

```text
/rg define my_stage
/splatoon stage create my_stage my_stage
/splatoon stage spawn my_stage orange
/splatoon stage spawn my_stage blue
/splatoon stage select my_stage
```

- ステージモードでは、ワールドのゲームルール（即時リスポーン・Mob 湧き禁止・時刻固定など）を変更しません。ステージのあるワールドの設定はそのまま使われます。
- 組み込みアリーナをハブワールドに作る場合は `arena.configure-world: false` を推奨します。`true` だと即時リスポーン・Mob 湧き禁止・時刻固定などが**ワールド全体**に適用されます。
- ステージのリージョンは、床とその上数ブロックだけを囲むように作成してください。範囲が広いと走査に時間がかかります。
- `hub.lobby` を設定しない場合、試合開始時の位置へ戻ります。
- `configure-world: false` の場合、即時リスポーンは無効のため通常の死亡画面を挟みます（リスポーン位置はプラグインが制御します）。

組み込みアリーナをハブワールド内に作ることもできますが、建築時に範囲を空気で消去するため、何もない場所を指定してください。

```yaml
arena:
  world: world
  center-x: 500
  center-z: 500
  floor-y: 100
  configure-world: false
```

---

## 仕組み

- **ステージ**: WorldGuard リージョンを登録すると、リージョン内の各列で「上に空気がある固体ブロック」を上から探し、塗装可能ブロックとして記録します。リージョン自体は建築・消去しません。初回読み込み時にブロック構成をスナップショット（`snapshots/<名前>.snap.gz`、パレット + gzip）へ保存し、試合終了時・手動リセット時に復元します。
- **ローテーション**: ステージを複数登録し `stages.rotate: true` の場合、試合終了時に現在のステージをスナップショットへ戻してから、登録順で次のステージを選択・再読み込みします。1 ステージのみならリセットのみです。
- **GUI**: `/splatoon menu` は一般プレイヤー向け（参加 / 退出 / 装備 / ステータス / ルール）、`/splatoon admin` は管理者向け（試合開始・停止、ステージ一覧 / 選択 / 保存 / リセット / 削除、ローテーション ON/OFF、NPC、リロード）です。
- **アリーナ**: ステージ未選択時のみ、起動時（または `/splatoon join` 時）に石畳風の床・外周の壁・スポーン台・中央/サイドの足場・低いカバー・柱をプログラムで建築します（フォールバック）。
- **スポーン & スポナー着地位置指定（最大 4|4・スプラトゥーン3風）**: ステージごとに各チーム最大 **4 箇所（スロット 1〜4）** のスポーン地点を設定できます（未設定チームのみ自動配置）。試合開始時・リスポーン時（`game.spawn-landing.*`）にスポーン上空から地面へ照準を合わせて着地位置を指定し、クリック（または制限時間終了）で放物線降下＆着地インク飛沫で出撃できます。選択中に 4 番「戦況マップ」をクリックして味方へ直接スーパージャンプすることも可能です。ステージ単位の着地半径・待機高度・固定着地候補も `/splatoon stage landing` で調整でき、ステージごとの固定インクカラーも `/splatoon stage color` または `/splatoon stage spawn <ステージ> <チーム> color <色>` で設定できます。
- **塗装・本家全 12 色インク（全 15 ペア・試合中限定インクパック）**: 射撃・ボムの着弾地点を中心に、半径内の塗装可能ブロックを試合ごとのインクカラーへ置き換えます。スプラトゥーン3 本家の**全 12 色＆全 15 公式ペア**に対応し、既定（`ink.palette: "random"`）で毎試合ランダム抽選、`/splatoon color` や `/splatoon stage color` で固定もできます。通常のハブ・街建築のブロックがインク色に変わらないよう、**常時適用の基本パック（`Splatoon-Java-Pack.zip` / `Splatoon-Bedrock-Pack.zip`）にはバニラブロック上書きを含めず**、Java 版では試合開始時に約 35 KB の**試合中限定インクパック（`Splatoon-Java-Ink-Pack.zip`）を `addResourcePack` で自動適用し、試合終了・退出時に `removeResourcePack` で即座に解除**します。Bedrock 版でもハーフ・階段は形状と当たり判定を維持したまま自然な同系色ブロック（竹・桜・真紅・歪んだ木・マングローブ・プリズマリン等）で塗装されます。塗装済みブロックは試合終了時・ステージ切替時・プラグイン停止時にすべて元へ復元されます。
- **NPC**: Citizens が導入されている場合、`/splatoon npc create` で参加 / 装備 / 退出 NPC を設置できます。NPC の ID と動作は `npcs.yml` に保存されます。
- **射撃**: 武器ごとに方式が異なります。シューター系・チャージャー・スピナー・マニューバー・シェルターはレイトレースでブロック/敵を判定し、ブラスター・バケツはタグ付き雪玉を飛ばして着弾範囲を爆発・塗装、ローラー・フデ・ワイパーは前方の直線範囲を塗って近接ダメージを与えます。Java 版は右/左クリック、Bedrock 版は攻撃ボタン（左クリック扱い）で攻撃できます。
- **チャージ / 連射**: チャージャー・ストリンガーはクリックでチャージを開始し、完了時に自動発射します。スピナーはクリックで設定回数を連射します。アクションバーにチャージ率・連射状態を表示します。
- **装備・ショップ・カタログレベル**: 本家スプラトゥーン3 全 **870 装備**（アタマ 266 / フク 357 / クツ 247）を公式テクスチャ（32×32）・公式価格・ブランド・メインギア・初期 `?` サブ枠付きで収録。コインで購入した所持ギアのみ着替え可能で、試合報酬のギア EXP で `?` スロットが解放されます。カタログ限定ギア 164 種は本家準拠の**カタログレベル（1 Lv = 9,500 pt / 1日1勝ボーナス +7,500 pt・JST 09:00 リセット）**到達後に購入解放されます。ヒーロー装備（16 種）・クマサン印ブキ（8 種）・ヒーローシューター レプリカはショップ非売品です。管理者コマンド `/splatoon eco setcatalog|addcatalogexp` にも対応します。
- **サブ / スペシャル**: サブ（全 14 種）・スペシャル（全 19 種）は公式準拠でブキごとに固定です。試合中はホットバー 1 番にメイン、2 番にサブ、3 番にスペシャルの 3D モデルアイテムが配られ、F キー・スニーク併用だけでなくスロット切替でも発動できます。
- **HUD**: ボスバー（残り時間・塗装率）、サイドバー（残り時間・両チームの塗装率・操作説明）、アクションバー（インク残量・スペシャルゲージ・サブクールダウン・K/D・チャージ状態）。
- **3D モデル & GeyserMC / Bedrock**: Paper 26.1.2 の `item_model` コンポーネント（`minecraft:splatoon_weapons/<id>`）を全 214 アイテムへ適用。Java 版は内蔵 HTTP サーバー（または外部 URL）で 3D パックを自動送信し、Bedrock 版は Geyser v2 カスタムマッピング（`splatoon_weapons.json`）と自動生成 Bedrock 3D パック（`Splatoon-Bedrock-Pack.zip`：全 214 種の 3D ジオメトリ / Attachables / 3D レンダリングアイコン）を Geyser-Spigot へ自動同期します。Floodgate / Geyser API で Bedrock プレイヤーを判別し、表示名プレフィックス除去と Java パック送信スキップを行います。
- **状態復元**: 試合開始時のインベントリ、防具、オフハンド、ゲームモード、位置、体力、満腹度、経験値、ポーション効果、表示名、スコアボード、フライト、移動速度、リスポーン位置を保存し、試合終了時に復元します。

---

## トラブルシューティング

### アリーナが建築されない

- コンソールの `[Splatoon]` ログを確認してください。
- アリーナワールドが既存の場合は、`arena.center-x` / `center-z` / `floor-y` が正しいか確認してください。
- `/splatoon arena rebuild` で再試行できます（試合中は実行不可）。
- ステージを選択している場合は、組み込みアリーナではなくステージが読み込まれます。`/splatoon stage info` で確認してください。

### ステージが読み込まれない

- `/splatoon stage info <名前>` で、ワールドと WorldGuard リージョンが見つかっているか確認してください。
- リージョンは WorldEdit の選択範囲から `/rg define <名前>` で作成します。名前の大文字・小文字も一致させてください。
- 「リージョンが大きすぎます」と出る場合は、範囲を狭くするか `stages.max-scan-blocks` を増やしてください。
- 「塗装可能な床が見つかりません」と出る場合は、リージョン内に露出した固体ブロックがあるか確認してください。
- スポーンを決定できない場合は、`/splatoon stage spawn <名前> orange` と `blue` を実際に立って実行してください。
- ハブワールドでは `arena.configure-world: false` を推奨します。

### NPC が出ない / 右クリックしても反応しない

- Citizens が導入され、サーバー起動時に有効になっているか確認してください（`/plugins`）。
- `/splatoon npc list` で登録状態を確認し、`/splatoon npc remove` で消してから作り直してください。
- Citizens を後から追加した場合はサーバーを再起動してください。

### ワールドが作成できない

- サーバーのワールドフォルダに書き込み権限があるか確認してください。
- 既存ワールド名と衝突していないか確認してください。
- 専用ワールドを使う場合、`level-name` とは別名にすることをおすすめします。

### 即時リスポーンにならない

- 専用アリーナワールドでは `configure-world: true` にしてください。
- ハブワールド内で使う場合は仕様上、通常の死亡画面を挟みます。

### 参加用コンパスが不要

`hub.give-join-item: false` にしてください。`/splatoon item` で個別に取得できます。

### 装備メニューアイテムが不要

`hub.give-loadout-item: false` にしてください。`/splatoon loadout` でいつでも開けます。

### 設定を変更したのに反映されない

`/splatoon reload` を実行してください。試合中はリロードできません。

---

## 開発メモ

```bash
mvn -q package
```

- メインクラス: `jp.splatoon.SplatoonPlugin`
- アリーナ: `jp.splatoon.Arena`
- ステージ: `jp.splatoon.Stage` / `jp.splatoon.StageManager`（`stages.yml`）/ `jp.splatoon.StageSnapshot`（`snapshots/`）/ `jp.splatoon.PaintWandManager`（塗れる・塗れない専用ワンド＆可視化）/ `jp.splatoon.DeathZoneManager`（ステージ別即死エリア Pos1/Pos2 ワンド＆パーティクル枠）/ `jp.splatoon.PlazaManager`（広場イカ化）/ `jp.splatoon.LobbyManager`（WorldGuard ロビー管理・ロビー専用塗りワンド・`lobby.yml`・試し打ち）/ `jp.splatoon.GratePassManager`（鉄格子・柵すり抜け＆すり抜け禁止ワンド）
- GUI / クロスプラットフォーム UI / カスタム HUD: `jp.splatoon.CrossPlatformUi`（Paper 26.1.2 Dialog API & Floodgate Cumulus 共通エンジン）/ `jp.splatoon.SplatoonUiManager`（ネイティブ画面群・`ui/custom_menus.json`）/ `jp.splatoon.CustomHud`（`splatoon:hud` Bitmap Font HUD）/ `jp.splatoon.PanelManager`（チェスト GUI フォールバック）
- NPC: `jp.splatoon.NpcManager` / `jp.splatoon.CitizensNpcManager`（`npcs.yml`）
- 試合進行・インクカラー・戦況マップ・スーパージャンプ: `jp.splatoon.Match` / `jp.splatoon.GameManager` / `jp.splatoon.GameTeam` / `jp.splatoon.InkColor`（本家全 12 色）/ `jp.splatoon.InkPalette`（全 15 公式ペア）/ `jp.splatoon.TacticalMapRenderer`
- 武器: `jp.splatoon.WeaponCategory`（12 カテゴリ）/ `jp.splatoon.WeaponType`（全 181 武器定義）/ `jp.splatoon.Weapons`（`item_model` 適用・アイテム生成）
- サブ / スペシャル: `jp.splatoon.SubWeapon`（全 14 種）/ `jp.splatoon.SpecialType`（全 19 種）
- 3D パック・Geyser 連携: `jp.splatoon.ResourcePackManager`（Java パック HTTP 配信・Geyser v2 マッピング & Bedrock 3D パック自動同期）/ `jp.splatoon.BedrockSupport`
- ランク・ウデマエ: `jp.splatoon.Udemae`（`C-`〜`S+50`）/ `jp.splatoon.RankManager`（`ranks.yml`・EXP/★プレステージ・昇格戦・表彰・ランキング）
- ギア・装備: `jp.splatoon.GearSlot` / `jp.splatoon.GearAbility` / `jp.splatoon.Loadout` / `jp.splatoon.LoadoutManager`
- 射撃・ボム: `jp.splatoon.Combat`
- イベント: `jp.splatoon.GameListener`
- プレイヤー状態: `jp.splatoon.PlayerSession`

Paper 26.1.2 の API は Java 25 でコンパイルされています。`pom.xml` の `maven.compiler.release` は 25 です。

---

## 既知の制限

- 同時に「選択」できるステージは 1 つです。複数登録した場合は試合終了ごとに次のステージへ自動で切り替わります。
- ステージの塗装可能判定は「露出した固体ブロックの上面」です。壁の側面や天井の裏側は塗れません。
- ステージのリージョンは 3D の範囲を持つ必要があります。`__global__` リージョンは使えません。
- スナップショットはブロックの種類・向きのみ保存します。チェストの中身、看板の文字、スポナーなどのブロックエンティティ内容は復元されません。
- ステージを建築し直した場合は、試合前に `/splatoon stage save` で基準状態を更新しないと、次のリセットで古い配置に戻ります。
- サブウェポンとスペシャルはブキごとに固定で、個別には変更できません。
- 観戦モードや途中参加はありません。試合終了後に再度 `/splatoon join` してください。
- ボムの爆風は壁を貫通します（距離判定のみ）。
- ローラー / フデ / ワイパーの近接判定と塗りは壁を貫通します（簡易判定）。
- チャージャー / ストリンガーはクリックでチャージ開始、完了時に自動発射します（ボタンを離した瞬間の発射ではありません）。
- 本家に無いオブジェクト破壊ギアは、シールド貫通・ボム威力強化へ置き換えています（スーパージャンプ時間短縮・ステルスジャンプ・受け身術は実際のスーパージャンプへ連動します）。
- スペシャルは満タン後 5 秒で自動発動します（F キーで早めることも可能）。
- 試合中は武器・ギアを変更できません。変更はハブで行ってください。
- インクカラーは `ink.palette`（既定 `"random"`）により本家スプラトゥーン3 全 12 色・全 15 公式ペアから毎試合選択されます（`/splatoon color` で一覧・固定変更可能）。なおステージスポーン設定コマンドのチーム枠識別子は互換性のため `orange`（先攻枠）/ `blue`（後攻枠）のまま維持しています。
- 組み込みアリーナの建築時は指定範囲を空気で消去するため、既存建築と重なる場所には設置できません（ステージモードでは消去しません）。
- NPC 機能には Citizens が必要です。Citizens を後から追加した場合はサーバーを再起動してください。
- Bedrock プレイヤーの参加には GeyserMC と Floodgate が必要です。パーティクルや HUD の見え方が Java 版と多少異なる場合があります。
