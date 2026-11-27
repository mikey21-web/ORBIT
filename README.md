# ORBIT Phone Agent

ORBIT is an Android AI phone agent. It can chat, control apps by accessibility, work on a hidden background screen, capture the current screen, browse the web, run tasks, remember facts, learn skills, use model providers, schedule actions, and work with files in a sandbox.

## Main surfaces

- Chat and voice input
- Floating capsule for background control and current-screen capture
- Hidden virtual display for autonomous tasks
- Ask mode by default; autonomous mode is explicit
- Computer tools for phone apps, web pages, files, and shell
- Model setup for API providers and key pools
- Companion CLI, MCP server, and Skill bridge

## Build

Requirements:

- JDK 17
- Android SDK
- `ANDROID_HOME` set to the Android SDK path

```powershell
.\gradlew.bat :app:assembleDebug
```

Output:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Tests

```powershell
.\gradlew.bat :core:test :app:testDebugUnitTest
```

## Package

```text
com.orbit.assistant
```
