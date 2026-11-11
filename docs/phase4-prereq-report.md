# Laporan Prasyarat Phase 4 — PapahNow

Branch: `phase4-prereq` dari `db20d52`. Implementer: Beam (Kilo, Debug).

## Ringkasan
- AGP 8.10.0, Gradle wrapper 8.11.1. CI pin Gradle 8.11.1.
- Minify tetap baseline: `isMinifyEnabled = false` (tanpa proguard).
- Item 8 (palet) dan Item 12 (identity) tidak diubah (menunggu keputusan/tes HP).
- Item 9 (pecah MainActivity) ditunda ke batch berikut.

## Item 1 — Validasi zone cloudmatch
- `session/CloudmatchZone.kt` (baru): `CloudmatchZoneValidator`.
- `MainActivity.kt` ~:130-133 `cloudmatchBaseUrl()`: fallback ke default bila invalid, tanpa `require` (tidak crash pada zone lama).
- `MainActivity.kt` ~:1341-1352 panel debug: simpan hanya bila valid.
- Load zone di `MainActivity.kt` ~:220: sanitasi nilai tersimpan.

## Item 2 — PKCE state + verifier persisten
- `auth/GfnAuthManager.kt`: EncryptedSharedPreferences (1.1.0-alpha06); fallback in-memory bila keystore gagal.
- Kirim `state` + `nonce` di URL auth; `verifyState()`; `clearPkce()`.
- `MainActivity.kt` ~:252-270 deep link: cek `state`, tolak jika tidak cocok; log hanya scheme/host + panjang code/state (bukan URI utuh).

## Item 3 — Redaksi secret di log + URL ICE
- `MainActivity.kt` ~:258: deep link log teredaksi.
- `GfnSessionClient.kt` :694, :746, :1114, :1338: body log teredaksi (panjang).
- `GfnSignalingClient.kt` :173: parse error log teredaksi; :277 ANSWER log ringkasan.
- `diagnostics/UrlRedaction.kt`: `stripUrlUserinfo()` (NanaPlay-style, authority-end check).
- `webrtc/GfnPeerConnection.kt` :581-591: ICE urls di-redact.

## Item 4 — Trigger analog L2/R2
- `input/GfnGamepadController.kt` :103-149: AXIS_LTRIGGER/RTRIGGER (fallback BRAKE/GAS) → LT/RT, dengan pelacakan axis-mode agar trigger KeyEvent tidak hilang.

## Item 5 — Batalkan debug sequence saat teardown
- `MainActivity.kt`: `debugSequenceJob` disimpan & dibatalkan di teardown.

## Item 6 — Polling permanen vs sementara
- `session/GfnSessionClient.kt`: fast-fail 4xx (kecuali 429) dengan pesan jelas; `isPermanentPollError()`.

## Item 7 — Navigation inset
- `ui/NeonComponents.kt` `NeonBottomTabbar`: urutan modifier diperbaiki (background → navigationBarsPadding → height); bottom spacer 76dp.

## Item 10 — CI + test pertama
- `app/src/test/...`: 4 test (zone, ICE url redaction incl. @ di path, InnerPeerMessage empty sdpMid, polling policy).
- `.github/workflows/build.yml`: tambah `gradle testDebugUnitTest` sebelum build; pin Gradle 8.11.1.

## Item 11 — AGP + wrapper
- AGP 8.10.0, Gradle wrapper 8.11.1 ter-commit.
- Build `assembleDebug` belum terverifikasi (Android SDK tidak tersedia di lingkungan ini); perlu verifikasi di CI/mesin dengan SDK.

## Catatan ronde 6
- CI pin 8.10.2 → 8.11.1.
- Nav inset modifier order + bottom spacer 76dp.
- Redaksi: `MainActivity.kt:258` deep link; `GfnSignalingClient.kt:173` parse error.
- Minify dikembalikan ke baseline `false` (scope creep ronde 5 dibatalkan); `proguard-rules.pro` dihapus.
