# RF Visualizer

Native Kotlin + Jetpack Compose Android application for receive-side RF visualization and cellular telemetry.

## Visualizer
- Interference: two wave inputs and their combined field.
- Modulation: PSK, FM, and AM.
- Beamforming: illustrative four-element array visualization.
- Frequency control: 0.6–6.0 GHz.
- Phase/modulation-depth control: −180° to +180°.
- Animated canvas with pause/resume.

## Cellular telemetry
A permission-gated card sits directly above the RF canvas. It displays carrier, network generation, RSRP, RSRQ, SINR, channel identifier (ARFCN/EARFCN), and band when Android exposes them. Runtime permission requests use Activity Result APIs. Android telephony APIs may omit or sanitize cell details depending on device firmware, carrier, API level, and permission state; unavailable values remain `--`.

ARFCN/EARFCN is a channel number, not a frequency in GHz. Frequency synchronization must only be added when radio technology and band are identified well enough to derive a valid frequency.

## Interpretation boundary

The Interference, Modulation, and Beamforming canvas renders mathematical signal models for visualization. These generated waveforms are not samples captured from the phone's antenna, are not live spectrum measurements, and are not proof that the device can tune to or demodulate the displayed frequency. Cellular telemetry is a separate Android modem report and is shown only when the operating system exposes the relevant fields. No external SDR dongle or privileged service is required or assumed.

## Build
`gradle --no-daemon assembleDebug`

The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Validation
CI assembles the debug APK. Cellular readings still require physical-device validation on Ahlo2; this app does not claim the modem exposes every field on every firmware build.

## Device capability and connection status
Cellular telemetry checks Android telephony/radio feature flags and modem type before reading LTE/5G data. It distinguishes unsupported cellular hardware, absent/not-ready/restricted SIM/eSIM, and no serving-cell data with explicit `UNAVAILABLE`, `NOT READY`, or `NOT CONNECTED OR NOT REPORTED` messages. The RF canvas remains a mathematical simulation and does not require an SDR receiver or external RF hardware; it must not be presented as live spectrum data.
