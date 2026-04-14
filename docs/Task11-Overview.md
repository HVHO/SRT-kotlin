# Task 11 Overview — Kotlin consumer docs & publishable metadata

This document maps Task 11 for the Kotlin port (../SRT-kotlin) focusing on consumer-facing docs, usage examples, and publishable metadata alignment with the implemented features.

What’s implemented (surface for Task 11):
- Coordinates: io.github.hvho1119:srt-kotlin
- JVM-only, Java 11 baseline
- Explicit login/logout lifecycle
- Search-before-login capability
- Reserve/List/Cancel/Ticket flows require login
- Experimental card payment API (opt-in)
- Session ownership per SrtClient instance
- Clear non-goals and unsupported scope
- Local verification commands

File references (high-level map):
- README: public API surface, quickstart samples, verification commands
- Gradle/Publishing metadata in gradle.properties and build.gradle.kts
- Kotlin source: SrtClient, SrtClientRuntime, Payment support, and experimental API annotation
- Java interop smoke tests (samples/java-smoke) provide a Java-friendly usage baseline
- Parity data fixtures and Python references for cross-language parity
