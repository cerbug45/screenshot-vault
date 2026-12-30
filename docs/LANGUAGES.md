# Language and script compatibility (ML Kit Text Recognition v2, bundled models 16.0.1)

All recognition runs on the device. Models are inside the APK; nothing is downloaded.
This app does not support every language.

| Language / script | Offline OCR | Bundled model used | Tested in CI |
| --- | --- | --- | --- |
| English | Yes | Latin | Yes |
| Turkish | Yes | Latin | Yes |
| German, French, Spanish, Italian, Portuguese | Yes | Latin | Yes |
| Chinese, Simplified and Traditional | Yes | Chinese | Yes, with character errors |
| Japanese | Yes | Japanese | Yes |
| Korean | Yes | Korean | Yes |
| Hindi (Devanagari) | Yes | Devanagari | Yes |
| Russian and other Cyrillic | **No** | none | Tested as unsupported |
| Arabic (right-to-left) | **No** | none | Tested as unsupported |

Search normalisation handles Cyrillic and Arabic **strings**, and unit/database tests cover that.
It is **not** OCR support: the app cannot read either script from an image. A Cyrillic or Arabic
screenshot may yield nothing or meaningless Latin letters, and those letters are stored and searchable.

## Known limitations
- CI images are clean, rendered text. Real screenshots with small, stylised or low-contrast text will do worse.
- Chinese errors seen in CI: 臺 read as 壹 (API 26), 請 read as 講 (API 29), 请 read as 靖 (API 29 and 36).
- Only the Latin model and those for the phone's languages read every image. Another model is asked when lines were found
  that nothing could read, and is first shown only those lines. A script counts as found when a line has at least three of
  its letters, so icons do not count. An image in a script that was postponed is read again once that script turns up.
- ML Kit reads one picture at a time in each app process, and the time grows with the amount of text: on the CI emulator
  (4 cores) about 5 s for 30 lines and 10 s for 60, whatever the size of the image. Several processes at once were
  tried and were slower.
- The figures below with all five models are from before this and only show how the models compare.

## APK size (universal APK, four ABIs)
| Build | Phase 3A | Phase 3B | Increase |
| --- | --- | --- | --- |
| Release (unsigned) | 6,273,700 B | 51,996,979 B | +45.7 MB |
| Debug (measured before the R8 keep rules) | 18,077,026 B | 65,279,152 B | +47.2 MB |

Most of the increase is ML Kit's native library, repeated for each ABI (about 8-13 MB per ABI).
The model files are a few MB in total. An arm64-only package would be much smaller; that was not built or measured.

## Real-device results (user-reported, not measured in CI)
Reported by the project owner on a physical Android phone (2026-12-26):

- OCR worked, including offline (tried with the debug build of this phase).
- OCR of 100 images finished in about 10-15 seconds.

This was not reproduced or instrumented by the project's tests. Device model, Android version, build type of
the timed run, image sizes and scripts are unknown, and accuracy over the 100 images was not reported.
It is therefore not a per-image or per-language benchmark, and it is not comparable with the emulator figures.

## Emulator measurements (CI only; not a real-device measurement)
End-to-end recognition in CI (all five models): about 8-27 s for a small image, 78-193 s for a very tall one,
across API 26, 29 and 36.

### Per-model benchmark (API 29 x86_64)
One model at a time, 1080x2340 image, two short lines of 64 px text. Time, with wrong characters / total.

| Model | first run incl. load | 100% | 75% | 50% | 35% |
| --- | --- | --- | --- | --- | --- |
| Latin | 7.0 s | 7.7 s, 0/42 | 7.2 s, 1/42 | 7.5 s, 1/42 | 3.0 s, 0/42 |
| Chinese | 5.4 s | 4.3 s, 1/17 | 3.8 s, 0/17 | 3.8 s, 1/17 | 3.7 s, 1/17 |
| Japanese | 5.6 s | 5.2 s, 0/23 | 4.8 s, 0/23 | 4.6 s, 0/23 | 3.9 s, 0/23 |
| Korean | 4.1 s | 3.8 s, 0/11 | 3.4 s, 1/11 | 3.5 s, 1/11 | 2.7 s, 1/11 |
| Devanagari | 5.4 s | 4.1 s, 0/20 | 4.6 s, 0/20 | 3.4 s, 0/20 | 3.1 s, 0/20 |

Image size was **not** changed in the app: the samples are too small and clean to show that shrinking is safe,
and Korean and Latin lost a character at some smaller sizes. Loading a model does not look like the main cost
(first runs are close to later runs); the time comes mostly from running five models one after another.
