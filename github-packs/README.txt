Splatoon 3 リソースパック（GitHub 公開用ファイル一式）
======================================================

通常建築（ハブ・街・広場）のブロックへインクが上書きされないよう、
「常時適用の基本パック」と「試合中だけ自動適用されるインクパック」に分離しています。

以下の 4 ファイルを同じ GitHub Release（推奨）または同じフォルダへアップロードしてください。

1. Splatoon-Java-Pack.zip      (Java 版 26.1.2 常時適用・武器3D＆HUDのみ / 4,673,284 bytes)
   SHA-1: a5dbc67f0dd7671dd6971762aab2fc7410cc3f97
   ※ バニラブロックの上書きゼロ（通常建築に影響しません）

2. Splatoon-Java-Ink-Pack.zip  (Java 版 26.1.2 試合中限定インクパック / 35,119 bytes)
   SHA-1: 0dc61e84a5b2f8cd512555ee4b36458d9aa219a9
   ※ 試合開始時に addResourcePack で自動重ね掛け、試合終了時に removeResourcePack で即解除

3. Splatoon-Bedrock-Pack.zip   (Bedrock / GeyserMC 用 武器3D＆アイコン / 563,038 bytes)
   SHA-1: 7051bbc2d86318cbc619d578db3956cfea64cb66
   ※ バニラブロックの上書きゼロ（通常建築に影響しません）

4. splatoon_weapons.json       (GeyserMC v2 custom_mappings)

--- 設定方法 ---
  /splatoon pack url https://github.com/<ユーザー>/<リポ>/releases/download/<タグ>/Splatoon-Java-Pack.zip

※ 同じリリース／フォルダに Splatoon-Java-Ink-Pack.zip を置いておけば、
   ink-url を書かなくても自動で検出して試合中のみ適用・終了時即解除されます！
