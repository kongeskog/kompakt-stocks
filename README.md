<img src="docs/icon.svg" width="96" alt="Stocks icon" align="right">
<br/>

# Stocks

A stock watchlist with line charts for the [Mudita Kompakt](https://mudita.com/), designed for its E Ink screen: black on white, no animation, and it keeps what it has loaded for reading offline.

Stocks is an independent project. It is not made by, affiliated with or endorsed by Alpaca or Mudita. Prices are delayed by 15 minutes and are for information only, not for trading decisions.

<p>
  <img src="docs/screenshots/watchlist.png" width="240" alt="Watchlist">
  <img src="docs/screenshots/chart.png" width="240" alt="Chart for one stock">
  <img src="docs/screenshots/stats.png" width="240" alt="Stats for one stock">
</p>
<p>
  <img src="docs/screenshots/search.png" width="240" alt="Search">
  <img src="docs/screenshots/settings.png" width="240" alt="Settings">
</p>

## What it does

- A watchlist of up to 50 US stocks and ETFs, in your own order, each with its price, the day's change and a small chart.
- A page per stock with a line chart over a day, a week, a month, three months, the year to date, a year or five years, and a table of the day's and the year's figures.
- Search by symbol or name.
- Offline first: the last prices and charts stay on the phone.

## You need an Alpaca key

Prices come from [Alpaca](https://alpaca.markets/). The released APK has no keys in it, so:

1. Make a free Alpaca account and create **paper trading** API keys. Stocks only reads market data, so paper keys are all it needs; don't use live trading keys.
2. In Stocks, tap the gear, then **Alpaca**, and enter the key and the secret.

The keys are kept in the app's private storage on the phone.

## Install

Download the APK from the [latest release](../../releases/latest), then:

```
adb install Stocks-1.0.0.apk
```

## Building

```
gradle assembleRelease
```

Needs JDK 17 and Android SDK 35 with build-tools 34. Without a `keystore.properties` (see `keystore.properties.example`), builds are signed with the debug key. Unit tests: `gradle testReleaseUnitTest`.

To build keys in, so the app works without the setting, put them in `local.properties`, which is not tracked:

```
alpaca.key=...
alpaca.secret=...
finnhub.key=...
```

The optional [Finnhub](https://finnhub.io/) key adds company fundamentals; there is no setting for it yet. **Don't share an APK built that way**: it contains your keys. `gradle assembleRelease -PnoKey` leaves them out even when they are set.

## Licence

[Apache License 2.0](LICENSE). Built with Mudita's [Mindful Design](https://github.com/mudita/MMD) library (Apache-2.0).
