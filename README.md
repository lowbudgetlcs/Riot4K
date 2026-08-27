# Riot4K

[![Build](https://github.com/lowbudgetlcs/Riot4K/actions/workflows/build.yml/badge.svg)](https://github.com/lowbudgetlcs/Riot4K/actions/workflows/build.yml)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

**One Riot Games API client for every platform you ship.**

Riot4K is a Kotlin Multiplatform SDK built for *consistency*, *throughput*, and
*correctness*: the same client, the same rate limiter, and the same typed results
on the JVM, Android, iOS, macOS, Linux, and JavaScript — with idiomatic surfaces
for Kotlin, Java, TypeScript, and Swift.

## Why Riot4K

- **Write once, run everywhere.** Your match-history logic shouldn't behave one
  way in the backend and another way in the app. One codebase serves your
  server, your website, and your mobile apps — no more stitching together
  per-language API clients of varying quality.
- **Rate limiting that just works.** Riot4K learns your app and per-method
  limits live from Riot's response headers and enforces both tiers with
  sliding-window buckets. Choose the *burst* preset for latency or *throughput*
  for sustained load; `Retry-After` is always honored. Your key stays healthy
  under fire.
- **Errors are values, in every language.** A missing player is `NotFound`, not
  an exception. Results arrive as a sealed type in Kotlin, a pattern-matchable
  value in Java, a discriminated union in TypeScript, and an exhaustively
  switchable enum in Swift — the compiler makes sure you handled every case.
- **Built for production.** Only 429s, 5xx and transport errors are retried;
  everything else fails fast and typed. The public API is compiler-enforced
  explicit, every release is binary-compatibility-checked, and the whole
  codebase passes a zero-warning lint gate.
- **Proven in every language, on every change.** A cross-language contract
  suite runs the same scenarios through the real HTTP engines — OkHttp, Darwin,
  Node — from Kotlin, Java, TypeScript, and Swift test suites on every pull
  request. If a binding would break, CI knows before you do.
- **Coroutine-first.** Suspend functions end to end, safe to hammer from
  thousands of concurrent coroutines — they surface as `CompletableFuture` in
  Java, `Promise` in JS, and `async` in Swift.

## Who it's for

- Teams running a **stack**, not a script: a JVM backend, a web frontend, and
  mobile apps that should all see identical Riot data semantics.
- **High-traffic tools** — stats sites, tournament platforms, coaching apps —
  that need to squeeze a rate limit without tripping it.
- Anyone who wants Riot API plumbing to be **someone else's problem**, so they
  can focus on what to do with the data.

## Performance

The throughput of any Riot API client is bounded by one thing: **how fully it
spends your rate limit without tripping it**. Riot4K's limiter is built to hit
that ceiling — it learns your app and per-method limits from live response
headers, tracks every window with sliding-window buckets, and ships two tuned
presets: *burst* (spend up to 99% of a window immediately, for latency-critical
lookups) and *throughput* (pace requests evenly, for sustained pipelines that
must never see a 429).

Under the hood every call is non-blocking end to end: a coroutine core over
OkHttp, Darwin, and Node engines means thousands of concurrent in-flight
lookups cost a handful of threads — including through the Java
`CompletableFuture` surface, which fronts the same non-blocking core rather
than a thread-per-request pool. There is no mandatory caching pipeline or
per-call indirection between your code and the wire: a request is a routed,
rate-limited HTTP call and a typed decode, nothing more.

## Usage

### Kotlin

```kotlin
val riot4k = Riot4K.create(apiKey)

when (val account = riot4k.accountV1().getByRiotId(RegionalRoute.AMERICAS, "gameName", "tagLine")) {
    is RiotResult.Success -> println("puuid: ${account.data.puuid}")
    is RiotResult.NotFound -> println("No such riot ID")
    is RiotResult.Failure -> println("Request failed with status ${account.statusCode}")
}
```

### Java

Every endpoint has a `CompletableFuture` variant on `Riot4KAsync`; results stay
typed values you can pattern-match. See [`samples/languages/java`](samples/languages/java).

```java
try (var riot4k = Riot4KAsync.create(apiKey)) {
    var result = riot4k.accountV1().getByRiotIdAsync(RegionalRoute.AMERICAS, "gameName", "tagLine").join();
    if (result instanceof RiotResult.Success<AccountDto> success) {
        System.out.println(success.getData().getPuuid());
    }
}
```

### TypeScript / JavaScript

`@lowbudgetlcs/riot4k` wraps the Kotlin/JS build in a TypeScript-first facade:
every DTO is a plain interface, routes are string-literal unions, and results
are a discriminated union — `result.data` is only reachable after narrowing.
See [`samples/languages/typescript`](samples/languages/typescript).

```ts
import { Riot4K } from "@lowbudgetlcs/riot4k";

const riot4k = new Riot4K(apiKey);
const result = await riot4k.accountV1().getByRiotId("AMERICAS", "gameName", "tagLine");
if (result.type === "success") console.log(result.data.puuid);
riot4k.close();
```

### Swift

Add the package via Swift Package Manager (see Installation) or build the
XCFramework yourself with `./gradlew :riot4k-api:assembleRiot4KSDKReleaseXCFramework`;
suspend functions import as `async`, and results switch exhaustively. See
[`samples/languages/swift`](samples/languages/swift).

```swift
let result = try await riot4k.accountV1().getByRiotId(route: .americas, gameName: "gameName", tagLine: "tagLine")
switch onEnum(of: result) {
case .success(let success): print(success.data)
case .notFound: print("No such riot ID")
case .failure(let failure): print(failure.message)
}
```

Complete, tested example projects for all eight platforms live in
[`samples/`](samples/README.md).

## Installation

Riot4K is in **early development**: the first release is `v0.1.0` and lands
on Maven Central, npm, and GitHub Releases at once. Until then, consume it from
source (`includeBuild`, as the [samples](samples/README.md) do) or watch the
repo for the tag.

**Gradle (Kotlin, Java, Android, multiplatform)**

```kotlin
dependencies {
    implementation("com.lowbudgetlcs:riot4k-api:0.1.0")
}
```

**npm (TypeScript / JavaScript, Node 20+ and browsers)**

```sh
npm install @lowbudgetlcs/riot4k
```

**Swift Package Manager (iOS 15+, macOS 12+)**

Add `https://github.com/lowbudgetlcs/Riot4K` as a package dependency in Xcode,
or in `Package.swift`:

```swift
.package(url: "https://github.com/lowbudgetlcs/Riot4K", from: "0.1.0")
```

CocoaPods and Carthage are not supported (CocoaPods trunk goes read-only in
December 2026; Carthage is unmaintained).

## Compatibility

Every endpoint in Riot's API reference is available on every platform. The
models, endpoints, and Java/JavaScript facades are generated from
[riotapi-schema](https://github.com/MingweiSamuel/riotapi-schema) (vendored in
[`schema/`](schema)); run `./gradlew generateRiotApi` after updating it.

| API Endpoint | Game | Methods | JVM | Android | iOS | macOS | Linux | JS |
| ------------ | ---- | ------: | --- | ------- | --- | ----- | ----- | -- |
| `account-v1` | Riot Account | 5 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `champion-mastery-v4` | League of Legends | 4 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `champion-v3` | League of Legends | 1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `clash-v1` | League of Legends | 5 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `league-exp-v4` | League of Legends | 1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `league-v4` | League of Legends | 5 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `lol-challenges-v1` | League of Legends | 6 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `lol-rso-match-v1` | League of Legends | 3 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `lol-status-v4` | League of Legends | 1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `lor-deck-v1` | Legends of Runeterra | 2 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `lor-inventory-v1` | Legends of Runeterra | 1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `lor-match-v1` | Legends of Runeterra | 2 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `lor-ranked-v1` | Legends of Runeterra | 1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `lor-status-v1` | Legends of Runeterra | 1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `match-v5` | League of Legends | 4 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `riftbound-content-v1` | Riftbound | 1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `spectator-tft-v5` | Teamfight Tactics | 1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `spectator-v5` | League of Legends | 1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `summoner-v4` | League of Legends | 2 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `tft-league-v1` | Teamfight Tactics | 6 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `tft-match-v1` | Teamfight Tactics | 2 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `tft-status-v1` | Teamfight Tactics | 1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `tft-summoner-v1` | Teamfight Tactics | 2 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `tournament-stub-v5` | League of Legends | 5 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `tournament-v5` | League of Legends | 7 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `val-console-match-v1` | Valorant | 3 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `val-console-ranked-v1` | Valorant | 1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `val-content-v1` | Valorant | 1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `val-match-v1` | Valorant | 3 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `val-ranked-v1` | Valorant | 1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `val-status-v1` | Valorant | 1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |

## Disclaimer

Riot4K is in early development — expect the API to evolve between releases.

Riot4K isn't endorsed by Riot Games and doesn't reflect the views or opinions of
Riot Games or anyone officially involved in producing or managing Riot Games
properties. Riot Games, and all associated properties are trademarks or
registered trademarks of Riot Games, Inc.
