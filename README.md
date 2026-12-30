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

## Build
`gradle --no-daemon assembleDebug`

The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Validation
CI assembles the debug APK. Cellular readings still require physical-device validation on Ahlo2; this app does not claim the modem exposes every field on every firmware build.
