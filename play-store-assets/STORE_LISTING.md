# SpectraSDR — Google Play Store Assets & Listing Kit

All files in this folder (`play-store-assets/`) are kept outside `app/src/main/` so they do not increase your Android APK/AAB size.

---

## 1. Included Graphic Assets

| Play Console Field | File in `play-store-assets/` | Dimensions & Format | Status |
| :--- | :--- | :--- | :--- |
| **App icon** | `app-icon-512x512.png` | `512 × 512 px`, 32-bit PNG (271 KB) | Ready to upload |
| **Feature graphic** | `feature-graphic-1024x500.png` | `1024 × 500 px`, 24-bit PNG, no alpha (634 KB) | Ready to upload |

---

## 2. Screenshots Needed (Capture from App Preview / Device)

Google Play Console requires **at least 2 phone screenshots** (recommended 4–6) captured directly from the running app so listings truthfully match the UI:
- **Format:** 24-bit PNG or JPEG (no alpha)
- **Aspect ratio:** `9:16` portrait (e.g., `1080 × 1920 px`) or `16:9` landscape (`1920 × 1080 px`)
- **Suggested 5 captures from the AI Studio emulator or Android phone:**
  1. **Analyzer tab** — Live RF spectrum trace + thermal waterfall cascade with Audio (`WFM` / `AM`) enabled.
  2. **Sweep & RF tab** — Min-to-Max wideband band sweep configuration, Canadian/North American AM (`535–1705 kHz`) & FM (`88–108 MHz`) presets, and RF gain/FFT controls.
  3. **Library tab** — Saved Signal Library showing auto-saved fair/strong signals captured during a band scan.
  4. **Drivers tab** — USB OTG RTL-SDR dongle detection & `rtl_tcp` network host setup.
  5. **Band Presets & Audio Demodulation** — Canadian AM (`535–1705 kHz`) or FM (`88–108 MHz`) active tuning with marker snap.

---

## 3. Store Listing Copy (Policy-Compliant)

### App Name (10 / 30 characters max)
```text
SpectraSDR
```

### Short Description (77 / 80 characters max)
```text
RTL-SDR spectrum analyzer, waterfall, band scanner & AM/FM audio demodulator.
```

### Full Description (Google Play — Ready to Paste)
```text
SpectraSDR is an RF spectrum analyzer, thermal waterfall viewer, wideband frequency scanner, and real-time audio demodulator built for RTL-SDR hardware on Android.

HARDWARE & SIGNAL SOURCES
• USB OTG RTL-SDR Support: Connect compatible RTL2832U / R820T / R828D USB dongles directly to Android devices with USB Host support.
• RTL-TCP Network Streaming: Connect over Wi-Fi or local LAN to an rtl_tcp server running on a Raspberry Pi, Linux, macOS, or Windows host.

SPECTRUM ANALYZER & WATERFALL
• Real-time Radix-2 FFT spectrum display (512 to 4096 bins) with Hann/Hamming/Blackman windowing and peak-hold traces.
• High-contrast thermal RF waterfall spectrogram with smooth pan, pinch/span adjustment, and frequency readout in kHz and MHz.
• Snap-to-peak tuning marker and quick frequency bookmarking.

MIN-TO-MAX BAND SCANNER & SIGNAL LIBRARY
• Configure custom Minimum and Maximum frequency bounds, step spacing, squelch/SNR threshold, and dwell settings to sweep across wide RF spans.
• Automatically log fair and strong detected signals into the in-app Saved Signal Library with frequency, signal strength (dBFS / SNR), band label, and timestamp.
• Tap any saved or bookmarked signal to tune directly back to it.

REAL-TIME AUDIO DEMODULATION
• Listen live through your device speaker or headphones at 48 kHz audio output.
• Supports WFM (200 kHz broadcast wideband FM), NFM, AM (10 kHz broadcast AM with Q-branch direct sampling presets), USB, LSB, and CW modes.
• Includes broadcast band presets covering AM radio (535–1705 kHz, 10 kHz spacing) and FM radio (88–108 MHz).

PRIVACY-FIRST DESIGN
• No accounts, no tracking, no analytics, and no ads.
• Bookmarks, saved signals, and preferences stay stored locally on your device.
```

---

## 4. Play Console Setup Reference

- **App category:** `Tools`
- **Tags:** `Tools`, `Utilities`
- **Free or Paid:** Free (no ads, no in-app purchases)
- **Contact Email:** `renaudm2017@gmail.com`
- **Privacy Policy URL:** Publish `docs/privacy-policy.html` (for example via GitHub Pages `/docs`) and paste the live `https://` URL.
- **Data Safety Form:**
  - *Does your app collect or share any of the required user data types?* **No** (all bookmarks, scan libraries, and settings are stored locally via Jetpack DataStore; no developer servers or third-party SDKs receive data).
- **Permissions Summary (for App Content / Review notes):**
  - `android.permission.INTERNET` & `ACCESS_NETWORK_STATE`: Used solely when the user manually connects to an `rtl_tcp` SDR server over local network or TCP.
  - `android.hardware.usb.host` (`required="false"`): Optional USB OTG access for RTL2832U SDR dongles.
  - **Zero dangerous runtime permissions** (no location, microphone, contacts, or broad storage permissions requested).
