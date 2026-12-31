<img src="docs/icon.svg" width="96" alt="Stocks icon" align="right">
<br/>

# Stocks

A stock watchlist with line charts for the [Mudita Kompakt](https://mudita.com/), designed for its E Ink screen: black on white, no animation, and it keeps what it has loaded for reading offline.

Stocks is an independent project. It is not made by, affiliated with or endorsed by OpenBB or Mudita. Data may be delayed and is for information only, not for trading decisions.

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

- A watchlist of up to 50 stocks and ETFs, in your own order, each with its price, the day's change and a small chart.
- A page per stock with a line chart over a day, a week, a month, three months, the year to date, a year or five years, and a table of the day's and the year's figures.
- Search by symbol or name through an OpenBB Platform API server entered under Settings > OpenBB server (provider yfinance). The server URL is empty by default.
- Settings > ETFs fills the watchlist with up to 50 top holdings from the OpenBB ETF holdings endpoint. The server needs an FMP API key for ETF search and holdings; the free FMP plan allows about 250 calls/day and only a limited symbol set, so ETF search and holdings may still be limited.
- Offline first: the last prices and charts stay on the phone.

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

## Licence

[MIT License](LICENSE). Built with Mudita's [Mindful Design](https://github.com/mudita/MMD) library (Apache-2.0). Market data from a self-hosted OpenBB Platform API server.
