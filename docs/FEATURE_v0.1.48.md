# v0.1.48（versionCode 49）— 最新化＋版上げ交付

本人の指示「最新にしてapkをだして」による交付。Mac 側（Codex）の PR #17 を取り込み、版上げのみを行った。

## 取り込んだ変更（PR #17 codex/home-polish、3706765 → ff75f10）

- `1953100` ホームの見た目を手直し（デザインレビュー反映、正本 docs/FIX_home_polish.md）
  1. 「不要」の答えを静かに：傘が不要／日焼け止め不要のとき、答えカードのアイコンと答えを補助色にする（`quiet`）
  2. ラベルの折り返し：「帰宅までの雨傘」に BALANCED＋文節区切りを適用し、1字落ちを解消
  3. 地点を押せる形に：「大阪 ▾」を設定の地点チップと同じ面・縁のピルに
  4. ヘッダーと範囲行の間に 8dp の余白（高さ予算にも同量を加算）
- `441e025` 地点ピルを面のある背景に変更（実機で ghost 面が見えなかったため）＋ゴールデン再記録
- `ff75f10` Merge PR #17
- 変更ファイル：MainActivity.kt、docs/FIX_home_polish.md、ゴールデン14枚（home*.png、detail.png、detail_days.png、Mac で再記録）

## 版上げ

- versionName 0.1.47 → 0.1.48／versionCode 48 → 49（app/build.gradle.kts）
- 設定フッター「天気のこたえ v0.1.48（プロトタイプ）」へ追随（MainActivity.kt）

## 検証

- テスト（tools/run-unit-tests.sh verify フルスイート）：212件中22件失敗、すべてスクリーンショット比較
  - 既知の環境差（従来分）11件：PersonFigureScreenshotTest 10件＋DressUpTest.bareHeads 1件
  - 今回増えた分 11件：ホーム系ゴールデン（home／home_cardfit／home_cardfit_bigfont／home_pressure／home_dusk／home_cloudy／home_rain／home_snow／home_scene_darkui_rain／home_scene_night_rain／home_small）。PR #17 で Mac 再記録されたゴールデンとこの VM（Linux）の描画差。Mac 記録の正本ゴールデンは上書きしない方針のため再記録はしていない
  - 実レンダリング（home_actual.png）は目視確認済み：地点ピル・ラベル折り返し・階層とも正常
  - ロジック系テストは全合格
- ビルド：build.sh（with-build-lock 経由）で assembleRelease。lintVitalAnalyzeRelease は既知の環境要因（android-37.2）のためスキップ
- APK：天気のこたえ_49.apk、署名は従来と同一（専用鍵 .local/tenkinokotae.keystore）で上書きインストール可
