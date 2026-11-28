Splatoon 3 リソースパック（GitHub 公開用ファイル一式）
======================================================

通常建築（ハブ・街・広場）のブロックへインクが上書きされないよう、
「常時適用の基本パック」と「試合中だけ自動適用されるインクパック」に分離しています。
全 12 色のスプラトゥーン3専用 3D イカモデルも基本パックへ同梱済みです。

以下の 4 ファイルを同じ GitHub Release（推奨）または同じフォルダへアップロードしてください。

1. Splatoon-Java-Pack.zip      (Java 版 26.1.2 常時適用・武器214種＋イカ12色3D＋32x32ギア36種＆ギアパワー26種＋HUD / 4,770,324 bytes)
   SHA-1: fd49f249c8dd3663af3bdea24b184adff9387ead
   ※ バニラブロックの上書きゼロ（通常建築に影響しません）

2. Splatoon-Java-Ink-Pack.zip  (Java 版 26.1.2 試合中限定インクパック / 35,119 bytes)
   SHA-1: 0dc61e84a5b2f8cd512555ee4b36458d9aa219a9
   ※ 試合開始時に addResourcePack で自動重ね掛け、試合終了時に removeResourcePack で即解除

3. Splatoon-Bedrock-Pack.zip   (Bedrock / GeyserMC 用 武器214種＋イカ12色3D＆アイコン / 589,615 bytes)
   SHA-1: 2dc7b3fd5c75cf73d569f3cd90c7e2e24bb26f62
   ※ バニラブロックの上書きゼロ（通常建築に影響しません）

4. splatoon_weapons.json       (GeyserMC v2 custom_mappings / 計 226 アイテム)

--- 設定方法 ---
  /splatoon pack url https://github.com/<ユーザー>/<リポ>/releases/download/<タグ>/Splatoon-Java-Pack.zip

※ 同じリリース／フォルダに Splatoon-Java-Ink-Pack.zip を置いておけば、
   ink-url を書かなくても自動で検出して試合中のみ適用・終了時即解除されます！
