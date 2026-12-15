# Tenki no Kotae （天気のこたえ）

天気のこたえ helps you decide what to wear and carry, from the time you leave home until you return. Home shows the advice first. Open the details for temperatures, hourly forecasts and pressure trends.

## Features

- Advice on clothing, an extra layer, rain protection and sunscreen for your outing
- Configurable departure and return hours, including returns after midnight (default 07:00–22:00)
- A shared day selection on Home and Details. At 19:00, a standard daytime outing switches to tomorrow when its forecast is available. An overnight outing stays on its departure date until the return hour.
- Apparent temperature compared with the same hours at the same place on the previous day, when data is available
- Animated sky that reflects the time of day and the weather
- "Today's person": a character whose outfit changes with the forecast,
  composed from layered parts (outfits, umbrella, cap, knit hat, parasol and
  muffler, driven by the weather). Rain keeps the day's
  clothes and adds the umbrella; the cap is for UV 6 to under 8 without a rain
  umbrella, and the parasol replaces it from UV 8. A chosen muffler pattern
  shows only on days cold enough for a muffler.
- Today's person feels the weather first: only the strongest state shows in the
  face, gesture and hair — pressure notice, wind of 10 m/s or more, umbrella
  needed, a day-over-day feel change of 6 °C or more (colder or warmer), extreme
  heat or cold, otherwise a plain face. Hairstyles follow the weather and are no
  longer picked by hand.
- Dress-up: the weather decides the shape of the clothes; you choose only the
  colour and pattern of the outermost garment (standard or four presets) and the
  muffler. Choices are compared as pictures, and the preview is drawn exactly as
  Home draws today's person.
- A resizable home screen widget with the outing date and forecast acquisition time. Installed widgets share a network-constrained refresh every three hours.
- A hidden appearance test screen for development (long-press the version line at
  the bottom of Settings) to preview outfit, head, face, neck and held-item parts.
  It does not cover the weather mood states
- Data: Open-Meteo, with automatic fallback to MET Norway

## Tech

- Android, Kotlin, plain Views (no Compose)
- Package: `com.taigashinohara.tenkinokotae`

## License

MIT — see [LICENSE](LICENSE).

## 署名

- このアプリ専用の鍵があるときは、その鍵で署名する（2026-12-04 に Template と共通の鍵から切り替え）。
- 証明書 SHA-256： `e58a26fcc28fb2a2a9f934705fb9d8a457d78cb5b3a66d618691ab94ea0a967b`
- 正本は 1Password の `Developer` 保管庫「tenki-no-kotae / Android署名 / 現役」。`.local/tenkinokotae.keystore` と `.local/signing.properties` はその作業用コピーで、Git には含めない。
- その2つが揃っているとき、鍵の指紋が違うとビルドは失敗する（`app/build.gradle.kts`）。今までどおり、専用の鍵で署名した版の上に、同じ鍵の更新を入れられる。
- 鍵ファイルが無い機械では、ビルドを止めずに Android 標準のデバッグ用の鍵へ切り替える。テストや画面の確認はできる。ただしその鍵は機械ごとに違うので、専用の鍵で入れたアプリの上には入らない。そのときは一度アンインストールする（端末の設定とデータは消える）。
- 切り替え前の版が入った端末には上書きできないため、一度アンインストールする（端末の設定とデータは消える）。

## 地域

初回起動では、予報を出す前に47都道府県の県庁所在地から地域を選ぶ。位置情報は使わない。一度選んだ地域は保存され、次からはその街の予報が開く。ホーム上部の地域名から変えられる。
