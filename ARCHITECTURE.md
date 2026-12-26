# Architecture

AppMarket follows a Clean Architecture dependency direction:

```text
app:android / app:desktop -> app:shared -> domain
          \-------------> data -------> domain
```

## Modules

- `domain`: platform-independent models and repository contracts. It has no Android, Compose,
  Ktor, DataStore, or Koin dependency.
- `data`: repository implementations, persistence, Xiaomi API integration, and Android/Desktop
  platform adapters. `dataModules` exposes its Koin graph.
- `app:shared`: shared Compose UI, ViewModels, and the injected `UiPlatform` app-shell contract.
- `app:android`: Android application/activity and the Android Koin composition root.
- `app:desktop`: desktop entry point and the desktop Koin composition root.

## Dependency Injection

Stateful services are created by Koin with constructor injection. Application entry points only
register platform-owned primitives such as Android `Context`, then load `dataModules`,
`uiPlatformModule`, and `viewModelModule`.

## Update Discovery

Update discovery sends one Standard `/apm/updateinfo/v2` request containing every real installed
package plus a `com.miui.core` marker. If the device exposes that package, its real metadata is
preserved; otherwise the data layer appends `com.miui.core@0`. Xiaomi uses the package name to enable
`miuiApp` matching, while `0` deliberately avoids pretending to know an installed version. All
parallel package fields remain index-aligned.

The marker is request context only. Responses are reconciled against the real installed-package map,
so a synthetic marker or any other non-installed package can never become a visible update. Both
`listApp` and `miuiApp` are parsed from the same response; system visibility remains a UI preference.

The installation pipeline is Android-only. `domain.repository.InstallRepository` exposes the
platform-neutral request and event contract; `data/androidMain` owns HTTPS streaming, MediaStore,
PackageInstaller sessions, Standard/Root/Shizuku backends, and the third-party installer pipeline.
Third-party installation always publishes the package to Download before launching the selected
handler. Android framework entry points such as the foreground service, explicit Intent launcher,
and install-result/package-change receivers remain thin components in `app/android` and resolve
their collaborators through Koin. Desktop does not register an installer implementation.
Install tasks persist their phase but keep failure details, dialogs, and permission actions as
transient process-local state. The Compose root owns selectable, scrollable dialogs and delegates
platform settings navigation through `UiPlatform`. Notifications are limited to foreground-service
progress and never carry installation errors or permission actions.

For eligible single-APK updates, the install request carries a delta source containing both the
full-package fallback and patch metadata. `data/androidMain` downloads and verifies the patch in a
temporary workspace, synthesizes and verifies the complete APK, then streams that APK through the
same installer/Download outputs used by full-package requests. Split APK updates always use their
full artifacts.

## Downloads and Saved Packages

Downloads sit behind `domain.repository.DownloadRepository`. Android streams into the install
pipeline staging directory, Desktop writes into its own `.staging` root with resumable `Range`
requests, and both expose the same task-keyed state so the UI can pause, resume, retry, or clear a
task without knowing the platform. Staging cleanup is scoped to task-owned files only; published
installers, external launchers, and user-visible packages are never removed by housekeeping.

`SavedPackageRepository` indexes the packages that were kept after a download, so the app can
reinstall or delete them by package id rather than guessing file names. Index and storage are
reconciled on read: entries whose URI is gone are dropped, and a missing index is rebuilt from the
stored artifacts.

GitHub release assets additionally go through `DownloadRoutePlanner` and
`DownloadMirrorRepository`: candidate mirrors are probed with a short timeout, the winning route is
cached for a bounded TTL, and repeatedly failing routes are penalised so the next request starts
from a route that actually works.

## Package Identity Normalisation

Every third-party source correlates a server-provided package name with the real installed set, so
that step is normalised instead of compared raw. Huawei, Honor, Samsung, TapTap, OPPO, vivo and
Wandoujia all build their lookup maps with `trim().lowercase()` and look up with the same
normalised key; single-item filters use `equals(..., ignoreCase = true)` where a map is not
involved. Update results are then de-duplicated by lowercase package name, so a server that returns
`com.example.app` and `COM.EXAMPLE.APP` as two rows cannot produce two update entries or hide the
higher `versionCode` in a second group.

Search streams follow the same rule at the protocol layer, before results reach the ViewModel:
deduplication is by lowercase package name (Samsung dedups by `guid`/`productId` instead, and the
official Xiaomi source keeps its historical raw-value `distinctBy` because it matches on its own
namespace). `SearchViewModel.mergeApps` still merges across pages by raw key; the protocol layer is
what keeps one page from showing the same app twice.

The Mi source is deliberately excluded from this normalisation: its package names come from the same
namespace as the installed set, so raw comparison is the intended behaviour there.

## Error Reporting

Checks and downloads report failures as a machine-readable `code|detail` string
(`net_dns|host`, `timeout`, `rate_limit|403`, `auth|401`, `not_found|404`, `unknown|detail`). That
string never reaches the UI verbatim: `checkFailureText` splits the code from the detail, maps the
code onto a localised sentence, and only falls back to keyword matching for the legacy plain-text
form. Every surface that renders a check result - settings self-check card, GitHub list rows, fork
pane, update detail - goes through that helper, so no screen can leak a raw code.

## Top-Level Refresh

The software page's top-right refresh action fans out to three independent checks:
`UpdatesViewModel.runCheck()` (installed-app updates), `GithubUpdatesViewModel.check()` (tracked
GitHub releases), and `GithubForkViewModel.refresh()` (fork ahead/behind). Each ViewModel guards
re-entry: the updates check cancels its previous job before restarting, while the GitHub and fork
checks return early while a check is in flight. The action has no mid-flight cancel entry; per-screen
pull-to-refresh and list-item check entries remain unchanged. The refresh icon is the built-in
miuix `MiuixIcons.Refresh` vector, tinted with the summary surface colour.

## Pager Gesture Gating

The four home tabs live in one `HorizontalPager`. Its fling behaviour is
`PagerSnapDistance.atMost(0)`, so a release velocity alone can never advance the page: the gesture
has to drag past half a page for real. Without that cap a normal swipe-up inside a list - which
always carries a small diagonal component and a matching cross-axis velocity - could snap to the
neighbouring page (the update list handing over to the search tab). `MainPagerState.syncPage()`
follows `settledPage`, not `currentPage`, so navigation highlight, per-tab gating and the marquee
only react once the scroll has actually settled instead of half way through a drag.

## Check Card Lifecycle

One notification id carries both progress and result, so the end of a check has to be explicit:
`showCheckResult()` first drops the card of the finished session (`CheckProgressNotifier.cancel`,
only when no other session is running) and then posts the result card. The result card is ongoing,
so it cannot rely on the user swiping it away - `result()` schedules the usual auto hide plus a
fallback hide (`autoHide + 3s`) that only asks "is the card still a result card". A later progress
post invalidates the generation-guarded auto hide but cancels the fallback as well, which is what
keeps a finished check from leaving a permanent card behind. `CheckForegroundService` drops a
session again when `startForegroundService` is refused, so a ghost session can no longer make
`isRunningExcept()` true forever (that used to block both the cancel and the service stop). Fork
fast-forward no longer re-runs a full check afterwards; `markForwarded()` is the final state.

## Install Task Identity Gates

The in-flight job map `activeJobs` owns task identity. `updateRecordIfActive(taskId, job)`
persists a record only when the caller's job is still the in-flight one; a stale
cancellation backdrop from a replaced or finished coroutine cannot overwrite a
replacement task or a closed record. Install receipts (`onResult`,
`onPendingUserAction`) compare `sessionId` as well, so an old session arriving
after retry / takeover cannot flip the new record into `AWAITING_USER_ACTION`.
`pauseTask` removes the in-flight job from the map before cancelling it, which
keeps a late old-coroutine backdrop from overwriting the DOWNLOADED saved-package
state back to PAUSED.

## Configuration Backup

`ConfigBackupRepository` serialises the user-visible preferences (source order, filters, language,
theme, ignores, search/update history, tracked repositories) into a single versioned document.
Fields are matched by key presence rather than by position, so an older backup never blanks a newer
setting, and secrets are only written when explicitly requested. Every import path - file picker,
latest-file import, and pasted text - funnels through one busy gate, so two imports can never race
on the same settings.
