# ORBIT canonical architecture

Canonical app: `ORBIT-Mika` (`com.orbit.assistant`, installed v0.1.52).
Research/prototype repo: `orbit` (`android-app`, `orbit_core`, reverse-engineering docs). It is a source of modules and evidence, not the production app.

## Layering

1. **Foundation** — `core/capability`, `core/tool`, `core/run`, `core/safety`, `core/learn/memory`, `core/agent`. Provides capability contracts, tool registry, run events, approval gates, memory, and the central agent loop.
2. **Surface capabilities** — `app/cap/*` and matching `core/*` packages: phone, web, sandbox, audio, image, files, calls, settings, self, proactive, workflow. Each capability exposes tools and prompts through the `Capability` interface.
3. **Devices** — `core/device/*` for local/ADB/shell/root access; `seeq/` for Pebble SeeQ protocol; `core/remote/*` for laptop/desktop relay and companions. New hardware arrives as an adapter, never as core branches.
4. **Intelligence** — providers in `core/model/*`, speech in `core/voice/*`, vision in `core/screen/*`, memory in `core/learn/memory/*`, search in `core/search/*`. Model and hardware abstractions keep components replaceable.
5. **Extension** — `core/mcp/*`, `core/skills/*`, `companions/*`, `plugins/*`. ORBIT LEARN inspects and proposes integrations; nothing installs or gains privileges automatically.

## Cross-device event model

`core/orbit/OrbitEvent.kt` and `OrbitEventBus.kt` provide a shared identity, event envelope, and pub/sub channel for glasses → phone → laptop flows. It is intentionally transport-agnostic: BLE, HTTP, WebSocket, ADB, and relay adapters publish the same event shape.

## Capability coverage map

- Present: brain/orchestration, multi-model, agents, voice, screen perception, phone control, background display, capsule, web, sandbox, skills, scheduling, workflows, memory, MCP/CLI, local models, safety gates.
- Partially present: audio intelligence, video, spatial, knowledge graph, digital twin, desktop agent, remote access, self-monitoring, hybrid scheduling, privacy controls.
- Research complete, implementation pending: SeeQ/PWH03 hardware behaviour (23 H/F/P gaps), 381-repository inventory, competitor references.
- New in this phase: SeeQ JVM protocol module, mock SeeQ tool, hardware validation plan, canonical event/context foundation.

## Build rules

- No core rewrite: add modules behind interfaces and feature flags.
- No hardware dependency: every device has a simulator/adapter path.
- No vendor cloud, no vendor secrets, no OTA/factory/test commands.
- No APK install over the phone without explicit user approval.
- Preserve installed `com.orbit.assistant` and `com.wangzan101.mika`, their accessibility services, and the vendor SeeQ app.
