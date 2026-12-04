# Test audit

Kept by this repo's owning session, per `~/Code/CLAUDE.md`, "Test self-audits". Newest first.




## 2026-12-04: without Posse, and optional plugins (0.4.0, K907)

The owner's direction of 2026-12-04: obey Posse when it's installed, follow `without-posse` when it isn't. All rows are kids' safety or fail-closed promises.

| Promise | Covered by |
| --- | --- |
| A fresh install with no Posse serves nothing, and status says how to turn the map on and how to choose who sees what | unit `SetupTest.theShippedConfigIsOffAndOnlyNeedsItsAddress` (shipped `without-posse` unset); bot no-Posse mode, fresh install (config byte-for-byte as shipped, port not serving, status lines) |
| Without Posse and with `without-posse` unset (or half set), no maps and nobody but the viewer, Multiverse or not | unit `WorldRuleAndPosseStateTest.withoutPosseNothingIsShownUntilBothPartsAreSet`; bot no-Posse mode (an operator in game gets no maps), missing mode |
| `self` shows only the viewer; `everyone` shows every player on the map | unit `playersSelfShowsOnlyTheViewerAndEveryoneShowsAll`; bot no-Posse mode |
| `auto` follows `world-permission` with Multiverse-Core installed and skips it without; `permission` always checks; `everyone` never does | unit `autoWithMultiverseFollowsTheWorldPermission`, `autoWithoutMultiverseSkipsTheWorldCheck`, `permissionAlwaysChecksAndEveryoneNeverDoes`; bot no-Posse mode (Multiverse-Core as a plugins folder, then removed) |
| A `without-posse` value it doesn't know stops the map and is never guessed | unit `SetupTest.aWithoutPosseValueItDoesntKnowStopsTheMapAndIsNeverGuessed`; bot no-Posse mode |
| With Posse installed, `without-posse` is ignored; a Posse that's too old, paused, stopped, installed but not loaded, or erroring means no maps whatever `without-posse` says | unit `withPosseWithoutPosseSettingsAreIgnored`, `anInstalledPosseThatCantAnswerMeansNoMapsWhateverWithoutPosseSays`, `posseStatesInOrder`, `unknownPermissionsOrAFailureMeanNoMap`; bot old Posse mode, section 7 (paused) |
| Every plugin looked up is declared optional and loads first, so Posse is never missed | unit `OptionalPluginsTest`; bot normal run (Posse's jar sorts after BlueMapAuth's) and old Posse run (sorts before), each checking Posse is enabled first |

| A Posse installed but not loaded (jar only, after a failed first start) counts as installed, so no maps | unit `InstalledTest` (four tests) |
| If this machine's addresses can't be listed, the loopback check fails and the map isn't served | unit `BlueMapBindTest.addressesThatCantBeListedStopTheMap` |
| Only a ready Posse lets circles decide who's shown; any other state shows only the viewer, checked per request | unit `onlyAReadyPosseLetsCirclesDecideWhoIsShown`; bot section 7 (paused) |
| Status says when a without-posse choice shows every player or every world's map, and what a server with kids should use | unit `statusWarnsWhenTheChoiceShowsEveryoneOrEveryWorld`; bot no-Posse mode (status after auto without Multiverse-Core) |

Gaps skipped: the real Multiverse-Core jar isn't in the bot run; Multiverse-Core is stood in for by its plugins folder, which the code counts as installed, and the loaded case is the same check through `getPlugin`. Posse installed but failing to load is unit-tested (`posseStatesInOrder`), not run on a server.

## 2026-12-04: the web map behind circles (0.4.0, K907)

All rows are kids' safety or fail-closed promises.

| Promise | Covered by |
| --- | --- |
| A kid in game never sees an adult in another circle in the same world, nor the adult the kid | unit `SnapshotTest.aKidInGameNeverSeesAnAdultFromAnotherCircleInTheSameWorld`; bot section 3 |
| An adult sees only their circle, in game or away; the same world doesn't count | unit `MapServerTest.anAdultSeesBothWorldsButOnlyThemselvesWithNoSharedCircle`, `SnapshotTest.aViewerWhoIsntInGameSeesOnlyTheirCircle`; bot sections 2 and 3 |
| No circles, Posse missing, too old or paused: each viewer sees only themselves, and without a running Posse 0.13.0 nobody gets a map | unit `SnapshotTest.noCirclesSetUpMeansOnlyThemselves`, `WorldRuleAndPosseStateTest`; bot section 3b (no circles), section 7 (paused), missing mode, old Posse mode |
| A stale or future snapshot counts as empty; a failing or unreadable check is a no; a player the snapshot doesn't list is never shown | unit `SnapshotTest` (four tests) |
| A world's map needs both the world permission and home worlds; unknown permissions or an error mean no map | unit `WorldRuleAndPosseStateTest` (three tests); bot section 2, a kid with the End's permission whose home worlds leave it out gets 404 |
| BlueMap listening anywhere but this machine, an unreadable config, or anything answering on another address stops the map, and status says how to fix it without naming an address | unit `BlueMapBindTest` (11 tests), `MapServerTest.aClosedMapAnswers503ToEverythingAndNeverAsksBlueMap`; bot section 6 (config set to every address, written but never loaded into BlueMap, then put back) |

Gaps skipped: the network probe finding a real listener on another address has no bot check, since the test never opens BlueMap to the network; the unit test feeds made-up addresses and a stand-in probe, and checks the real probe against a loopback listener. The 30-second check closing a running map is unit-tested through `MapServer.close`, not on a server. Router and tunnel forwarding can't be seen from the machine.

## 2026-11-24: 0.2.2 check leftovers (0.2.3)

- Promises: a missing foreign flag counts as foreign; a working link signs in even when the site-wide limit is full.
- Covered: `MapServerTest.aPlayerEntryWithNoForeignFlagIsLeftOut`, `aWorkingLinkStillSignsInWhenJunkTriesHaveFilledTheSiteWideLimit`; `RateLimiterTest.failedTriesFillTheSiteWideBudget` rewritten for the new rule.
- Gaps skipped: the proxy and fail-closed bot runs weren't rerun; neither touches the hand-off limit or the foreign flag, and 0.2.2 passed both.

## 2026-11-24: second security review follow-ups (0.2.2)

- Promises: players BlueMap marks foreign are never sent; head pictures only for visible players; any case of "live" is live; real sign-ins don't use up the site-wide limit; bad proxy entries fail at load.
- Covered: `MapServerTest.aPlayerInAnotherWorldIsNeverSentEvenIfReachable`, `anyCaseOfLiveIsTreatedAsLive`, `aPlayerHeadIsOnlyThereForPlayersTheViewerMaySee`; `RateLimiterTest` (3); `ClientAddressTest.aBadTrustedProxyRuleIsRefusedAtLoadNotPerRequest`. Live: mixed-case live and an unseen player's head added to the raw variants.
- Gaps skipped: a live run with hide-different-world off and a player in a world the viewer can't enter. The bot rig has one server's worlds and the unit test feeds BlueMap's exact foreign flag, so the unit test is the stronger check. Infrastructure's fuzz rig covers the raw-request side.

## 2026-11-24: security review fixes (0.2.1, after a fix)

- Promises: only an exact list of paths reaches BlueMap; encoded, dot and recased paths are refused; hidden maps and their live data stay hidden; live markers and the event stream never pass; a malformed hand-off is a 403; sign-in limits count an IPv6 /64 as one visitor.
- Covered: `MapServerTest.routeAllowsOnlyTheExactList`, `encodedDottedOrRecasedPathsNeverReachAKidsHiddenMap` (18 variants, BlueMap never asked), `liveMarkersAreNeverPassedOn`, `aMalformedPercentInAHandOffIsRefusedNot502`; `ClientAddressTest` (IPv6 /64, IPv4 per address, untrusted forwarding). Live: 12 variants sent raw against the real BlueMap, direct (27/27) and through Caddy with the staged block (28/28); fail closed 8/8.
- Gaps skipped: TLS, the http redirect and PROXY protocol are the proxy's, covered by Infrastructure's map-proxy-test.sh (17/17). The rate limit's per-/64 key is unit-tested; a live run with many IPv6 addresses isn't possible on 127.0.0.1.

## 2026-11-10: first audit (starter kit)

- Promises: none yet.
- Covered: none yet.
- Gaps added: none.
- Gaps skipped (and why): none.

## 2026-11-11: first build

| Promise | Covered by |
| --- | --- |
| Nothing of the map for a visitor who isn't signed in, and BlueMap is never asked | `aVisitorWhoIsntSignedInGetsNothingOfTheMap` |
| Hand-off: once, host-only Strict cookie, only from the map's own origin, rate limited | `aHandOffSetsAHostOnlyStrictCookieOnce`, `handOffsFromElsewhereOrMalformedAreRefused`, `handOffTriesAreRateLimited` |
| The token leaves the address bar; strict CSP on BlueMapAuth's own pages | `theHandOffPageMovesTheTokenOutOfTheAddressBarUnderAStrictPolicy` |
| A kid away from the game sees only their worlds' maps and their circle (D54) | `anAwayKidSeesOnlyTheirWorldsMapsAndTheirCircle` |
| A world the viewer can't enter: list entry, tiles, markers and players all absent, with the same 404 as a missing map | `anAdultWorldsMapIsNotThereForAKidAtAll` |
| In game, chat's reach decides (D41) | `anAdultSeesBothWorldsAndThePlayersTheyMayReach` (the reach rules themselves are Posse's tests) |
| Odd BlueMap data shows nobody; a broken BlueMap shows an empty error | `oddPlayerListsShowNobody`, `aBrokenBlueMapGivesAnEmptyErrorWithNoDetails` |
| Map access ends within 30 s of WelcomeWagon's session, and after a day at most | `signingOutOfWelcomeWagonEndsTheMapWithin30Seconds`, `aMapSessionLastsADayAtMost` |
| Cookies and auth headers never reach BlueMap; its headers don't come back | `cookiesAndOtherHeadersNeverReachBlueMapAndItsHeadersDontComeBack` |
| Odd paths and methods refused; planted duplicate cookies count as none | `oddPathsAndMethodsAreRefused`, `twoMapCookiesCountAsNone`, `aMadeUpOrForeignCookieIsNoSession` |
| Unsafe config never starts: bind, BlueMap address, URLs, proxies, permission, limits | `SetupTest` (8 tests) |

Gaps, with why:
- **LiveAccess** (the calls into WelcomeWagon, Posse, BlueMap and LuckPerms) is covered by the bot test, `test/live/bluemapauth.mjs`, 25/25 on 2026-11-11 with real plugins. It covers:
  - an away kid sees only their circle (D54), and in game, chat's reach (D41);
  - an adults-only world's map is absent for a kid;
  - losing a circle or a world reaches the map within 30 seconds;
  - signing out of WelcomeWagon, or removal from the whitelist, ends map access within 30 seconds.

  The fail-closed paths have their own run, `MK_TEST_MISSING=1`, which passed 8/8 on 2026-11-11 without Posse or LuckPerms:
  - an away viewer gets no maps and no players;
  - an operator in game sees only themselves;
  - `/bluemapauth status` names what's missing.

  Without WelcomeWagon there's no way to make a hand-off token, and a made-up one is refused (`handOffsFromElsewhereOrMalformedAreRefused`).
- The hand-off page's script ran in a real browser on 2026-11-11 (`BrowserDemo`, made-up data). It signed in and landed on the map, the token left the address bar, the cookie wasn't readable by scripts, `settings.json` listed only the allowed map, the other map was 404, a reused link showed its message in a `role=status` line, and the console showed no policy errors. This was a manual check, not automated.
