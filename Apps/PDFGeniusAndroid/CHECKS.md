# PDFGenius release checks (`com.kreativekoala.pdfgenius`)

Run before every Play release, on one phone: S22 (R5CT61VZ33V, 3-button nav) preferred, else Pixel 9 (41111FDAP0005H, gesture nav). About 10-15 minutes.
Test the `.prtest` build (`com.kreativekoala.pdfgenius.prtest`: release config from the same commit as the AAB, built with `-I ~/Documents/reports/release-checks/prtest.init.gradle`). Never touch the owner's Play install of `com.kreativekoala.pdfgenius`. Google sign-in cannot complete on a sideloaded build: use an email or throwaway test account.
Record the result with `~/.claude/scripts/release-check-record.py` (see `~/Documents/reports/release-checks/README.md`). Use the check ids below (F1..F10, C1.., X1..) as the `name` prefix, e.g. `F2 offline on launch`.
Pass everywhere means: no crash or ANR, every tap visibly does something, no raw `HTTP 4xx` / exception text, nothing tappable under the status or nav bar.

```sh
P=com.kreativekoala.pdfgenius.prtest; S=$(~/.claude/scripts/phone-serial.sh R5CT61VZ33V)   # or 41111FDAP0005H
adb -s $S shell cmd connectivity set-chain3-enabled true                 # block THIS app's network (never airplane mode / Wi-Fi off)
adb -s $S shell cmd connectivity set-package-networking-enabled false $P
adb -s $S shell cmd connectivity set-package-networking-enabled true $P   # unblock, then: set-chain3-enabled false
adb -s $S shell cmd uimode night yes                                     # dark mode; 'night no' to undo
adb -s $S logcat -b crash -d | grep $P                                   # must be empty at the end
```

## 1. Fixed matrix (always run)

| id | Check | How | Pass |
|---|---|---|---|
| F1 | Cold start, fresh install | `adb uninstall $P` (the .prtest copy only), install the .prtest APK from the release commit, launch | first screen within 5 s, onboarding reaches the main screen, no crash |
| F2 | Offline on launch | block network, force-stop, launch | Documents, viewer and local tools work; paywall shows a load error + Try again; no spinner over 10 s |
| F3 | Offline mid-action | Settings > Restore purchases while blocked: a clear Play error, not a spinner | the message shows within 15 s; the control works again after unblocking; no duplicate or lost data |
| F4 | Permission refused for good | - | skip: the app asks for no runtime permission |
| F5 | No app to open a link | disable browsers: `pm disable-user --user 0 com.android.chrome` (+ `com.sec.android.app.sbrowser` on S22); tap Settings > links (Privacy / Terms); re-enable with `pm enable` | a message such as "No app on this phone can open this", no crash |
| F6 | Expired / invalid session | - | skip: no sign-in |
| F7 | Nav bar (3-button on S22, gesture on Pixel 9) | on every screen visited in this run, look at the bottom and top edges; screenshot the main screen and one sheet/dialog | no button, field or last list row under or behind the nav or status bar; lists scroll clear of it |
| F8 | Dark mode | `cmd uimode night yes`, relaunch, repeat C1 | all text and icons readable, dialogs and paywall included |
| F9 | German (long text) | - | skip: English only |
| F10 | Random-tap crash sweep (stands in for the pre-launch report) | `adb -s $S shell monkey -p $P --throttle 300 --pct-syskeys 0 -v 1500` on the .prtest package only (`--pct-syskeys 0` keeps it off system settings). Network unblocked. | the run completes; no `CRASH` / `ANR` in its output and `logcat -b crash` has nothing for $P |

## 2. Core flows

| id | Flow | Steps | Pass |
|---|---|---|---|
| C1 | Import and view | Documents > + > pick a PDF > open it | the document is listed and pages render |
| C2 | Convert to images | Convert > Choose PDF > Convert > select pages > Save images | "Saved N images to Pictures/PDFGenius" |
| C3 | Merge / Split / Compress | Run Compress on a PDF > Save | a new file appears in Documents and opens |
| C4 | Damaged PDF | Open a 0-byte or damaged PDF | a message, not an endless spinner |
| C5 | Restore | Settings > Restore purchases (no subscription) | "Checking Google Play..." then the no-purchase message |

## 3. Changed in this release

Filled in by the release agent from the PRs since the last Play release (`git log <last-release-tag-or-sha>..HEAD --merges`). One row per user-visible change; ids X1, X2, ...

| id | PR | Change | Steps | Pass |
|---|---|---|---|---|
| X1 | #58 | Merge keeps text | Merge > pick two text PDFs > Merge > open the result; long-press a word; viewer search (or share to a PDF reader and search) | 2 files' pages in order; a word can be selected; search finds a word from each file |
| X2 | #58 | Split keeps text | Split > pick a text PDF > select 2 pages > Split > open | only the chosen pages; text selectable / searchable |
| X3 | #58 | Compress keeps text by default; "Smallest file" is opt-in | Compress > pick a PDF with photos > Compress (switch off) > Save > open; then Try with "Smallest file" on | default: "Text kept" line, smaller or "already compact" message, text selectable; Smallest file on: "Pages were saved as pictures" line |
| X4 | #55 #59 | Tool failure shows our sentence, on screen | Merge / Split / Compress > pick a damaged PDF (random bytes named .pdf) before any other file | "couldn't be opened" message visible at the top, no exception text |
| X5 | #59 | Smallest file row | Compress > tap the words "Smallest file" | the switch flips |
