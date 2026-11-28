# Agent Guide

## Project structure

This is a multi-module Gradle project for a Discord bot. Keep changes in the module that owns the behavior and follow the existing patterns in that module.

- `app`: application entry point and wiring; `com.tavern.app.App` loads configuration and initializes the Discord client.
- `audio`: audio playback integration.
- `discord`: Discord client integration, listeners, and command handling.
- `domain`: domain models and services.
- `platform`: shared dependency platforms and BOMs.
- `repository`: repository implementations.
- `utilities`: shared utilities.
- `buildSrc`: shared Gradle convention plugin.

## Build and test

Use the checked-in Gradle wrapper:

```bash
./gradlew build
```

Run all module tests with `./gradlew test`, or target the modules with tests, for example:

```bash
./gradlew :discord:test :utilities:test
```

Tests are Groovy/Spock specifications under `src/test/groovy`. The shared convention plugin configures tests to use JUnit Platform. Run the tests for affected modules, then use `./gradlew build` when a broader check is appropriate.

## Dependencies and conventions

- Follow the module build scripts and shared conventions in `buildSrc/src/main/groovy/com.tavern.groovy-common-conventions.gradle`.
- Add or update shared library versions in `gradle/libs.versions.toml`; use the existing version catalog aliases and dependency platforms where appropriate.
- Keep code and tests consistent with the style and structure of nearby files.

## Configuration and running

Start from `tavern-discord.properties.template` to create the local `tavern-discord.properties` file. It needs a Discord token; Spotify credentials are optional. The local properties file is ignored by Git—do not commit credentials or paste secret values into source, tests, or documentation.

Run from the repository root with the Gradle application task:

```bash
./gradlew :app:run
./gradlew :app:run --args="--config /path/to/tavern-discord.properties"
```

The app defaults to `tavern-discord.properties` and accepts a custom path via `--config`. The Dockerfile uses Temurin 25 for both its JDK build stage and JRE runtime stage; the Gradle build does not declare a Java toolchain or source-compatibility version.

For container workflows, see `Dockerfile` and `compose.yaml`; the Compose setup mounts the local properties file into the container.