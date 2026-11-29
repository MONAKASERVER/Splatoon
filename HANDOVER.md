# HANDOVER

## 最終更新

- 最終更新日時（JST）: 2026-11-29 23:42
- 使用していた AI / モデル: Codex（GPT-5系、正確なサブモデル名は環境から取得不可）
- 利用枠の残量: 不明（残量を取得できる機能がこの環境にないため。推測値は記載しない）
- 対象期間: 不明
- 最新成果物: `target/Splatoon-1.0.0.jar` (`7,553,410` bytes, SHA-256 `6B9C4509098F342F81230A721D48A3B30BCB4A805BC3FF82120354A39D52FA9E`) / `Splatoon-Java-Pack.zip` (`6,869,969` bytes, 4,940 files, SHA-1 `91dae2ef1e1331c3d2d0176b92ee9d5b53431685`) / `splatoon_weapons.json` (238 items)
- 直近追加: 読み取り専用PlaceholderAPI連携（識別子`splatoon`）、全要求プレースホルダーのうち既存LeaderboardKindで安全に提供できるもの、非同期安全な不変スナップショット、テスト7件、`PLACEHOLDERS.md`。

## 2026-11-29 BungeeTabListPlus向け表示設定（文書化完了・game配備待ち）

- 依頼: `game`サーバーのプレイヤーをネットワーク共通TABで
  `&a&lLv<level> &f<name> &7ｳﾃﾞﾏｴ <udemae>` と表示し、Main・Hubからも見えるようにする。
- 利用枠: 公式に残量を取得できる機能がないため不明。推測していない。
- 採用プレースホルダー: `%splatoon_level%` / `%splatoon_udemae%`。
  BungeeTabListPlus側では`${player splatoon_level}` / `${player splatoon_udemae}`。
- `PLACEHOLDERS.md`へBungeeTabListPlus 3.6.7用の条件分岐設定、必要プラグイン、同期順序を追記。
- 追加要望により、TAB閲覧者がgameにいる場合だけMain経済の所持金をフッターから
  非表示にする`${network_footer}`例も追記。Main・Hubでは従来表示を維持する。
- `mvn -B test`: BUILD SUCCESS、7 tests、failure 0 / error 0。
- 本番調査結果: BungeeTabListPlusのキャッシュに`hub`と`main`しかなく、`game`の
  BukkitBridge接続および`splatoon` PAPI prefixは未登録。未登録のまま設定を反映すると
  `Unknown placeholder`で設定読み込みに失敗するため、本番Bungee設定はまだ変更していない。
- game側の必要物: PlaceholderAPI 2.12.3、BungeeTabListPlus_BukkitBridge 3.6.7、
  PlaceholderAPI対応版`Splatoon-1.0.0.jar`。gameは外部バックエンドで、現在の環境から
  SSH/SFTPアクセスできないため配備待ち。
- 配備パッケージ:
  `C:/Users/tokyo/Documents/Codex/2026-10-17/files-pasted-by-the-user-monaindustry/.codex-work/deploy-btl-splatoon-20261129/`
  （3 JAR、変更前/変更後BTL設定、導入手順、SHA-256を収録）。
- 次の作業: gameへ3 JARを配備・再起動し、1人以上接続、`/papi parse`と
  `/btlp status`を確認後、Bungeeの`default.yml`を反映して`/btlp reload`する。
- 既存のユーザー変更`src/main/java/jp/splatoon/Match.java`と
  `github-packs/Splatoon-Java-Ink-Pack.zip`は今回も変更・ステージ・破棄していない。

## 2026-11-29 PlaceholderAPI対応（実装・ビルド完了）

- 最新依頼: 識別子`splatoon`の読み取り専用PlaceholderExpansionを追加し、ランク・戦績・経済・装備・キュー・試合・チーム・対応済みランキングをTAB/DecentHolograms/DeluxeMenus等から参照可能にする。
- 利用枠: 公式に残量を取得できる機能がないため不明。推測していない。
- Git: `main`=`origin/main`（`cafb9fe`）。作業開始時からの未コミット変更として`src/main/java/jp/splatoon/Match.java`と`github-packs/Splatoon-Java-Ink-Pack.zip`が存在し、今回も保持する。
- 変更前ビルド: JDK 25 / `mvn -o -B clean test`でBUILD SUCCESS。52ソースをコンパイル、既存テストは0件。既存のPaper非推奨API警告のみ。
- 調査結果:
  - `RankManager.record(Player)`と`EconomyManager.wallet(...)`はデータ生成・初期装備付与を伴うため、プレースホルダー評価経路では使用禁止。
  - `RankManager.record(UUID)`と`EconomyManager.wallets()`は既存データ参照に利用可能。ランク一覧用の副作用なしビューとLoadoutの読み取り専用ビューのみ最小追加する予定。
  - PAPI公式仕様に従い、内部Expansionは`persist() == true`、手動`register()`、`softdepend: [PlaceholderAPI]`、provided依存とする。
  - 高頻度評価・非同期呼び出し対策として、Bukkit APIや可変Mapを評価時に触らず、主スレッド上の単一スケジューラーが不変スナップショットを更新する設計にする。
- 実装内容:
  - `pom.xml`へPlaceholderAPI 2.12.2（provided）・JUnit 5・Surefireを追加し、`plugin.yml`の既存softdependへPlaceholderAPIだけを追加。depend/loadbeforeは維持。
  - `SplatoonExpansion` / `PlaceholderIntegration` / `PlaceholderSnapshot`を追加。単一タスクで試合5 tick、プロフィール20 tick、ランキング200 tickごとに主スレッド上で不変スナップショットを発行し、評価時はBukkit API・可変Map・ファイル・ソート・待機を一切使わない。
  - `RankManager.records()`と`LoadoutManager.readOnlyViews()`を副作用なしgetterとして最小追加。`record(Player)`や`wallet(...)`は評価経路で使用していない。
  - 起動時の任意登録、`persist() == true`、停止時解除、二重enable防止、Splatoon既存reload後の即時更新、初期化失敗時の本体継続を実装。
  - 現行`LeaderboardKind`に存在するランク・ウデマエ・勝利・塗装ランキングのみ1～100位対応。キル・勝率・K/D・最高連勝・独立レーティングは独自ロジックを作らず未対応。
  - 全プレースホルダー、既定値、3チーム時の曖昧値、TAB/DecentHolograms/DeluxeMenus例を`PLACEHOLDERS.md`へ記載。
- 変更ファイル: `pom.xml`、`src/main/resources/plugin.yml`、`SplatoonPlugin.java`、`RankManager.java`、`LoadoutManager.java`、`src/main/java/jp/splatoon/integration/placeholder/*.java`、`src/test/java/jp/splatoon/integration/placeholder/*.java`、`PLACEHOLDERS.md`、本節の`HANDOVER.md`。
- テスト結果:
  - `mvn -B clean verify`: BUILD SUCCESS、7 tests / failures 0 / errors 0 / skipped 0。
  - 全文書化プレースホルダー解決、既定値、未知値、ランキング1～100境界、3チーム曖昧敵値、高頻度20,000回並列評価、PAPIクラスを隠した状態でのメインクラスロードを自動検証。
  - JAR検査: Placeholder連携クラスを収録、`me/clip/placeholderapi/*`同梱0件、埋込`plugin.yml`のsoftdepend正常、`git diff --check`問題なし。
- 未検証: Paper実サーバーでのPAPI有効/無効起動、`/papi reload`、TAB/DecentHolograms/DeluxeMenus実表示、実試合・Java/Bedrock回帰。成功したとは扱わない。本番デプロイは依頼どおり未実施。
- Git状態: PlaceholderAPI対応はコミット`a7296c0`として`origin/main`へpush済み。開始前からのユーザー変更`src/main/java/jp/splatoon/Match.java`と`github-packs/Splatoon-Java-Ink-Pack.zip`は未コミットのまま保持し、今回変更していない。
- 次の作業: テスト用Paper 26.1.2サーバーでPAPI有無・reload・オンライン/オフライン・試合前/中/後を実機確認する。問題がなければユーザー判断でJARを配備する。本番自動デプロイは禁止。

---

## プロジェクトの目的

Paper 26.1.2 / Java 25 で動作する、ハブサーバー向けのスプラトゥーン風ターフウォー・ミニゲームプラグイン。
2 チームに分かれてインクで床を塗り、制限時間終了時に塗装率の高いチームが勝利する。
参加待機キュー → 試合 → 結果表示 → ハブ復帰までを自動で進行し、Java 版 / Bedrock（GeyserMC + Floodgate）版の双方でスプラトゥーン3全ブキの 3D モデル・アイコン・操作に対応する。

## ユーザーからの要求事項

1. WorldGuard を必須連携とし、既存建築を WorldGuard リージョンとしてステージ登録できること。
2. ステージを「保存」「リセット」できること。リセットは試合終了ごとに自動＋手動。
3. 複数ステージを登録でき、試合ごとに次のステージへ自動ローテーションすること（GUI からの選択も可）。
4. 管理者用 GUI パネルと一般用パネルをコマンドから開けること。
5. 装備を本家風に「ブキ固定のサブ / スペシャル＋3 セット保存」にすること。
6. 既存の 26 ギア・Ability Doubler および既存 `loadouts.yml` との後方互換を維持すること。
7. Paper 26.1.2 / Java 25、最大 4v4、GeyserMC + Floodgate 完全対応、UI・コマンド・README は日本語。
8. **今回追加要求**:
   - 提供された 3D 武器モデルパック（`splatoon-weapons-variants-cit-26.1.2.zip`、全 214 モデル）をプラグインに組み込むこと。
   - **GeyserMC（Bedrock）へしっかり対応**し、3D モデル・アイコン・操作まで含めて実際に使えることを実サーバーでテストすること。
   - プラグイン側もスプラトゥーン3全武器（全 181 メイン＋全 14 サブ＋全 19 スペシャル）を作成すること。
   - **本家スプラトゥーン3風のランク＆ウデマエシステム**（レベル＋EXP、ウデマエ `C-`〜`S+50`、昇格戦、金/銀表彰、チームバランス、ランキング）を追加すること。
   - **最新 UI / HUD 技術への対応**: Paper 26.1.2 公式 Dialog API（Java ネイティブ UI）、リソースパック Bitmap Font によるカスタム HUD、Floodgate Cumulus（Bedrock ネイティブフォーム）を統合した **エディション自動判別の共通 UI 基盤（MonaUI 構想スタイル・共通 JSON メニュー対応）** を実装すること。
   - **試合中マップからの味方スーパージャンプ**: プレイ中のリアルタイム戦況マップから生存中の味方・ジャンプビーコン・自陣へスーパージャンプできるようにすること。
   - **武器の必要ランク制限**: ランクが低いと高ランク武器を使えないよう全 181 武器に必要ランク（Lv.1〜50）を付け、UI・コマンド・試合開始時に厳格に制限すること。
   - **塗れる/塗れないブロック専用ワンド**: 専用ワンド（右クリックで選択・左クリックで解除）でステージ内の塗れる/塗れないブロックを指定でき、コマンドで ON/OFF ＆ 選択中ブロックの可視化・確認ができること。
   - **広場でのイカ化機能**: 広場として設定したエリア（WorldGuard リージョン）ではスニークでイカになれるようにすること。
   - **鉄格子・柵のイカすり抜け＆すり抜け禁止ワンド**: イカ状態で鉄格子・柵・格子をすり抜けられるようにし、すり抜け禁止ブロックを専用ワンド（右適用・左解除）＆コマンドでのパーティクル表示 ON/OFF で管理できること。
   - **ハーフ・階段の形状維持インク塗装（Java / Bedrock 両リソパ対応）**: BlockDisplay に頼らず、Java 版・統合版の両方でハーフや階段の形状・当たり判定を維持したまま鮮やかなインク色を再現すること。
   - **本家スプラトゥーン3 全インクカラー実装**: 本家全 12 色（イエロー / ブルー / オレンジ / ライトブルー / ピンク / マゼンタ / パープル / ライムグリーン / グリーン / ターコイズ / レッド / ホワイト）＆ 公式全 15 ペアをフルブロック・ハーフ・階段（Java / Bedrock 両パック）・カーペット・防具・パーティクル・戦況マップ・カスタム HUD・ボスバー・サイドバー・広場イカ飛沫まで全面対応すること。
   - **ステージ別最大 4|4 スポーン設定・色固定・スポナー着地位置指定**: ステージごとに各チーム最大 4 箇所（スロット 1〜4）のスポーンとステージ固定インクカラー（公式 15 ペアまたは全 12 色の任意 2 色）を設定でき、スポーン（試合開始・リスポーン）後に照準で着地位置を指定して放物線降下できること。
   - **ステージ別即死エリア（デスゾーン）ワンド＆パーティクル切替 & GitHub 外部リソパ対応**: 右=Pos1 / 左=Pos2 の専用ワンドでステージごとに複数の即死エリアを選択・決定・解除でき、コマンドおよび管理者パネルからパーティクル表示 ON/OFF できること。また GitHub Releases / `raw.githubusercontent.com` から Java/Bedrock リソースパックを読み込めるようにすること（`github-packs/` へ公開用ファイル出力済み）。
   - **試合中限定インクパック分離（通常建築へのインク反映防止）**: ハブ・街・広場の通常建築がインク色に上書きされないよう、常時適用パック（Java/Bedrock ともバニラブロック上書きゼロ）と Java 試合中限定オーバーレイパック（`Splatoon-Java-Ink-Pack.zip`, 35 KB、`Match.start()` で `addResourcePack` / `Match.cleanup()` で `removeResourcePack`）に分離し、ハーフ・階段マッピングも自然な同系色ブロックへ刷新すること。
   - **本家風 3D スプラトゥーン・イカモデル（全 12 色・Java / Bedrock 両対応）**: バニラのヒカリイカを廃止し、三角ヒレ・黒マスク＋大きなスプラ風目玉・光沢インク質感・吸盤付き触手 6 本の独自 3D イカモデルを全 12 色分生成（Java 3D モデル＋Bedrock 3D ジオメトリ/Attachable/アイコン＋Geyser v2 登録計 226 アイテム）。広場（`PlazaManager`）だけでなく試合中のスニーク潜伏（`Match`）でもチーム色の 3D イカへ変身＋ジャンプ傾き＆泳ぎ揺れアニメーションを実装すること。クリエイティブ／スペクテイター／飛行中は広場イカ化を無効化し、しゃがみ連打での壁貫通対策（`plaza.shrink-hitbox: false`＋押し戻し補正）およびバリアブロック等の常時塗り禁止を適用すること。
   - **デフォルト全ブロック塗装対応 & 4 店舗ショップ NPC（ブキ屋・アタマ屋・フク屋・クツ屋）& 通貨・`?` ギア成長・本家風ショップ UI / HUD**:
     - ステージ内は `BARRIER`/`LIGHT`/`STRUCTURE_VOID`/`BEDROCK` および「塗れない」設定ブロック以外の露出固体ブロックを全 Y 層でデフォルト塗装対象とすること。
     - ブキ屋（**ブキチケット**消費：ランク到達 1 枚 / 先行購入 3 枚）、アタマ屋・フク屋・クツ屋（**コイン**消費・全 36 ギア）の Citizens NPC（`weapon_shop` / `head_shop` / `clothing_shop` / `shoes_shop`）と本家スプラトゥーン3風の 54 スロットショップ UI（上部 L/R 店舗切替＆所持コイン/ブキチケット HUD、店主セリフ、中央 3D/ギアカード＆ステータス・`?` 進捗、赤ハイライト、下部 6 商品カルーセル棚）を実装すること。
     - 各ギア装備に固定メインギア 1 つ＋`?` サブギア枠（初期 ★0 は最大 1 枠 → ★1 で 2 枠 → ★2 で最大 3 枠）を持たせ、試合報酬のギア EXP で `?` が実サブギアに解放されて試合へ反映されること。
     - ロビー常時通貨 HUD（コイン・ブキチケット・ランク表示）およびカスタム Bitmap Font スプライト（`U+E070..U+E074`）を追加すること。
   - **実戦テスト不具合 7 件の一括修正**:
     - 試合中イカ化修正（スコアボードチーム `setCanSeeFriendlyInvisibles(false)`、`onToggleSneak` 即時反応、イカ時ジャンプ・速度ボーナス＆アクションバー `🦑 イカ潜伏中` 表示）。
     - Dialog / ActionBar / ショップ UI の文字化け（豆腐 `□`）修正（`CustomHud.DEFAULT_FONT` で `splatoon:hud` フォントの親継承を完全遮断）。
     - 試合中インクパック（ハーフ・階段）の自動フォールバック（外部 `ink-url` 失敗時の内蔵 HTTP フォールバック、`PlayerResourcePackStatusEvent` 診断ログ、`/splatoon pack inkurl` 追加）。
     - スペシャル 5 秒自動発動を既定 OFF（`game.special-auto-activate: false`、F キー / 3 番スロット手動発動のみ）。
     - ウデマエをガチマッチ専用化（`rank.udemae-in-turf-war: false`、ナワバリバトルではランク EXP・コイン・ギア EXP のみ変動）。
     - 落下・VOID 等の自動帰還＆リスポーン後の着地位置選択修正（`onRespawn` 統一、二重テレポート解消、次 tick 飛行再同期）。
     - 武器の射程・塗り範囲バランス調整（ローラー/フデ/ワイパーの帯状塗り半径縮小、マルチペレット/スロッシャー/ブラスター/長射程ブキの範囲適正化）。
   - **武器3Dモーション有効化・全12武器種＆全14サブ刷新・本家ランクEXP・32×32ギア＆ギアパワーテクスチャ・店舗ワープ**:
     - 全181メイン武器に `DataComponentTypes.CONSUMABLE`（無音・無パーティクル・`ItemUseAnimation.NONE`）を付与し、`RIGHT_CLICK_BLOCK` でも `useItemInHand=ALLOW / useInteractedBlock=DENY` とすることで、空中・ブロック問わず右クリック長押しで `using_item` / `use_duration` / `use_cycle` の各武器専用 3D アニメーションを完全再生。
     - 全 12 武器種を本家準拠挙動へ刷新（チャージャー/スピナー/ストリンガー/ワイパーのホールドチャージ＆リリース、ローラーのヨコ振り/ジャンプタテ振り/長押しコロコロ、フデの連打＆長押しフデ移動、シェルターの傘展開＆前方パージ、マニューバーのスライド＆集中射撃、ブラスターの射程端空中爆発＆直撃、スロッシャーの重力放物線＆オバフロ跳ね泡、射程 7.5〜25m へ適正化）。
     - 全 14 サブウェポンを個別挙動へ刷新（スプラッシュボム 1 秒起爆、キューバンボム 2 秒張り付き、クイックボム即時、カーリングボム壁反射滑走、ロボットボム自動追尾歩行、トラップ最大 2 個設置＆起爆マーキング、スプリンクラー 22 秒回転散布、スプラッシュシールド縦カーテン展開、ポイントセンサー拡大ソナー、ポイズンミスト鈍足＆インク減少霧、ジャンプビーコン 3D 設置＆敵破壊可、タンサンボム 3 段跳ね爆発、トーピード空中ロックオン急降下＋4 飛沫、ラインマーカー壁 2 回反射レーザー＆残存トリップワイヤー）。
     - ランク必要 EXP を本家スプラトゥーン3準拠（Lv.1→2 = 2,000 〜 Lv.50+ = 100,000、勝利基本 1,400 / 敗北 800 + 塗り最大 500）へ調整。
     - Java 基本パックへ全 26 ギアパワーの 32×32 ドット絵スプライト（`U+E080..U+E099`）＆アイテムモデル、および全 36 ギア装備の 32×32 ドット絵テクスチャ＆モデルを組み込み、ショップ・装備メニュー・試合中防具の説明文（Lore）へアイコン付きで適用。
     - メニュー（Java Dialog / Bedrock Form / チェスト GUI）から設置済みブキ屋・アタマ屋・フク屋・クツ屋 NPC 前へ直接ワープ（未設置時はショップ UI を直接開く）する機能を追加。
     - **所持ギア専用着替え制（ギアパワー自由選択を廃止）**: `/splatoon gear`・装備メニュー・試合開始時の全経路を「ショップで購入した所持ギアのみ着替え可能」へ統一し、コイン購入と `?` サブギア育成の本家ループを成立させた。
    - **WorldGuard ロビー設定 & ロビー専用塗りワンド & ロビー内試し打ち**:
      - WorldGuard リージョンをロビーとして登録（`/splatoon lobby set [リージョン名]`、省略時は現在地のリージョン自動検出、`config.yml` の `lobby.enabled` / `lobby.world` / `lobby.region` に保存）。
      - **ロビー専用 塗り設定ワンド**（`Material.BREEZE_ROD`、`/splatoon lobby wand [on|off|toggle|paintable|unpaintable|view|list|only-selected|clear]`・別名 `/splatoon lobbywand`）を追加し、ロビー内の「🟢塗れる」「🔴塗れない」をブロック単位で指定・`lobby.yml` 永続化・緑/赤パーティクル可視化・ホワイトリスト切替（`only-selected`）に対応（`BARRIER` / `LIGHT` / `STRUCTURE_VOID` / `BEDROCK` は常に塗り禁止）。
      - ロビー内での 3D イカ化（`PlazaManager` 拡張）および試し打ち武器（`/splatoon lobby test`：ロビー内の塗れるルールに従って塗装・`/splatoon lobby reset` やプラグイン停止時に自動復元）を実装。
    - **スプラトゥーン3 全 870 装備＋公式テクスチャ＆金額＋カタログレベル制＋ヒーロー装備／クマサン印／ヒーローシューター購入禁止**:
      - 本家スプラトゥーン3（v12.0 準拠）の全 870 装備（アタマ 266 / フク 357 / クツ 247）を [gear_catalog.json](file:///C:/Users/tokyo/Documents/デフォルトプロジェクト/src/main/resources/gear_catalog.json) へ収録し、`GearItem` をデータ駆動化（旧 36 ID の自動移行エイリアス保持）。
      - 公式 128×128 ギアアイコン全 870 種を 2 段階バイキュービック縮小で 32×32 PNG 化し、`Splatoon-Java-Pack.zip`（4,775 ファイル・6,808,051 bytes・SHA-1 `8f4e729ae42376c8de563914624b8060f599eca1`・バニラブロック上書き 0 件）へ全モデル・全テクスチャを組み込み済み。価格・ブランド・付きやすいサブ・メインギア・レア度（★0〜★2）もすべて本家準拠。
      - **カタログレベル制（本家準拠）**: 1 レベルあたり 9,500 pt、試合 EXP（勝利 1,400 / 敗北 800 + 塗り最大 500）＋**1日1勝ボーナス +7,500 pt（JST 09:00 リセット）**。全 164 種のカタログ限定ギアに公式必要カタログレベル（Lv.1〜100）を設定し、未到達時はショップ購入をロック（HUD・ステータス・`/splatoon balance`・`/splatoon eco setcatalog|addcatalogexp` 対応）。
      - **非売品ロック**: ヒーロー装備 16 種（`*_MSN*`）はショップ棚から除外＆`EconomyManager.buyGear()` で購入拒否。ブキ屋ではクマサン印 8 種（`WeaponCategory.GRIZZCO`）およびヒーローシューター レプリカ（`HERO_SHOT_REPLICA`）をショップ棚・カテゴリ切替から除外＆`EconomyManager.buyWeapon()` で購入拒否。
      - ショップ棚に Shift+クリック（±10 ページ）高速ページ送りおよび ZL 5 段階絞り込み（すべて / 今買える / 未所持 / カタログ限定 / 所持済み）、所持ギア着替え画面にページ送りを追加。
    - **動画準拠の全 14 サブウェポン精密仕様＆ため（チャージ）実装**:
      - 参考動画「サブ14選 塗りポイントランキング」に完全準拠し、全 14 サブの挙動と塗り範囲バランスを刷新（`Combat.java` / `SubWeapon.java` / `Weapons.java` / `PlayerSession.java` / `GameListener.java`）。
      - **ため（長押しチャージ）追加**: 2 番スロットの**タンサンボム**（右長押し＆移動・ジャンプでシェイク加速：0段 1発 15pt / 1段 2連 25pt / 2段 3連 約36pt）および**カーリングボム**（未チャージ=長距離滑走+小爆風 / フルチャージ=短距離滑走+大爆風で総塗り約27pt維持）を `DataComponentTypes.CONSUMABLE`＋`tickSubCharge()` で実装。
      - **トーピード変形前後分離**（未変形=15pt単発 / 空中ロックオン変形=急降下＋8飛沫で約38pt・同時1個まで）、**スプリンクラー 3段階減衰**（設置4pt→勢い強5秒/中15秒/弱15秒で最大約47pt＆再設置時旧モデル確実消去）、**キューバン30pt** / **スプラッシュ22pt（転がり+1秒起爆）** / **トラップ（設置極小点+円輪 / 起爆18pt）** / **クイック＆ロボム15pt** / **ラインマーカー5pt小円+反射ライン** / **スプラッシュシールド1pt細直線** / **ビーコン極小点** / **ポイセン＆ポイズン0pt**。
    - **「メニュー」改名＋本家スプラトゥーン3そっくり UI/HUD 全面刷新＋フレンド登録＋プライベートマッチ**:
      - ハブアイテム「装備メニュー」を**「メニュー」**へ改名（コンパスは「マッチ選択 (ロビー)」へ）。
      - `SplatoonMenuGui.java`（新規）: 添付参考画像 5 枚に忠実な 54 スロット本家風 UI を一式構築 — ①**Xメニュー**（`マップ / ステージ情報 / プレイヤー情報 / オプション` 4 タブ、左列ロビー/広場/マッチ/プラベ、中央列 4 ショップ、右列ステージ＆戦績、下部 `+ カスタマイズ`）、②**カスタマイズ画面**（左 4×3 炭黒グリッド＋装備中ハイライト、右プレビュー＆ネームバー、下部 `ブキ / アタマ / フク / クツ / マイコーデ / ZL`）、③**ロビーマッチ選択画面**（緑ネオン `レギュラーマッチ` / 橙ネオン `バンカラマッチ(ウデマエ変動)` / 紫ネオン `プライベートマッチ` ＋右上ステータスバー＋右下ルール＆ステージ黒パネル＋下部 `ひとりで / フレンドと`）、④**プライベートマッチ部屋画面**、⑤**フレンド一覧＆申請画面**。
      - `CustomHud.hubWalletBar`: 本家右上バー風にコイン・ブキチケット・ランク・ウデマエバッジ・カタログ Lv を一体表示。
      - `FriendManager.java`（新規・`friends.yml` 永続化）: 双方向フレンド登録・申請（クリック承認/拒否チャット＆GUI）・オンライン活動表示・フレンドのプライベート部屋へワンクリック合流。`/splatoon friend [add|accept|deny|remove|list]`。
      - `PrivateMatchManager.java`（新規）＆ `GameManager` / `Match` / `RankManager` 拡張: 最大 8 人（4v4）プライベート部屋作成、フレンド限定/公開切替、パスワード設定、ステージ＆全 15 ペアインクカラー選択、アルファ／ブラボー／おまかせチーム選択、ワンクリック招待＆合流、ウデマエ無変動プライベート試合開始（およびバンカラマッチでのウデマエ変動）に対応。`/splatoon private [create|join|invite|team|stage|color|pass|start|leave|list]`。
    - **ブラシモーション完全解消＋壁塗り＆壁上り＋真の潜伏＆手持ち完全非表示＋当たり判定縮小すり抜け＋メニューからコントローラ表記削除**:
      - 全ブキ・サブ・スペシャル・3D イカのベースアイテムを `Material.BRUSH` → `Material.STICK` へ変更（Geyser v2 マッピング `splatoon_weapons.json` も `minecraft:stick` へ同期）し、バニラのブラシ掃除モーションを完全解消して各武器固有 3D アニメーションのみ再生。
      - `Arena.java`: 側面露出の垂直壁ブロックも塗装対象に追加（ナワバリ塗装率 `%` は本家同様水平床 `floorPositions` のみ集計、試合終了時は壁も含め自動復元）。
      - `Match.java` & `PlazaManager.java`: イカ状態中は全他プレイヤーへ `sendEquipmentChange(ALL_AIR)` で手持ち武器・防具を完全非表示化し、スコアボード `NAME_TAG_VISIBILITY = FOR_OWN_TEAM` を設定。自チームインク床または自インク壁での潜伏時は敵プレイヤーに対して `hideEntity(player)`＋`hideEntity(squidStand)` で完全不可視化（ニンジャなし高速移動時のみインク飛沫波紋）、さらに自インク壁での**壁上り・壁張り付き・縁乗り越え**を実装。
      - `GratePassManager.java`: TP スナップ（`player.teleport`）を撤廃し、すり抜け可能な鉄格子・柵・格子に接触中のみ `Attribute.SCALE = 0.0625` で当たり判定を縮小＋クライアント側 `AIR` 送信＋滑らか速度降下ですり抜ける方式へ刷新。
      - `SplatoonMenuGui.java` & `ShopGuiManager.java`: メニュー・ショップ内の `L` / `R` / `ZL` / `ZR` / `B` / `✕` / `+` コントローラボタン表記をすべて削除。
9. 終了時に本 `HANDOVER.md` を指定項目で更新すること。

---

## 現在の開発進捗

**すべての要求およびブラシモーション解消・潜伏＆壁上り・当たり判定すり抜け・メニュー表記整理まで実装・ビルド・検証・GitHub プッシュ＆Release 更新済み。**
最終ビルド成功（`target/Splatoon-1.0.0.jar`, 5,698,124 bytes、全 48 ソースファイル）。分離パック＆全 870 ギア 32×32 テクスチャ＆カタログ 164 種＆ヒーロー 16 種非売品＆HUD＆`LobbyManager` 整合性・禁止語チェック全合格（`FORBIDDEN_TERM_CHECK=PASS`, `ALL_SPLIT_PACK_CHECKS=PASS`）：Java 基本パック（4,775 ファイル・6,808,051 bytes・SHA-1 `8f4e729ae42376c8de563914624b8060f599eca1`・バニラブロック上書き 0 件・78 HUD プロバイダ・870 ギア＋26 ギアパワー 32×32 テクスチャ・12 色 3D イカモデル）、Java 試合中限定インクパック（109 ファイル・35,119 bytes・SHA-1 `0dc61e84a5b2f8cd512555ee4b36458d9aa219a9`）、Bedrock 基本パック（700 ファイル・589,615 bytes・SHA-1 `2dc7b3fd5c75cf73d569f3cd90c7e2e24bb26f62`・バニラブロック上書き 0 件・12 色 3D イカモデル）、Geyser v2 マッピング（226 アイテム）。直前の 17 スイートまでは Paper 26.1.2 + Geyser-Spigot 2.12.1 + Floodgate 2.2.5 実サーバーで全合格（`passed=17 failed=0`）。広場イカ化以降の追加・修正機能についての再起動実サーバーテストは一時テストサーバーフォルダ（`Temp\opencode\servertest2`）が OS 側で消去済みだったため未実施。

### 実装済みの機能

#### 既存機能（維持）

- キュー → カウントダウン → 試合 → 結果 → ハブ復帰の自動進行
- 最大 4v4（`game.team-size` で 1v1〜4v4）
- ギア 26 種（アタマ / フク / クツ）、Ability Doubler、装備 3 セット保存
- インク残量・塗装率・K/D・チャージ・スペシャルゲージの HUD
- リスポーン、無敵時間、敵インク上のダメージ・移動速度変化
- 試合前状態（インベントリ / ゲームモード / 位置 / 体力など）の保存と復元
- Citizens 任意連携（参加 / 装備 / 退出 NPC、`npcs.yml`）
- 組み込みアリーナ（ステージ未選択時のフォールバック）
- WorldGuard 必須連携ステージ登録・スナップショット保存 / 自動リセット / 自動ローテーション
- 一般用 / 管理者用 GUI パネル（`/splatoon menu`, `/splatoon admin`）

#### 今回追加・拡張した機能

- **スプラトゥーン3 全武器完全実装（全 181 メイン + 全 14 サブ + 全 19 スペシャル = 214 アイテム）**
  - `WeaponCategory`（新規・12 カテゴリ）: シューター (39) / ローラー (14) / チャージャー (19) / スロッシャー (15) / スピナー (15) / マニューバー (16) / シェルター (11) / ブラスター (17) / フデ (9) / ストリンガー (9) / ワイパー (9) / クマサン印 (8)。バンカラコレクション全 30 種（バラズシ 15 + シチリン 15）およびヒーロー / オーダー / オクタレプリカをすべて収録。
  - `WeaponType`（全面刷新）: 全 181 武器をモデル ID・カテゴリ・固有性能・公式準拠サブ/スペシャル付きで定義。旧 12 武器 ID（`ink_shooter` 等）の自動移行エイリアスを `byId()` に保持。
  - `SubWeapon`（5 種 → 全 14 種へ拡張）: スプラッシュボム / キューバンボム / クイックボム / カーリングボム / ロボットボム / トラップ / スプリンクラー / スプラッシュシールド / ポイントセンサー / ポイズンミスト / ジャンプビーコン / タンサンボム / トーピード / ラインマーカー。すべて `Combat.java` に個別挙動を実装。
  - `SpecialType`（6 種 → 全 19 種へ拡張）: ウルトラショット / グレートバリア / ショクワンダー / マルチミサイル / アメフラシ / ナイスダマ / ホップソナー / キューインキ / メガホンレーザー5.1ch / ジェットパック / ウルトラハンコ / カニタンク / サメライド / トリプルトルネード / エナジースタンド / デコイチラシ / スミナガシート / ウルトラチャクチ / テイオウイカ。すべて `Match.java` に個別挙動を実装。
  - `LoadoutManager`: 181 武器向けの **12 カテゴリ選択画面 + ページ送り付き一覧画面（1 ページ 28 種＋全 181 種表示）** を実装。メニュー内の武器・カテゴリ・サブ・スペシャルすべてに 3D モデルを表示。
  - `/splatoon weapon [武器ID]` で 181 種のタブ補完付き直接装備に対応。
- **Java 26.1.2 3D モデル組み込み＆自動配信**
  - アップロードされた `splatoon-weapons-variants-cit-26.1.2.zip`（1,936 ファイル、発射・チャージ・振り・傘開閉アニメーション付き）を `src/main/resources/packs/splatoon-java-pack.zip` として JAR に同梱。
  - `Weapons.applyModel()`: 全 214 アイテムのベースを `Material.BRUSH` に統一し、`ItemMeta#setItemModel(NamespacedKey.minecraft("splatoon_weapons/<id>"))` を適用。
  - `GameListener` & `Combat.tickWeapon()`: `RIGHT_CLICK_AIR` をキャンセルせず `player.isHandRaised()` で右クリック長押し自動連射＋Java 3D `using_item` アニメーションを再生。
  - `ResourcePackManager`: 内蔵軽量 HTTP サーバー（既定ポート 28080、外部 URL 指定も可）で `Splatoon-Java-Pack.zip` を SHA-1 付き自動配信。Java プレイヤー参加時に自動送信し、Bedrock プレイヤーには自動スキップ。
- **GeyserMC + Floodgate 完全対応（Bedrock 3D モデル・アイコン・操作最適化）**
  - **Bedrock 3D リソースパック（`src/main/resources/packs/splatoon-bedrock-pack.zip`, 563KB）を自動生成・同梱**:
    - 全 214 モデルの Java 3D JSON を Bedrock `format_version: 1.16.0` ジオメトリ（`models/entity/splatoon/<id>.geo.json`）へ変換。
    - 40 種のバニラブロック質感テクスチャアトラス（`textures/splatoon_palette.png`）を生成。
    - 全 214 モデルの 3D アイソメトリック投影ラスタライズ 32×32 PNG アイコン（`textures/items/splatoon_<id>.png`）および `textures/item_texture.json` を生成。
    - 全 214 種の `attachables/splatoon/<id>.json`、`render_controllers/splatoon_item.render_controllers.json`、`animations/splatoon_hold.animation.json`、`texts/ja_JP.lang` / `en_US.lang`、`manifest.json` を生成。
  - **Geyser v2 カスタムマッピング（`src/main/resources/packs/splatoon_weapons_geyser_v2.json`, 81KB）を同梱**:
    - Geyser 2.12+ の `ItemMappingsReader_v2` 準拠（`format_version: 2`, `type: "definition"`, `model: "minecraft:splatoon_weapons/<id>"`, `bedrock_identifier: "splatoon:<id>"`）で全 214 アイテムを `minecraft:brush` に登録。
  - **初回起動時自動同期**: `plugin.yml` に `loadbefore: [Geyser-Spigot]` を設定し、`ResourcePackManager` が Geyser-Spigot 起動前に `plugins/Geyser-Spigot/custom_mappings/splatoon_weapons.json` と `plugins/Geyser-Spigot/packs/Splatoon-Bedrock-Pack.zip` を自動同期配備。
  - **Bedrock 向けホットバー 3 スロット操作**: 試合中ホットバーに `0: メイン` / `1: サブ` / `2: スペシャル` の 3D モデルアイテムを配布。F キーやスニーク同時押し不要で、スロット切替＋タップだけでサブ・スペシャルを発動可能。
  - `BedrockSupport`: Floodgate API と Geyser API（`GeyserApi.api().isBedrockPlayer(UUID)`）の両方を遅延再チェック付きリフレクションで検出。
  - `/splatoon pack [apply|info|sync]` コマンドを追加。
- **本家スプラトゥーン3風 ランク＆ウデマエシステム**
  - `Udemae`（新規）: `C-` → `C` → `C+` → `B-` → `B` → `B+` → `A-` → `A` → `A+` → `S` → `S+0`〜`S+50` の全 61 段階、カラーバッジ表示、段階別敗北ペナルティ、昇格戦対象フラグ（`C+` / `B+` / `A+` / `S`）。
  - `RankManager`（新規）: `ranks.yml` 永続化。プレイヤーランク（Lv.1〜99、Lv.99 到達後は `★1` プレステージ周回）、試合ごとの EXP・ウデマエポイント増減、**金/銀表彰メダル（最大 3 つ：塗りポイント No.1 / バトル No.1 / 生存力 No.1 / スペシャル発動 No.1 等）**、**昇格戦（3 勝で昇格＆全体アナウンス＆タイトル演出、3 敗で 70% ポイントへ戻って再挑戦）**、本家準拠のウデマエ降格なし（マイナスポイント可、config 切替可）。
  - `GameManager`: 3 人以上の試合開始時にウデマエレート降順のスネークドラフトでチーム戦力を均等化（`rank.balance-teams`）。
  - `Match` / `PlayerSession` / `Combat`: 個人ごとの塗りブロック数・スペシャル発動回数を計測し、試合終了時に表彰と戦績へ反映。試合中タブリストに `[S+0]` 形式のウデマエバッジを表示（`rank.show-badge-in-tab`）。
  - `PanelManager` / `SplatoonCommand`: `/splatoon menu` に自分のランク・ウデマエカードと **ランキング TOP 10 GUI（ウデマエ / ランク / 勝利数 / 総塗り数の 4 タブ切替）** を追加。`/splatoon rank [プレイヤー]`、`/splatoon top [udemae|rank|wins|paint]`、管理者用 `/splatoon rank set|addpoint|addexp|reset` を追加。
- **クロスプラットフォーム UI 基盤（Paper Dialog API + Floodgate Cumulus）& Bitmap Font カスタム HUD & 共通 JSON メニュー**
  - **Bitmap Font カスタム HUD（`CustomHud.java` + Java パック追加アセット）**:
    - `splatoon-java-pack.zip` へ `assets/splatoon/font/hud.json` と 36 種の PNG スプライト（`U+E000..E00A` オレンジインクタンク、`U+E010..E01A` ブルーインクタンク、`U+E020..E025` スペシャルゲージ、`U+E030/E031` サブ準備アイコン、`U+E040..E044` ウデマエ C/B/A/S/S+ バッジ、`U+E050` ロゴ）を同梱（計 1,973 ファイル、4,669,452 bytes）。
    - `Match.updateActionBars()` から `CustomHud.actionBar()` を呼び出し、Java プレイヤーにはグラフィカル HUD、Bedrock プレイヤーには PUA 文字を含まないカラー Unicode HUD へ自動フォールバック。
  - **共通 UI エンジン（`CrossPlatformUi.java`）**:
    - 統一画面モデル（`MenuScreen` / `FormScreen` / `TextField` / `SliderField` / `ToggleField` / `DropdownField`）から、Java 版は **Paper 26.1.2 公式 Dialog API**（`Dialog.create`, `DialogBody.item`, `DialogInput`, `DialogType.multiAction`, `DialogType.confirmation`）、Bedrock 版はリフレクション経由の **Floodgate Cumulus フォーム**（3D ブキアイコン付き `SimpleForm` / `CustomForm`）を自動判定して描画。
  - **高レベル画面群 & MonaUI スタイル共通 JSON メニュー（`SplatoonUiManager.java`）**:
    - メインメニュー（装備中 3D ブキプレビュー＋ウデマエ/ランク表示）、全 181 ブキのキーワード検索＆カテゴリ絞り込みフォーム、ギア＆3 セット一括編集フォーム、ランキング TOP 10（4 ソート切替）、管理者メニュー＆ライブ設定スライダー/チェックボックスフォームを実装。
    - `plugins/Splatoon/ui/custom_menus.json` を自動生成・読み込み（既定 `hub` メニュー）、`/splatoon ui [メニューID]` で独自 JSON メニューを Java / Bedrock 両エディションへ表示可能。
    - `config.yml` に `ui.native-ui-default` / `ui.custom-hud-font` を追加し、`/splatoon menu [chest]`・`/splatoon admin [chest]`・`/splatoon weapon [search|<id>]`・ネザースター右クリックへ統合。
- **リアルタイム戦況マップ＆味方スーパージャンプ（Java / Bedrock 両対応）**
  - `TacticalMapRenderer.java`（新規）: 試合中ホットバー 4 番（スロット 3）に `FILLED_MAP` を配布。上部ターフバー＋ステージ塗り状況＋チームスポーン＋生存味方＋自チームビーコン＋マーク中の敵＋着地マーカーをリアルタイム描画（250ms 間隔、Java / Bedrock 両対応）。
  - `Arena.java`: O(1) 列別塗り状態キャッシュ `mapCell(x, z)`、安全な着地先検索 `safeLandingLocation(loc)`、屋内天井衝突回避 `clearCeilingY(...)` を追加。
  - `Match.java` / `PlayerSession.java` / `Combat.java`: 溜め時間 → 天井高自動調整付き放物線飛行 → 着地＆メイン武器切替までの本家風スーパージャンプを実装。`ジャンプビーコン`（1 人最大 3 個・45 秒・ジャンプ時消費）、`スーパージャンプ時間短縮`（溜め・飛行短縮）、`ステルスジャンプ`（9 ブロック超の敵から着地マーカー非表示）、`受け身術`（着地時足元塗り＋加速ロール＋短時間無敵）と完全連動。
  - `SplatoonUiManager.java` / `PanelManager.java` / `GameListener.java` / `SplatoonCommand.java`: 戦況マップ右/左クリック（または `/splatoon jump`）で、Java は Paper Dialog API・Bedrock は Cumulus SimpleForm（味方の 3D ブキアイコン付き）・従来チェスト GUI フォールバックからジャンプ先（生存味方・ビーコン・自陣リスポーン）を選択可能。
- **全 181 武器の必要ランク解放システム（Lv.1〜50）**
  - `WeaponType.java`: 全 181 武器に明示的な `requiredRank()` を設定（11 主要カテゴリすべてに Lv.1 初期ブキ計 12 種、通常・派生・バンカラコレクション Lv.2〜28、ヒーロー/オーダー/オクタレプリカ Lv.30、クマサン印 8 種 Lv.35〜50）。カテゴリ別・全一覧を必要ランク昇順でソート。
  - `RankManager.java`: プレステージ周回後も再ロックされない累積ランク `effectiveRank()`、`canUseWeapon()`、`unlockedWeaponCount()`、ランクアップ時の新ブキ解放チャット通知、管理者向け `setLevel()` を追加。
  - `LoadoutManager.java` / `Match.java` / `SplatoonCommand.java`: 装備変更時（GUI / UI / `/splatoon weapon <id>`）および試合開始時に必要ランクを厳格チェック（既存セーブやリセット後に未解放武器が残っていた場合は自動で `スプラシューター` へフォールバック）。`/splatoon rank setlevel <プレイヤー> <Lv> [プレステージ]` 追加。
  - `Weapons.java` / `SplatoonUiManager.java` / `config.yml` / `plugin.yml`: 未解放武器に `🔒` アイコン＋必要ランク＆残りランク表示、「解放済みのブキのみ表示」絞り込みトグル、管理者ライブ設定での `rank.weapon-rank-lock` ON/OFF、回避権限 `splatoon.unlockall`（既定 `false`）を追加。
- **塗れる/塗れないブロック専用ワンド＆リアルタイム可視化**
  - `Stage.java` / `Arena.java`: ステージごとに `paint-rules.paintable`（塗れる指定座標）・`paint-rules.unpaintable`（塗れない指定座標）・`paint-rules.only-selected`（ホワイトリスト切替）を `stages.yml` へ永続化。`Arena.scanPaintableSurface()` および O(1) 即時同期 `Arena.syncWandBlock()` で試合へ即反映。
  - `PaintWandManager.java`（新規）: 専用ワンド（`BLAZE_ROD`、エンチャント光沢付き）を管理。右クリックで選択（現在のモードに応じて 🟢塗れる / 🔴塗れない）、左クリックで解除、スニーク+右クリックで塗れる⇔塗れない切替、スニーク+左クリック（空中）で可視化切替。8 tick ごとに半径 48 ブロック以内の選択ブロック上面へ緑/赤パーティクル枠を個別表示。
  - `SplatoonCommand.java` / `GameListener.java` / `SplatoonUiManager.java`: `/splatoon wand [on|off|toggle|paintable|unpaintable|view|list|only-selected|clear]`、クリエイティブでの誤破壊防止、管理者メニューからのワンド ON/OFF トグルを追加。
- **広場イカ化機能（`PlazaManager.java`）**
  - `PlazaManager.java`（新規）: WorldGuard リージョンを広場として登録（`config.yml` の `plaza.*`）すると、試合外のプレイヤーが広場内でスニーク（Java: Shift 長押し / Bedrock: しゃがみトグル）している間、透明化＋`Attribute.SCALE` 縮小（既定 `0.50`）＋無敵・非永続・AI無効の `GLOW_SQUID` エンティティ追従＋高速移動＋跳躍＋インク飛沫＆効果音でイカ化。スニーク解除・エリア外移動・試合開始（`Match` 開始前の状態保存より前）・退出・サーバー停止時に完全復元＆孤児イカ自動掃除。
  - `SplatoonCommand.java` / `GameListener.java` / `Match.java` / `Settings.java` / `config.yml`: `/splatoon plaza set [リージョン名]|clear|on|off|info`（リージョン名省略時は現在地の WorldGuard リージョンを自動検出）、`PlayerToggleSneakEvent`、イカエンティティのダメージ＆右クリック保護を追加。
- **鉄格子・柵のイカすり抜け＆すり抜け禁止ワンド（`GratePassManager.java`）**
  - `GratePassManager.java`（新規）: 試合中のスニーク（イカ状態）および広場のイカ状態において、`IRON_BARS` / 全 `*_FENCE` / 全 `*_FENCE_GATE` / 全 `*_GRATE` を横＆下にすり抜け可能（クライアント側 `sendBlockChange(AIR)`＋サーバー側移動ステップ＋試合時アリーナ境界チェックで Java / Bedrock 双方ラバーバンドなし）。
  - 専用ワンド（`STICK`・エンチャント光沢付き）で右クリック=すり抜け禁止適用、左クリック=解除、スニーク+左クリック(空中)=パーティクル表示切替。設定はワールド別に `plugins/Splatoon/no_phase_blocks.yml` へ永続化。
  - `/splatoon grate wand [on|off]`、`/splatoon grate particle [on|off|toggle]`、`/splatoon grate list [ワールド]`、`/splatoon grate clear [ワールド|all]` および管理者メニューのワンド切替ボタンを追加。
- **ハーフ・階段・カーペットの形状維持インク塗装（Java / Bedrock 両リソパ対応）**
  - `GameTeam.java` / `Arena.java`: `GameTeam#inkBlockFor(BlockData original)` を追加。元の `Slab`（`BOTTOM`/`TOP`/`DOUBLE`＋水没）・`Stairs`（向き・上下・直線/内角/外角＋水没）・カーペットの形状を 100% 維持したまま専用インクブロックへ置換（オレンジ: `SMOOTH_RED_SANDSTONE_SLAB/STAIRS`、ブルー: `WAXED_WEATHERED_CUT_COPPER_SLAB/STAIRS`）。
  - **Java パック（`splatoon-java-pack.zip`）**: 16×16 光沢インクテクスチャ 2 種（`splatoon:block/ink_orange` / `ink_blue`）、専用モデル 12 種、`smooth_red_sandstone_slab/stairs` & `waxed_weathered_cut_copper_slab/stairs` の 4 `blockstates`（階段各 40 バリアント完全定義）を追加（計 1,991 ファイル、4,675,337 bytes）。通常フルブロックや錆止めなし銅は一切変更なし。
  - **Bedrock パック（`splatoon-bedrock-pack.zip`）**: `textures/blocks/splatoon_ink_orange.png` / `splatoon_ink_blue.png`、`textures/terrain_texture.json`、`blocks.json`（`smooth_red_sandstone_slab/double_slab/stairs` & `waxed_weathered_cut_copper_slab/double_cut_copper_slab/stairs` の 6 ブロック定義）を追加（計 655 ファイル、564,298 bytes）。SHA-1 差分により Geyser へ自動同期。

### 未実装の機能

- 今回の要求で未実装のものはなし。
- 将来の改善候補（要求外）:
  - Bedrock 側 attachable での使用中（発射/チャージ）アニメーション追加（現在は静止 3D ホールドモデル＋3D アイコン）。
  - スペシャルゲージの必要塗り量の config 化。
  - スナップショットへのブロックエンティティ内容保存。

---

## 変更したファイルと変更内容

### 新規

- `src/main/java/jp/splatoon/WeaponCategory.java`: 全 12 カテゴリ定義と代表ブキ 3D モデル ID。
- `src/main/java/jp/splatoon/ResourcePackManager.java`: 同梱 3 パック展開、Geyser-Spigot 自動同期、内蔵 HTTP 配信、Java プレイヤー限定送信。
- `src/main/java/jp/splatoon/Udemae.java`: ウデマエ全 61 段階（`C-`〜`S+50`）の定義・昇格・パース・バッジ表示。
- `src/main/java/jp/splatoon/RankManager.java`: ランク（Lv/EXP/★プレステージ）・ウデマエ・昇格戦・金/銀表彰・ランキング・`ranks.yml` 永続化。
- `src/main/java/jp/splatoon/CustomHud.java`: `splatoon:hud` Bitmap Font アクションバー HUD・ロゴ・ウデマエバッジ（Bedrock 自動フォールバック付き）。
- `src/main/java/jp/splatoon/CrossPlatformUi.java`: Paper 26.1.2 Dialog API & Floodgate Cumulus Forms 自動判別クロスプラットフォーム UI エンジン。
- `src/main/java/jp/splatoon/SplatoonUiManager.java`: ネイティブ各種メニュー（ブキ検索・ギア一括・ランキング・管理者設定スライダー・スーパージャンプ選択）＆ `plugins/Splatoon/ui/custom_menus.json` 共通 JSON メニュー管理。
- `src/main/java/jp/splatoon/TacticalMapRenderer.java`: リアルタイム戦況マップ（`FILLED_MAP`）描画およびアイテム生成・判定。
- `src/main/java/jp/splatoon/PaintWandManager.java`: 塗れる/塗れないブロック専用ワンド管理・右クリック選択/左クリック解除・リアルタイムパーティクル可視化。
- `src/main/java/jp/splatoon/PlazaManager.java`: 広場（WorldGuard リージョン）内でのスニーク時イカ化・`GLOW_SQUID` 追従・自動復元・孤児エンティティ掃除。
- `src/main/java/jp/splatoon/GratePassManager.java`: 鉄格子・柵・銅の格子のイカすり抜け物理＋すり抜け禁止ワンド＆パーティクル可視化（`no_phase_blocks.yml`）。
- `src/main/resources/packs/splatoon-java-pack.zip`: 提供された Java 26.1.2 3D モデルパック＋カスタム HUD Bitmap Font 37 ファイル同梱（4,669,452 bytes）。
- `src/main/resources/packs/splatoon-bedrock-pack.zip`: 自動生成 Bedrock 3D リソースパック（563,038 bytes）。
- `src/main/resources/packs/splatoon_weapons_geyser_v2.json`: Geyser v2 全 214 アイテムマッピング（81,017 bytes）。

### 変更

- `src/main/java/jp/splatoon/WeaponType.java`: 全 181 武器定義＋カテゴリ索引＋旧 12 武器 ID エイリアス。
- `src/main/java/jp/splatoon/SubWeapon.java`: 全 14 サブウェポン定義＋モデル ID＋挙動種別。
- `src/main/java/jp/splatoon/SpecialType.java`: 全 19 スペシャルウェポン定義＋モデル ID。
- `src/main/java/jp/splatoon/Weapons.java`: `item_model` 適用、メイン/サブ/スペシャル/カテゴリアイコン生成および判定。
- `src/main/java/jp/splatoon/Loadout.java`: デフォルト武器を `WeaponType.DEFAULT`（`SPLATTERSHOT`）へ変更。
- `src/main/java/jp/splatoon/LoadoutManager.java`: 12 カテゴリ選択 GUI + ページ送り武器選択 GUI（28 件/ページ）。
- `src/main/java/jp/splatoon/Combat.java`: 全 181 武器対応、長押し自動連射、全 14 サブウェポン実装。
- `src/main/java/jp/splatoon/Match.java`: 全 19 スペシャルウェポン実装、スロット 2 状態自動更新。
- `src/main/java/jp/splatoon/PlayerSession.java`: 試合中ホットバー 3 スロット（メイン / サブ / スペシャル）配布と更新。
- `src/main/java/jp/splatoon/GameListener.java`: 3 スロットクリック・ArmSwing 対応、長押し 3D アニメーション対応、Java 参加時パック送信。
- `src/main/java/jp/splatoon/BedrockSupport.java`: Floodgate API + Geyser API の両対応と遅延再チェック。
- `src/main/java/jp/splatoon/Settings.java` / `src/main/resources/config.yml`: `resource-pack.*` 設定群を追加。
- `src/main/java/jp/splatoon/SplatoonPlugin.java`: `ResourcePackManager` 初期化・リロード・停止、20 tick 後の `bedrock.refresh()`。
- `src/main/java/jp/splatoon/SplatoonCommand.java`: `/splatoon weapon [武器ID]`、`/splatoon pack [apply|info|sync]` とタブ補完を追加。
- `src/main/java/jp/splatoon/PanelManager.java`: 遊び方ガイドを 3 スロット操作・長押し連射対応に更新。
- `src/main/resources/plugin.yml`: `loadbefore: [Geyser-Spigot]`、`softdepend: [Citizens, floodgate]` に変更。
- `README.md`: 全 181 武器・14 サブ・19 スペシャル、3D パック、GeyserMC 自動連携、新コマンド・設定を反映。

---

## 作業途中のコードの所在と状態

- 作業途中の未完成コードはなし。
- 生成・検証スクリプトは会話スクラッチ領域に保管（プロジェクト外）:
  - `C:\Users\tokyo\.gemini\antigravity\brain\a28bad3d-a981-464c-8654-4981b8bd8e40\scratch\generate_splatoon_data.py`
  - `C:\Users\tokyo\.gemini\antigravity\brain\a28bad3d-a981-464c-8654-4981b8bd8e40\scratch\add_custom_hud_font.py`
  - `C:\Users\tokyo\.gemini\antigravity\brain\a28bad3d-a981-464c-8654-4981b8bd8e40\scratch\add_ink_slab_stairs_assets.py`
  - `C:\Users\tokyo\.gemini\antigravity\brain\a28bad3d-a981-464c-8654-4981b8bd8e40\scratch\verify_server.py`
  - `C:\Users\tokyo\.gemini\antigravity\brain\a28bad3d-a981-464c-8654-4981b8bd8e40\scratch\selftest\`
- 検証サーバー: `C:\Users\tokyo\AppData\Local\Temp\opencode\servertest2\`（一時テストプラグイン `SplatoonSelfTest.jar` は削除済み、サーバー停止済み）。

---

## 既知のバグ・エラー

- ビルド・起動・Geyser v2 登録・Bedrock パックロード・HTTP 配信・214 アイテム生成でエラーは確認されていない。
- 既知の注意点（運用・環境依存）:
  - Paper 26.1.2 サーバーに Geyser 2.12.1（Java 26.3 基準）を導入した場合、Geyser 起動時に ViaVersion 推奨の警告が出る。実運用で最新 Bedrock クライアントを受け入れる場合は ViaVersion を併用するか Paper を Geyser 対応版に合わせること。
  - 内蔵 HTTP サーバー（既定 TCP 28080）を外部プレイヤーから利用するには、ファイアウォール／ルーターで該当ポートを開放するか、`resource-pack.url` に外部 Web URL を設定すること。

---

## 重要な設計上の判断とその理由

- **ベースアイテムを `Material.BRUSH` に統一**: 提供された Java パックの `variants-cit` および全 214 アイテムの `minecraft:using_item` アニメーションが右クリック長押し（使用状態）を前提としているため。これにより Java で発射・チャージ・振り・傘開閉アニメーションが動作し、Geyser v2 マッピングも `"minecraft:brush"` の 1 キーへ 214 件を重複なく綺麗に登録できる。
- **`loadbefore: [Geyser-Spigot]` による初回起動自動同期**: Geyser は `onEnable` 時に `custom_mappings/` と `packs/` を読み込むため、Splatoon を先に起動して同期配置することで、管理者が手動コピーや再起動を繰り返さずに初回起動から全 214 モデルが有効になる。`softdepend` と併用すると循環依存警告になるため、`Geyser-Spigot` は `loadbefore` に置き、`BedrockSupport` が遅延リフレクションで `GeyserApi` を取得する構成にした。
- **Java パックの純粋バニラテクスチャから Bedrock 3D パックを自動生成**: 40 種のバニラブロックを 128×80 の質感テクスチャアトラスにまとめ、全 214 モデルのキューブ＆回転を Bedrock 1.16.0 ジオメトリ + Attachables へ変換しつつ、3D ソフトウェアラスタライザで 32×32 PNG アイコンも生成。追加依存なしで 563KB の軽量 Bedrock パックを実現した。
- **ホットバー 3 スロット構成**: Bedrock（スマホ / Switch 等）ではオフハンド持ち替え（F）やスニーク同時押しが難しいため、スロット 0=メイン / 1=サブ / 2=スペシャルを配布し、全 214 モデルを実際に手持ち表示しつつ快適に操作できるようにした。

---

## ビルド・テスト結果

### ビルド

- コマンド: `$env:JAVA_HOME='C:\Users\tokyo\AppData\Local\Programs\Eclipse Adoptium\jdk-25.0.4.101-hotspot'; mvn -o -B -DskipTests clean package`
- 結果: **BUILD SUCCESS**（9.927s）
- 成果物: `target/Splatoon-1.0.0.jar`（3,937,654 bytes、ソース 41 ファイル＋同梱 4 パック。バリアブロック等の既定非塗装保護強化・クリエイティブ等の広場イカ化無効化・しゃがみ連打ブロック貫通修正済み）＋ GitHub 公開用 `github-packs/`（`Splatoon-Java-Pack.zip`, `Splatoon-Java-Ink-Pack.zip`, `Splatoon-Bedrock-Pack.zip`, `splatoon_weapons.json`, `README.txt`）
- 分離パック＆3D イカモデル整合性検証（`ALL_SPLIT_PACK_CHECKS=PASS`）:
  - `packs/splatoon-java-pack.zip`（常時適用・基本パック）: 4,697,248 bytes、2,020 ファイル、SHA-1 `3dce1fcaf0698cf8d6211cf6366aeb51ccb2a3c5`（バニラブロック上書き 0 件・47 HUD プロバイダ・全 12 色 3D イカモデル検証済み）
  - `packs/splatoon-java-ink-pack.zip`（試合中限定インクパック）: 35,119 bytes、109 ファイル、SHA-1 `0dc61e84a5b2f8cd512555ee4b36458d9aa219a9`（`min_format: 84`・全 12 色 PNG・72 モデル・24 ブロックステート＋階段各 40 バリアント検証済み）
  - `packs/splatoon-bedrock-pack.zip`（Bedrock 基本パック）: 589,615 bytes、700 ファイル、SHA-1 `2dc7b3fd5c75cf73d569f3cd90c7e2e24bb26f62`（バニラブロック上書き 0 件・全 12 色 3D イカジオメトリ/Attachable/アイコン検証済み）
  - `packs/splatoon_weapons_geyser_v2.json`: 226 アイテム（214 武器＋12 色 3D イカ）検証済み

### 実サーバーテスト補足（広場イカ化〜即死エリア・GitHub リソパ対応追加後）

- 一時テストサーバー（`C:\Users\tokyo\AppData\Local\Temp\opencode\servertest2`）が OS 側で消去されていたため、広場イカ化以降の追加機能についての再起動実サーバーテストは未実施。直前ビルドまでの 17 スイートは下記どおり全合格済み。

### パック整合性検証

- Java パック（1,973 ファイル＝元 1,936＋`hud.json`＋36 HUD PNG スプライト）・Bedrock 3D パック（214 ジオメトリ / 214 Attachables / 214 レンダリング済み 32×32 PNG アイコン）・Geyser v2 JSON（214 定義）の 1 対 1 整合性チェック: **214/214 ALL PASS**。

### 実サーバー統合検証（Paper 26.1.2 + Geyser-Spigot 2.12.1-b1313 + Floodgate 2.2.5 + WorldGuard 7.0.18 + WorldEdit 7.4.6 + Citizens 2.0.44）

- 初回起動時の自動同期: `Splatoon` が `Geyser-Spigot` より先に起動し、`plugins/Geyser-Spigot/custom_mappings/splatoon_weapons.json`（81,017 bytes）と `plugins/Geyser-Spigot/packs/Splatoon-Bedrock-Pack.zip`（563,038 bytes）を自動同期。
- Geyser 起動ログ: `[Geyser-Spigot] Registered 215 custom items`（エラー・警告ゼロ）。
- HTTP 配信検証: `GET http://127.0.0.1:28080/Splatoon-Java-Pack.zip` → HTTP 200、4,669,452 bytes、SHA-1 `56e6cfe5f47c49f714b11fae051efaa972c40b4a`、ZIP 1,973 ファイル有効。
- RCON 検証: `/splatoon pack info`、`/splatoon status`、`/splatoon arena info`、`/splatoon top`、`/splatoon top rank`、`/splatoon ui`（`hub` 登録確認）、`/splatoon wand list`（`teststage` 設定確認）、`/geyser version` すべて正常応答。
- ランタイム 17 スイート統合テスト（`SplatoonSelfTest`）:
  - 181 メイン / 14 サブ / 19 スペシャル / 12 カテゴリ数・分類・`item_model`・PDC 往復・メニューアイコン・旧 12 武器互換: PASS
  - Geyser ランタイム `Registries.RESOURCE_PACKS` に `Splatoon 3 Weapons 3D Pack` ロード確認（`count=2 foundSplatoonBedrockPack=true`）: PASS
  - Geyser ランタイム `Registries.ITEMS`（`minecraft:brush`）に **214/214** カスタムモデル登録確認: PASS
  - `ResourcePackManager` 同期状態 + `BedrockSupport`（Geyser API & Floodgate API 検出）: PASS
  - `Udemae` 全 61 段階（`C-`〜`S+50`）昇格チェーン・パース・昇格戦フラグ検証: PASS
  - `RankManager` EXP → Lv.99 → ★1 プレステージ、`C+` 上限到達での昇格戦自動突入、リーダーボード、`ranks.yml` 保存＆リロード復元検証: PASS
  - `CustomHud` Bitmap Font (`splatoon:hud`) ロゴ＆全ティアウデマエアイコン・Bedrock PUA 非混入・`Splatoon-Java-Pack.zip` 内 `hud.json` & 36 HUD スプライト検証: PASS
  - `CrossPlatformUi` Floodgate Cumulus 検出・Paper 26.1.2 `buildJavaMenuDialog` / `buildJavaFormDialog` & Cumulus `buildBedrockSimpleForm` / `buildBedrockCustomForm` 全 4 フォーム構築検証: PASS
  - `SplatoonUiManager` `plugins/Splatoon/ui/custom_menus.json` 自動生成＆`hub` メニュー読み込み検証: PASS
  - `TacticalMapRenderer` & `Arena` 戦況マップアイテム生成・レンダラー装着・`mapCell`・`safeLandingLocation`・`clearCeilingY`・Super Jump ギア／ビーコン仕様検証: PASS
  - `WeaponType` 全 181 武器明示的必要ランク・カテゴリ別昇順ソート・主要 11 カテゴリ Lv.1 初期ブキ・クマサン印 Lv.35〜50・`newlyUnlocked`・ロック表示 `🔒` 検証: PASS
  - `PaintWandManager` & `Stage` / `Arena` 専用ワンド生成・判定・塗れない指定→即時無効化・塗れる指定上書き→即時有効化・`stages.yml` 保存＆リロード往復・解除検証: PASS
  - 合計: **`passed=17 failed=0`**
- 検証サーバーは正常停止（exit code 0）、一時テストプラグイン削除済み、`JavaProcs=0` を確認。

---

## 次に実行すべき作業と優先順位

1. **本番サーバーへの導入**: `target/Splatoon-1.0.0.jar` を `plugins/` に入れ、TCP 28080（Java パック HTTP 配信用、または `resource-pack.url` を外部設定）と UDP/TCP 19132（GeyserMC 用）を開放して起動。
2. **Java / Bedrock 実機クライアントでの視覚・操作確認**: 実際に Java 版と Bedrock 版（スマホ / PC / Switch 等）から接続し、一人称/三人称の 3D 武器表示位置・スケール・メニューアイコン・長押し射撃を確認。必要があれば `generate_splatoon_data.py` の `hold_anim` 値（position / rotation / scale）を微調整して再生成・再ビルド。
3. **実運用ワールドでのステージ登録**: `/rg define` → `/splatoon stage create` → `stage spawn` → `stage save`。

---

## 開発再開に必要なコマンド

```powershell
# モデルパック・WeaponType・Bedrockパック・Geyserマッピングの再生成
py 'C:\Users\tokyo\.gemini\antigravity\brain\a28bad3d-a981-464c-8654-4981b8bd8e40\scratch\generate_splatoon_data.py'
# Java パックへ Bitmap Font HUD スプライトを再注入（generate_splatoon_data.py 実行後に必須）
py 'C:\Users\tokyo\.gemini\antigravity\brain\a28bad3d-a981-464c-8654-4981b8bd8e40\scratch\add_custom_hud_font.py'
# Java / Bedrock 両パックへインク用ハーフ・階段テクスチャ＆モデルを再注入
py 'C:\Users\tokyo\.gemini\antigravity\brain\a28bad3d-a981-464c-8654-4981b8bd8e40\scratch\add_ink_slab_stairs_assets.py'

# ビルド（JDK 25 を指定）
$env:JAVA_HOME='C:\Users\tokyo\AppData\Local\Programs\Eclipse Adoptium\jdk-25.0.4.101-hotspot'
Set-Location 'C:\Users\tokyo\Documents\デフォルトプロジェクト'
mvn -o -B -DskipTests clean package

# 実サーバー検証（Paper + Geyser + HTTP + RCON 自動チェック）
py 'C:\Users\tokyo\.gemini\antigravity\brain\a28bad3d-a981-464c-8654-4981b8bd8e40\scratch\verify_server.py'
```

---

## 維持すべき既存仕様

- Paper 26.1.2 / Java 25、`api-version: '26.1.2'`。
- `plugin.yml` は `depend: [WorldGuard]`、`softdepend: [Citizens, floodgate]`、`loadbefore: [Geyser-Spigot]`。
- 最大 4v4（`game.team-size` 1〜4、`max-players` は `team-size * 2` 以下）。
- キュー → 試合 → 結果 → ハブ復帰の流れ、試合前状態の保存・復元。
- 26 ギア・Ability Doubler・3 セット保存・旧 12 武器 ID 互換。
- WorldGuard ステージ登録・スナップショット保存 / 自動リセット / 自動ローテーション、未選択時は組み込みアリーナへフォールバック。
- ステージモードではワールドのゲームルールを変更しない。
- UI・コマンド・README は日本語。

---

## Git の状態と未コミットの変更

- リモートリポジトリ: `origin` = `https://github.com/MONAKASERVER/Splatoon.git`（ブランチ `main`、GitHub 上では `PRIVATE`）
- ビルド成果物 `target/` は `.gitignore` で除外し、GitHub Release `v1.0.0` に `Splatoon-1.0.0.jar`・`Splatoon-Java-Pack.zip`・`Splatoon-Bedrock-Pack.zip`・`splatoon_weapons.json` を添付済み。
- GitHub 公開用パック一式はリポジトリ内 `github-packs/` にも同梱済み。
