Splatoon 3 リソースパック（GitHub 公開用ファイル一式）
======================================================

以下の 3 ファイルを GitHub の Release（推奨）または公開リポジトリへアップロードしてください。

1. Splatoon-Java-Pack.zip      (Java 版 26.1.2 用 / 4,708,443 bytes)
   SHA-1: 659c8b37221e837c6a12903dac01dc4cb628e14b

2. Splatoon-Bedrock-Pack.zip   (Bedrock / GeyserMC 用 / 568,301 bytes)
   SHA-1: e7bcde5104218f51fc48263525024a5f43b1a9a8

3. splatoon_weapons.json       (GeyserMC v2 custom_mappings)

--- 設定方法（Java 版パックを GitHub から読み込む）---

方法 A: ゲーム内コマンド（おすすめ・自動 SHA-1 取得）
  /splatoon pack url https://github.com/<ユーザー名>/<リポ名>/releases/download/<タグ>/Splatoon-Java-Pack.zip

方法 B: plugins/Splatoon/config.yml を直接編集
  resource-pack:
    enabled: true
    url: "https://github.com/<ユーザー名>/<リポ名>/releases/download/<タグ>/Splatoon-Java-Pack.zip"
    sha1: "659c8b37221e837c6a12903dac01dc4cb628e14b"   # 空欄でも起動時に自動取得します
    auto-fetch-sha1: true
    # Bedrock パックも GitHub から自動更新したい場合（空欄なら JAR 同梱版を Geyser へ自動同期）
    bedrock-url: "https://github.com/<ユーザー名>/<リポ名>/releases/download/<タグ>/Splatoon-Bedrock-Pack.zip"

※ github.com/.../blob/main/... の URL をそのまま貼っても自動で raw.githubusercontent.com へ変換されます。
※ パックを GitHub 側で更新した後は /splatoon pack fetch で最新 SHA-1 と Bedrock パックを再取得できます。
