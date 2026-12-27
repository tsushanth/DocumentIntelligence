# What is on Google Play (PDFGenius, com.kreativekoala.pdfgenius)

Newest first.

## 2026-12-26 Android 1.0.11 (13): production completed 100% (failure counters)
- Source: origin/main `150ad57` (squash of PR #40 failure counters + PR #41 OCR no-text fix; tree identical to the built tree), built with build-slot (kit isolation), `:app:testDebugUnitTest :app:bundleRelease`, no minify. AAB sha256 `88669c537aba66dda349d72c179e76d19ad42f87a2a27b20ba859436364cf4c0`, jar verified (upload key).
- Play edit `12033642986261250023`, notes "Reliability improvements.". Read back: production = 13 only, completed. Previous: 1.0.10 (12). Rollback: ship 14 from a revert.
- Contents (owner 2026-12-26 "add the failure counts"): id-free daily step.* counters pdf_import_fail, pdf_import_fail_unreadable, tool_failed_{merge,split,compress,convert,ocr}, ocr_no_text, pdf_view_fail, pdf_view_fail_missing, purchase_ok / pending / cancelled / owned / fail_network / fail_other. Fix (#41): OCR that finds no text returned a fixed message, so it counted as tool_finished_ocr and set off the review card / Enjoying? ask; now it counts ocr_no_text and asks nothing. No new text.
- Phone prtest (non-debuggable `.prtest` release build): Pixel 9, import of a non-PDF file -> step.pdf_import_fail_unreadable, import of a PDF -> step.pdf_imported; S22 (after #41), OCR on a blank PDF -> step.ocr_no_text and no Enjoying? card. All rows `.robot.prtest` on the server.
- Privacy: kreative-koala-legal #338, live.


| 2026-12-27 | 1.0.12 | 14 | Production completed 100% (edit 05697586201278869532; read back = 14 only; previous 13). Enjoying? waits 3 days after a Yes (was 14; owner 2026-12-27) via RatingKit-Android master be20d12 (#19); no wording change. PR #43; built from a tree identical to main; `:app:testDebugUnitTest :app:bundleRelease` passed, R8 as configured. Release note: "Small fixes and improvements." | c386dcbd1e | b518213e24da3bd0dc6c1580396dc73986d17efabb9d70a22cce5e1beba4e9f8 |