# What is on Google Play (PDFGenius, com.kreativekoala.pdfgenius)

Newest first.

## 2026-12-29 Android 1.0.14 (16): production completed 100% (unresponsive-tap fixes)
- Source: origin/main `e5fd8bc` (squash of bump PR #50 on top of #49); built in a detached worktree at that commit (tree identical), build-slot (kit isolation), `:app:bundleRelease :app:assembleRelease` with exitFeedbackKey, R8/minify unchanged. Unit tests ran on the audit PR (44/44), not re-run for the version-only bump. AAB sha256 `0cc9e5176eee0bdd5e0e17cdc9f7b829d2cfac3e4351cb47364a0f23a5b26f37`, upload cert ED:D1:37:83:...:52:F7.
- Play edit `06520611191351879510`, notes "Every button now responds, with a clear message when something can't be done.". Read back: production = 16 only, completed. Previous: 1.0.13 (15). Rollback: fix forward as 17.
- S22 release-config smoke (upload-key universal APK, uninstalled after): cold start, no crash; Settings > Restore purchases showed "No active Pro subscription found for the Google account signed in..."; with Google DocumentsUI disabled, + still opened Samsung My Files' PDF picker (the no-picker message cannot be reached on a Samsung phone).

## 2026-12-27 Android 1.0.13 (15): production completed 100% (Enjoying? No reasons to the server)
- Source: origin/main `661be83` (squash of PR #44; worktree detached at main, tree identical), built after RatingKit be20d12 (Yes wait 3 days), build-slot (kit isolation), `:app:testDebugUnitTest :app:bundleRelease --no-build-cache`, no minify: 36 tests, 0 failures. AAB sha256 `850a8f3fd40a8a3aec6ba661adb76659d1b396c591b1514d303f5652849bcec4`, jar verified, upload cert ED:D1:...:52:F7.
- Play edit `14791206968049781882`, notes "Small fixes and improvements.". Read back: production = 15 only, completed. Previous: 1.0.12 (14, enjoy1227). Rollback: ship 16 from a revert of #44.
- Contents (row 24 feedback coverage, owner approved 2026-12-27): `feedback/ReasonsSink` sends every Enjoying answer also to kreativekoala.llc/api/feedback with text removed (answer, placement, prompt id, fixed reason ids, last action, error code, device tags); the email step is unchanged. No UI change, no new text. No server change (endpoint already allows the package and ids).
- Privacy: kreative-koala-legal #367, live. Phone check: not done for this build (Pixel 9 in the owner's hands, S22 unreachable); one spot check for the batch is reported in the session.

## 2026-12-26 Android 1.0.11 (13): production completed 100% (failure counters)
- Source: origin/main `150ad57` (squash of PR #40 failure counters + PR #41 OCR no-text fix; tree identical to the built tree), built with build-slot (kit isolation), `:app:testDebugUnitTest :app:bundleRelease`, no minify. AAB sha256 `88669c537aba66dda349d72c179e76d19ad42f87a2a27b20ba859436364cf4c0`, jar verified (upload key).
- Play edit `12033642986261250023`, notes "Reliability improvements.". Read back: production = 13 only, completed. Previous: 1.0.10 (12). Rollback: ship 14 from a revert.
- Contents (owner 2026-12-26 "add the failure counts"): id-free daily step.* counters pdf_import_fail, pdf_import_fail_unreadable, tool_failed_{merge,split,compress,convert,ocr}, ocr_no_text, pdf_view_fail, pdf_view_fail_missing, purchase_ok / pending / cancelled / owned / fail_network / fail_other. Fix (#41): OCR that finds no text returned a fixed message, so it counted as tool_finished_ocr and set off the review card / Enjoying? ask; now it counts ocr_no_text and asks nothing. No new text.
- Phone prtest (non-debuggable `.prtest` release build): Pixel 9, import of a non-PDF file -> step.pdf_import_fail_unreadable, import of a PDF -> step.pdf_imported; S22 (after #41), OCR on a blank PDF -> step.ocr_no_text and no Enjoying? card. All rows `.robot.prtest` on the server.
- Privacy: kreative-koala-legal #338, live.


| 2026-12-27 | 1.0.12 | 14 | Production completed 100% (edit 05697586201278869532; read back = 14 only; previous 13). Enjoying? waits 3 days after a Yes (was 14; owner 2026-12-27) via RatingKit-Android master be20d12 (#19); no wording change. PR #43; built from a tree identical to main; `:app:testDebugUnitTest :app:bundleRelease` passed, R8 as configured. Release note: "Small fixes and improvements." | c386dcbd1e | b518213e24da3bd0dc6c1580396dc73986d17efabb9d70a22cce5e1beba4e9f8 |