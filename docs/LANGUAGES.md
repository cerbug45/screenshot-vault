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
- Chinese errors seen in CI: 臺 read as 壹 (API 26), 请 read as 靖 (API 36).
- Five recognisers run per image tile. On CI emulators this took about 10-26 s for a small image and
  81-188 s for a very tall one. Speed on a real phone has not been measured.

## APK size (universal APK, four ABIs)
| Build | Phase 3A | Phase 3B | Increase |
| --- | --- | --- | --- |
| Release (unsigned) | 6,273,700 B | 51,849,523 B | +45.6 MB |
| Debug | 18,077,026 B | 65,279,152 B | +47.2 MB |

Most of the increase is ML Kit's native library, repeated for each ABI (about 8-13 MB per ABI).
The model files are a few MB in total. An arm64-only package would be much smaller; that was not built or measured.
