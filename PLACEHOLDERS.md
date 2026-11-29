# Splatoon PlaceholderAPI 連携

Splatoon は PlaceholderAPI を任意依存として扱います。PlaceholderAPI が導入済みなら、起動時に識別子 `splatoon` の内部 Expansion を登録します。未導入・無効・登録失敗時も Splatoon 本体は通常どおり動作します。

## 導入

1. サーバーに PlaceholderAPI 2.12.2 以降を導入します。
2. Splatoon の JAR を更新してサーバーを再起動します。
3. コンソールの `PlaceholderAPI 連携を有効化しました` を確認します。
4. OP で `/papi parse me %splatoon_rank%` を実行して確認します。

追加権限や追加設定はありません。`/papi reload` 後も内部 Expansion は維持されます。Splatoon を無効化すると登録と更新タスクを解除します。

## 戻り値の共通仕様

- 数値データなし: `0`
- 文字列データなし: `-`
- 真偽値: `true` / `false`
- 小数: 小数点以下2桁、パーセントは原則 `0.00`～`100.00`
- 未知のプレースホルダー: PlaceholderAPIへ `null` を返す
- ランキング該当者なし: 名前 `-`、値 `0`
- 3チーム戦など敵が複数いる場合: `enemy_*` は曖昧な合算をせず `0`。`alpha_*`、`bravo_*`、`charlie_*` を使用してください。

評価処理は不変スナップショットを読むだけです。プレイヤーデータ、Wallet、初期装備、YAMLを生成・更新しません。試合情報は5 tick、プロフィールは20 tick、ランキングは200 tick間隔でメインスレッド上から更新します。

## ランク・経験値

| プレースホルダー | 戻り値 |
|---|---|
| `%splatoon_rank%` | ランク表示 |
| `%splatoon_level%` | レベル |
| `%splatoon_prestige%` | プレステージ |
| `%splatoon_exp%` | 現在EXP |
| `%splatoon_exp_required%` | 次レベルに必要な総EXP |
| `%splatoon_exp_remaining%` | 残りEXP |
| `%splatoon_exp_percent%` | EXP進捗率 |
| `%splatoon_exp_bar%` | 10文字の進捗バー |
| `%splatoon_udemae%` | ウデマエ表示 |
| `%splatoon_udemae_points%` | ウデマエポイント |
| `%splatoon_udemae_required%` | 次のウデマエに必要なポイント。最大時は `0` |
| `%splatoon_in_promotion%` | 昇格戦中か |
| `%splatoon_promotion_wins%` | 昇格戦勝利数 |
| `%splatoon_promotion_losses%` | 昇格戦敗北数 |

## 累計統計

| プレースホルダー | 戻り値 |
|---|---|
| `%splatoon_matches%` | 累計試合数 |
| `%splatoon_wins%` | 累計勝利数 |
| `%splatoon_losses%` | 累計敗北数 |
| `%splatoon_draws%` | 累計引き分け数 |
| `%splatoon_winrate%` | 既存計算による勝率 |
| `%splatoon_win_streak%` | 現在の連勝数 |
| `%splatoon_best_win_streak%` | 最高連勝数 |
| `%splatoon_kills%` | 累計キル数 |
| `%splatoon_deaths%` | 累計デス数 |
| `%splatoon_kdr%` | 既存計算によるK/D比 |
| `%splatoon_painted%` | 累計塗装数 |
| `%splatoon_gold_medals%` | 金表彰数 |
| `%splatoon_silver_medals%` | 銀表彰数 |
| `%splatoon_rating%` | 既存の内部レーティング |

## 経済・カタログ

| プレースホルダー | 戻り値 |
|---|---|
| `%splatoon_coins%` | コイン数 |
| `%splatoon_coins_formatted%` | 桁区切り付きコイン。例: `12,345` |
| `%splatoon_tickets%` | ブキチケット数 |
| `%splatoon_catalog_level%` | カタログレベル |
| `%splatoon_catalog_exp%` | カタログEXP |
| `%splatoon_catalog_exp_required%` | 次レベルの必要EXP。最大時は `0` |
| `%splatoon_catalog_exp_percent%` | カタログ進捗率。最大時は `100.00` |
| `%splatoon_owned_weapons%` | 所持ブキ数 |
| `%splatoon_owned_gears%` | 所持ギア数 |

## 装備・プレイヤー情報

| プレースホルダー | 戻り値 |
|---|---|
| `%splatoon_weapon%` | 装備中メインウェポン名 |
| `%splatoon_weapon_id%` | メインウェポン内部ID |
| `%splatoon_weapon_category%` | ブキ種 |
| `%splatoon_sub_weapon%` | サブウェポン名 |
| `%splatoon_special_weapon%` | スペシャルウェポン名 |
| `%splatoon_loadout%` | 選択中セット。例: `セット 1` |
| `%splatoon_gear_head%` | アタマギア |
| `%splatoon_gear_body%` | フクギア |
| `%splatoon_gear_feet%` | クツギア |
| `%splatoon_species%` | 種族 |

試合参加中のブキ情報は試合セッションを優先し、それ以外は保存済みロードアウトを参照します。

## マッチング・サーバー全体

以下はプレイヤーを指定しないコンテキストでも取得できます。

| プレースホルダー | 戻り値 |
|---|---|
| `%splatoon_queue_size%` | 待機人数 |
| `%splatoon_queue_countdown%` | 開始までの秒数 |
| `%splatoon_queue_rule%` | 待機中ルール |
| `%splatoon_queue_mode%` | 待機中モード |
| `%splatoon_match_active%` | 試合開催中か |
| `%splatoon_match_state%` | 試合状態。未開催は `idle` |
| `%splatoon_match_players%` | 試合参加人数 |
| `%splatoon_match_rule%` | 試合ルール |
| `%splatoon_match_mode%` | マッチモード |
| `%splatoon_stage%` | 現在の試合ステージ |
| `%splatoon_selected_stage%` | 選択中ステージ |
| `%splatoon_remaining_time%` | 残り秒数 |
| `%splatoon_remaining_time_formatted%` | `MM:SS`形式 |

## プレイヤーの試合情報

| プレースホルダー | 戻り値 |
|---|---|
| `%splatoon_queued%` | 待機中か |
| `%splatoon_playing%` | 試合参加中か |
| `%splatoon_team%` | チーム表示名 |
| `%splatoon_team_id%` | `alpha` / `bravo` / `charlie` |
| `%splatoon_team_color%` | `#RRGGBB`形式の現在色 |
| `%splatoon_match_kills%` | 試合中キル数 |
| `%splatoon_match_deaths%` | 試合中デス数 |
| `%splatoon_match_kdr%` | 試合中K/D比 |
| `%splatoon_match_painted%` | 試合中塗装数 |
| `%splatoon_match_special_uses%` | スペシャル使用回数 |
| `%splatoon_ink%` | インク残量 |
| `%splatoon_ink_percent%` | インク割合 |
| `%splatoon_ink_bar%` | 10文字のインクバー |
| `%splatoon_special%` | スペシャルゲージ |
| `%splatoon_special_percent%` | スペシャル割合 |
| `%splatoon_special_bar%` | 10文字のスペシャルバー |
| `%splatoon_special_ready%` | 発動可能か |
| `%splatoon_alive%` | 生存中か |
| `%splatoon_squid_form%` | イカ状態か |
| `%splatoon_submerged%` | 潜伏中か |
| `%splatoon_super_jumping%` | スーパージャンプ中か |

## チーム情報

| プレースホルダー | 戻り値 |
|---|---|
| `%splatoon_team_players%` | 自チーム人数 |
| `%splatoon_team_painted%` | 自チーム塗装数 |
| `%splatoon_team_percent%` | 自チーム塗装率 |
| `%splatoon_enemy_painted%` | 一意に決まる敵チームの塗装数 |
| `%splatoon_enemy_percent%` | 一意に決まる敵チームの塗装率 |
| `%splatoon_alpha_percent%` | Alpha塗装率 |
| `%splatoon_bravo_percent%` | Bravo塗装率 |
| `%splatoon_charlie_percent%` | Charlie塗装率 |
| `%splatoon_alpha_players%` | Alpha人数 |
| `%splatoon_bravo_players%` | Bravo人数 |
| `%splatoon_charlie_players%` | Charlie人数 |

既存 `GameTeam` との対応は Orange=`alpha`、Blue=`bravo`、Green=`charlie` です。

## ランキング

`N` は `1`～`100`、末尾は `name` または `value` です。

```text
%splatoon_top_rank_N_name%       %splatoon_top_rank_N_value%
%splatoon_top_udemae_N_name%    %splatoon_top_udemae_N_value%
%splatoon_top_wins_N_name%      %splatoon_top_wins_N_value%
%splatoon_top_painted_N_name%   %splatoon_top_painted_N_value%
```

既存 `RankManager.LeaderboardKind` の並び順をそのまま使用します。現行コードにランキング種別がないキル、勝率、K/D比、最高連勝、独立したレーティングのランキングは未対応です。たとえば `%splatoon_top_kills_1_name%` は未知のプレースホルダーとして扱われます。

## 外部プラグインでの使用例

### TAB

TABの表示設定例です。実際のキー階層は使用中のTAB設定に合わせてください。

```yaml
header-footer:
  header:
    - "&bSplatoon &7| &f%online% players"
    - "&eステージ: &f%splatoon_selected_stage%"
  footer:
    - "&6Rank %splatoon_rank% &7| &e%splatoon_coins_formatted% coins"
```

コインの桁区切りは `%splatoon_coins_formatted%` を直接使うこともできます。

### BungeeTabListPlus（ネットワーク共通TAB）

BungeeTabListPlus 3.6.7では、PlaceholderAPIの `%splatoon_level%` と
`%splatoon_udemae%` をそれぞれ `${player splatoon_level}` と
`${player splatoon_udemae}` として参照します。`game` サーバーの
プレイヤーだけ表示を切り替え、Main・Hubを含むプロキシ上の全閲覧者に
同じ表示を見せる設定例は次のとおりです。

```yaml
playerComponent: "${network_player_component}"

customPlaceholders:
  network_footer:
    !conditional
    condition: '${viewer server} == "game"'
    true: "&f時間: &a${time H:mm:ss} &7/ &fﾌﾟﾚｲﾔｰ数: &a${playerset:all_players size} &7/ &fPing: &a${viewer_colored_ping}ms"
    false: "&f時間: &a${time H:mm:ss} &7/ &fﾌﾟﾚｲﾔｰ数: &a${playerset:all_players size} &7/ &f所持金: &e${viewer vault_eco_balance_commas} &aMONA &7/ &fPing: &a${viewer_colored_ping}ms"
  network_player_component:
    !conditional
    condition: '${player server} == "game"'
    true: "&a&lLv${player splatoon_level} &f${player name} &7ｳﾃﾞﾏｴ ${player splatoon_udemae}"
    false: "${player luckperms_prefix}${player name}${afk_tag}"
```

`footer: "${network_footer}"` とすると、gameに接続している閲覧者だけ
Main経済の所持金を非表示にし、Main・Hubでは従来どおり表示できます。

この設定にはgameサーバー側の `PlaceholderAPI`、
`BungeeTabListPlus_BukkitBridge`、PlaceholderAPI対応版Splatoonが必要です。
Bridgeは少なくとも1人がgameへ接続した時点でプレースホルダー一覧を
BungeeTabListPlusへ同期します。同期前に `${player splatoon_level}` を
本番設定へ追加すると未知のプレースホルダーになるため、game側3プラグインの
起動とBridge同期を先に確認してください。

### DecentHolograms

```text
/dh create splatoon_top &bSplatoon ランキング
/dh line add splatoon_top &e1位 &f%splatoon_top_udemae_1_name% &7- &a%splatoon_top_udemae_1_value%
/dh line add splatoon_top &e2位 &f%splatoon_top_udemae_2_name% &7- &a%splatoon_top_udemae_2_value%
```

### DeluxeMenus

```yaml
items:
  profile:
    material: PLAYER_HEAD
    slot: 13
    display_name: '&b%player_name% の戦績'
    lore:
      - '&7ランク: &f%splatoon_rank%'
      - '&7勝敗: &a%splatoon_wins%&7 / &c%splatoon_losses%'
      - '&7勝率: &e%splatoon_winrate%%%'
      - '&7コイン: &6%splatoon_coins_formatted%'
```

## 管理者向け確認

```text
/papi parse me %splatoon_rank%
/papi parse me %splatoon_weapon_id%
/papi parse me %splatoon_queue_size%
/papi parse me %splatoon_top_udemae_1_name%
```

PlaceholderAPIやSplatoonのリロードコマンドではゲーム状態・データファイルを作成しません。サーバー全体の再読み込みコマンド `/reload` はPaperプラグイン全般で安全を保証できないため、通常の再起動を使用してください。
