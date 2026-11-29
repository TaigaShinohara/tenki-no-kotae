# Tenki no Kotae （天気のこたえ）

天気のこたえ helps you decide what to wear and carry, from the time you leave home until you return. Home shows the advice first. Open the details for temperatures, hourly forecasts and pressure trends.

## Features

- Advice on clothing, an extra layer, rain protection and sunscreen for your outing
- Configurable departure and return hours, including returns after midnight (default 07:00–22:00)
- A shared day selection on Home and Details. At 19:00, a standard daytime outing switches to tomorrow when its forecast is available. An overnight outing stays on its departure date until the return hour.
- Apparent temperature compared with the same hours at the same place on the previous day, when data is available
- Animated sky that reflects the time of day and the weather
- "Today's person": a character whose outfit changes with the forecast,
  composed from layered parts (outfits, umbrella, cap, knit hat, sunglasses,
  parasol, fan, mask, raincoat and more, driven by the weather)
- A resizable home screen widget with the outing date and forecast acquisition time. Installed widgets share a network-constrained refresh every three hours.
- A built-in appearance test screen (Settings) to preview every part combination
- Data: Open-Meteo, with automatic fallback to MET Norway

## Tech

- Android, Kotlin, plain Views (no Compose)
- Package: `com.taigashinohara.tenkinokotae`

## License

MIT — see [LICENSE](LICENSE).
