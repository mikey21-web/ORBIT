# SeeQ hardware validation plan

This plan is the bridge from the software-evidence implementation to real PWH03 glasses. Nothing here should run until the physical glasses are present and the user explicitly opts in.

## Already implemented (software only)

- Pure JVM `:seeq` module: frame codec, CRC16/MODBUS, opcodes, request builders, response parsers, capability model, command queue, connection state machine, mock device, 41 tests.
- `SeeqTool` in `core` exposes simulated `status`, `device_info`, `battery`, `capabilities`, `camera_status`, `take_photo`, `mock_notification`. It is feature-gated and defaults to off.
- No Android BLE permission is requested by this phase; no radio is touched.

## Safety rules

1. Never contact the vendor, use vendor cloud accounts, or reuse vendor secrets.
2. Never send OTA, factory, or diagnostic `0xF2` commands. The tool does not expose them.
3. Never claim hardware behaviour from static evidence alone. Record each validated item with exact command, response, and confidence.
4. Preserve the installed vendor app (`com.seeqpebble.glasses.app`) and both installed assistant apps.
5. Do not install a rebuilt APK over the phone without explicit confirmation; `com.orbit.assistant` and `com.wangzan101.mika` are separate installed apps with enabled accessibility services.

## Validation order when glasses arrive

1. **BLE discovery / GATT** — confirm `de5bf728-…` service, notify `de5bf729-…`, write `de5bf72a-…`, CCCD, MTU.
2. **Handshake** — sync time `0x40`, classic BT `0x2E`, device info `0x43`, heartbeat `0x45`; confirm response layouts.
3. **Capability matrix** — `0x47` extended/legacy branches, active-low AI bit, exact PWH03 bits.
4. **Battery and volume** — `0x42`, `0x51`; confirm percent/charging and level layout.
5. **Camera** — `0x41` photo/video payloads, work status, album counts, P2P IP notification `0x73`, RTSP `rtsp://<ip>:8554/ch0`, HTTP media endpoints.
6. **Audio** — confirm `0x59` Opus 16 kHz/mono route, whether outgoing mic samples exist, speaker routing, and barge-in.
7. **Gestures and wear detection** — `0x46`, `0x4C`, `0x53`, `0x55`; physical button/touch semantics remain hardware unknowns.
8. **Reconnect and backoff** — drive `SeeQConnectionStateMachine` with real disconnect events; verify bounded retries.
9. **Notification relay** — only with explicit user opt-in; never log notification contents.

## Evidence record per item

For every gap closed, store: command byte, payload, response bytes, parsed fields, timestamp, device identifier, and confidence (`observed` vs `derived`). If a command is rejected by real hardware, keep the failure as evidence; do not guess.

The full gap ledger is in the research repo: `docs/reverse-engineering/ORBIT_PROTOCOL_GAPS.json` v3.
