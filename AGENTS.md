# Agent Guide

## Project structure

This is a multi-module Gradle project for a Discord bot. Keep changes in the module that owns the behavior and follow the existing patterns in that module.

Keep this file up to date: when a change affects the project structure, build, dependencies, configuration, or how the bot is run, update the relevant section here as part of the same change.

- `app`: application entry point and wiring; `com.tavern.app.App` loads configuration, creates the MongoDB client, and initializes the Discord client. It also builds the runnable fat jar (`tavern.jar`).
- `audio`: audio playback integration.
- `discord`: Discord client integration, listeners, and command handling.
- `domain`: domain models and services.
- `platform`: shared dependency platforms and BOMs.
- `repository`: repository implementations. Guild config (see [Guild config](#guild-config)) and saved songs (see [Saved songs](#saved-songs)) are stored in MongoDB (`repository.mongo`); `repository.mem` holds in-memory implementations that the app no longer uses.
- `utilities`: shared utilities.
- `buildSrc`: shared Gradle convention plugin.

## Build and test

Use the checked-in Gradle wrapper:

```bash
./gradlew build
```

Run all module tests with `./gradlew test`, or target the modules with tests, for example:

```bash
./gradlew :discord:test :audio:test :domain:test :repository:test :utilities:test
```

Tests are Groovy/Spock specifications under `src/test/groovy`. The shared convention plugin configures tests to use JUnit Platform. Run the tests for affected modules, then use `./gradlew build` when a broader check is appropriate.

CI (`.github/workflows`): `gradle.yml` runs `./gradlew build` on Temurin 25 (keep it in step with the Dockerfile JDK) using `gradle/actions/setup-gradle` with the open-source `basic` cache provider; `codacy.yml` runs the Codacy security scan and uploads SARIF results. The build must not depend on the local properties file or `secrets/`.

## Dependencies and conventions

- Follow the module build scripts and shared conventions in `buildSrc/src/main/groovy/com.tavern.groovy-common-conventions.gradle`.
- Add or update shared library versions in `gradle/libs.versions.toml`; use the existing version catalog aliases and dependency platforms where appropriate.
- Keep code and tests consistent with the style and structure of nearby files.

### Dependency locking

The conventions plugin enables `dependencyLocking { lockAllConfigurations() }`, so every module using it has a committed `gradle.lockfile` (`platform` does not use the plugin and has no lockfile; Gradle also writes a root `settings-gradle.lockfile`). After adding, removing, or changing a dependency, regenerate the locks and commit the updated lockfiles:

```bash
./gradlew resolveAndLockAll --write-locks
./gradlew resolveAndLockAll --update-locks group:name   # bump a single module
```

`resolveAndLockAll` fails unless one of those flags is passed. The youtube-source snapshot version is locked exactly, so changing it in the catalog requires rewriting the locks.

### JDave native libraries

JDA voice uses JDave (`TavernDiscordClient` registers `JDaveSessionFactory`). `discord` depends only on `jdave-api`; the per-platform `libdave` natives (`libs.bundles.jdave.natives`: Linux x86-64/aarch64, Windows, macOS) are `runtimeOnly` dependencies of `app` so they end up in `tavern.jar`. All JDave artifacts share the `jDave` catalog version. Native access is enabled via the `Enable-Native-Access` jar manifest attribute (for `java -jar`) and `--enable-native-access=ALL-UNNAMED` in `applicationDefaultJvmArgs` (for `:app:run`).

### Discord commands

Commands are `SlashCommandListener`s registered in `App`; `SlashCommandListenerAdapter` routes both slash commands and message commands to their `@SlashCommandHandler` methods. A command class (`@SlashCommand` + `@SlashCommandCreator` constructor with `@SlashCommandOption` parameters) can declare message aliases via `@SlashCommand(aliases = @MessageCommand(alias = "p", format = "p {song}"))`, so `<prefix>p <url>` runs the same handler as the slash (sub)command. The default prefix is `discord.commandPrefix` (defaults to `$`); a guild can override it with `/config prefix` (see [Guild config](#guild-config)). The adapter looks it up per message through `TavernDiscordClient.Builder.guildCommandPrefix`, falling back to the default outside guilds or if the lookup fails, and `<prefix>help` and usage replies show the guild's prefix.

- Formats (`MessageCommandFormat`) must start with the alias; `{option}` placeholders match any text, whitespace matches one or more spaces, and the rest matches literally (case-insensitive). Placeholders must name constructor options of a text-convertible type (`MessageOptionConverter`: strings, numbers, booleans), and required/primitive options must appear in the format; violations fail at startup in `TavernSlashCommandCache`.
- `format` accepts several formats per alias, e.g. `@MessageCommand(alias = "roll", format = {"roll {count}d{sides}", "roll {count} {sides}"})`. A message runs with the first format (in declaration order) that matches and whose values convert; the usage reply lists all formats.
- Handlers must reply through `@Context CommandContext` (`reply`, `replyEphemeral`, `deferReply`), not `SlashCommandInteractionEvent`, so they work for both sources. Message commands can't be ephemeral and reply normally; `deferReply` shows typing.
- `<prefix>help` is built in (`TavernSlashCommandCache.HELP_ALIAS`, `messageCommandHelp`): under a `# Message Commands` title it lists every message command format as `` `<prefix><format>`: <description> ``, using the `description` of the command class's `@SlashCommand`. Commands for subcommands are grouped under a `## ` header naming the parent command (plus subcommand group, if any), e.g. `p`/`play` under `music`, sorted by header; commands for top-level slash commands and `help` come last under an `## other` header (`OTHER_HEADER`). Within each group, commands (including `help`) are sorted alphabetically by alias, with an alias's formats in declaration order. Commands can't declare the `help` alias; that fails at startup.
- Messages from bots/webhooks and unknown aliases are ignored silently; a known alias that doesn't match its format gets a usage reply. Requires the privileged Message Content intent.
- Buttons run commands too: a button's custom ID is a `CommandId` string (`command`, `command:sub` or `command:group:sub`, parsed by `CommandId.parse`), e.g. `SongEmbedFactory.getMusicButtons` builds `music:skip`. `SlashCommandListenerAdapter.onButtonInteraction` runs the matching handler with no options (command classes get their defaults) through `ButtonCommandContext`, whose replies are always ephemeral; clicks without a reply are acknowledged with `deferEdit`. Buttons whose ID isn't a known command are ignored.
- Now-playing cards are posted automatically: `MusicPlayback.play` (used by `MusicCommandListener` play/play-now and `SongCommandListener` play, slash or message) sets or updates a `NowPlayingAnnouncer` as the player's `GuildAudioPlayer.setSongStartListener`, pointing at that command's channel. Each time a different song starts (`LavaTrackScheduler.onTrackStart`, not repeat-single restarts) it sends `SongEmbedFactory.sendPlaying` with the music buttons and removes the buttons from its previous card, keeping the message. The listener runs on lavaplayer's thread, so it must only use async JDA `queue()` and never call back into the player; the `SongStartEvent` therefore carries the song plus a `PlaybackModes` snapshot (repeat, continuous shuffle, paused and a `revision` that `LavaTrackScheduler` bumps atomically on every persistent mode change; paused follows lavaplayer's pause/resume events).
- Song card buttons are stateful: `SongEmbedFactory.getMusicButtons(PlaybackModes)` renders shuffle as 🔀 and repeat as 🔁 (off/playlist) or 🔂 (single), secondary (muted) when off and primary when on; play/pause shows the action a click performs, ▶️ while paused and ⏸️ while playing, and skip is ⏭️, both emoji-only and primary; IDs are unchanged. Repeat, shuffle, pause and resume handlers in `MusicCommandListener` pass the new modes to `NowPlayingAnnouncer.updatePlaybackModes`, which edits the latest automatic card and, for button clicks, the clicked card (`CommandContext.getSourceMessage`, only present for `ButtonCommandContext`). Edits are serialized per message and ignore older revisions, so the newest modes win and retired cards never get their buttons back. Older manually requested cards only update when clicked.
- Auto-leave: `EmptyVoiceChannelListener` (a JDA `ListenerAdapter` registered via `TavernDiscordClient.Builder.eventListener` in `App`) re-checks the bot's voice channel on every `GuildVoiceUpdateEvent`. Once only bots are left it waits `DEFAULT_GRACE_PERIOD` (30s), re-checks, then stops the guild's player (`GuildAudioPlayer.stop`, see Stopping) or just closes the audio connection if there is no player; a user joining in the meantime cancels it. It relies on the `GUILD_VOICE_STATES` intent and the voice state cache.
- Stopping: `GuildAudioPlayer.stop` (used by `/music stop`, its `stop`/`leave` message aliases and auto-leave) calls `LavaTrackScheduler.reset`, which turns repeat and continuous shuffle back to `OFF` (bumping the revision only if they changed) and then clears the queue; it then stops the track, unpauses and leaves. The stop command also refreshes the song cards so their buttons show the reset modes.
- Joining: `/music join` (`JoinCommand`, message alias `join`) connects to the caller's voice channel via `GuildAudioPlayer.join` (creating the player if needed); if the bot is in another channel, opening the connection moves it. It replies `Joined`/`Moved to`, or ephemerally when the bot is already there or the caller isn't in a voice channel.

### Lifecycle logging

Process health events go through `com.tavern.utilities.log.LifecycleLogger` (logger `tavern.lifecycle`, marker `LIFECYCLE`). Each one is a single line of the form `event=<component>.<action> key=value ...`. Values containing whitespace, `"`, `=` or `\` are quoted and escaped, and names must match `[A-Za-z0-9_.-]+`. Search with `grep LIFECYCLE`, `grep 'event=mongo\.'` or `grep 'event=discord.disconnected'`. `log4j2.xml` writes these events to the normal console/`logs/tavern.log` output and also, on their own, to `logs/lifecycle.log`. Keep new health events in this format and reuse existing event names.

- `process.*` (`app.lifecycle.ProcessLifecycle`): `starting`, `started` (`startupMs`), `start_failed`, `uncaught_exception`, `stopping`, `stopped` (`uptimeMs`), `close_failed`. Its single shutdown hook closes resources registered with `closeOnShutdown` in reverse order: Discord first, then the Spring context (which closes the `MongoClient`). After that it calls `LogManager.shutdown()`; log4j's own shutdown hook is disabled (`shutdownHook="disable"`) so shutdown events are not lost. Don't use `applicationContext.registerShutdownHook()`.
- `discord.*` (`DiscordLifecycleListener`, registered by `TavernDiscordClient`): `connecting`, `connected`, `connect_failed`, `disconnected` (`closeCode`, `closeReason`, `closedByServer`), `reconnected` (`type=resume|recreate`, `downtimeMs`), `disconnecting`, `shutdown`, `shutdown_timeout`.
- `mongo.*` (`app.lifecycle.MongoLifecycleListener`, a driver `ClusterListener`): `connecting`, `connected` (`servers`), `disconnected` (`servers`, `error`), `closed`, and `connect_failed` when the startup ping fails. Connected/disconnected are logged only on transitions (connected means at least one server is connected).

`LifecycleLogger` also passes every event (regardless of log level) as a `LifecycleEvent` to the `LifecycleListener`s registered with `LifecycleLogger.addListener`. `app.lifecycle.LifecycleStatusFile` (started first thing in `App.main`) uses this to keep `logs/lifecycle.json` up to date: a single-line JSON object with `healthy`, `status` (process state), `updatedAt`, `heartbeatSeconds`, per-component `state`/`since`/`lastEvent` for `process`, `discord` and `mongo`, and the last 20 `recentEvents` (`time`, `level`, `event`, `fields`). States come from the event names (`STATES` map); `healthy` is true only while process is `running` and Discord and MongoDB are `connected`. The file is replaced atomically on every event and rewritten every 15s, so it goes stale if the process dies or hangs; it stops updating after `process.stopped`. When adding a lifecycle event that changes a component's state, add it to `STATES`.

The Compose `tavern` health check uses that file: healthy when `/app/logs/lifecycle.json` was modified within the last minute (`find -mmin -1`) and contains `"healthy":true`, with a 60s start period.

### MongoDB

The app uses the MongoDB sync driver (`libs.mongodb.driver.sync`, versioned by the MongoDB BOM in `platform`). On startup, `App` creates the client, pings the database (failing fast on bad configuration), and registers `MongoClient` and `MongoDatabase` beans in the Spring context. The client is configured with `repository.mongo.codec.TavernCodecRegistry` (tavern's codecs, e.g. `GuildConfigCodec` and `SavedSongCodec`, ahead of the driver defaults), so repositories use typed collections such as `MongoCollection<SavedSong>` instead of mapping `Document`s; register a codec there for every new stored domain type. Codecs omit null optional fields and read missing fields and BSON nulls alike.

### Guild config

`GuildConfig` (drink role and campaign channel, plus an optional message command prefix) is stored one document per guild in the `guild_configs` collection (`GuildConfigMongoRepository`, `GuildConfigCodec`): `{_id: guildId, commandPrefix?, drink: {roleId, campaignChannelId}}`. Lookups are cached in memory because the prefix is read for every guild message; the cache is updated on save, so tavern must be the only writer. Guilds without a document are initialized on startup (`TavernDiscordClient.initializeGuilds`, which creates the drink role and channel), so that now happens once per guild instead of on every start.

- `/config` (`ConfigCommandListener`) is a slash-only command group for guild settings. It is hidden from members without Manage Server through Discord default member permissions, and its handlers check `Member.hasPermission(MANAGE_SERVER)` again because server admins can override command permissions.
- `/config prefix prefix:<value>` (`PrefixCommand`) sets the guild's message prefix through `GuildService.setCommandPrefix`, which strips it and requires 1–5 characters without whitespace or backticks (`GuildConfigException` messages are shown to the user).

### Saved songs

`/song add|remove|list|play` (`SongCommandListener`, message aliases `save {alias} {url}`, `unsave {alias}`, `songs`, `ps {alias}`) saves a single YouTube video under a per-guild alias so it keeps playing after the video is gone. Any member can manage a guild's songs.

- `SavedSongService` (domain) validates aliases (1–32 of `a-z 0-9 - _`, stored lowercase) and `http(s)` URLs, then records on a bounded executor created in `App` (2 threads, queue of 8, `shutdownNow` on context close). It uploads the audio, saves the metadata, and deletes the uploaded audio if anything fails. Remove deletes the document before the audio.
- Recording (`audio.LavaplayerSongRecorder`, from `GuildLavaPlayerFactory.createRecorder()`) loads the URL with the shared `AudioPlayerManager`. It rejects playlists/multiple tracks, streams and songs longer than `SavedSongService.MAX_DURATION` (70 min). It plays the track on a private `AudioPlayer` and drains `provide()` faster than real time (10 min timeout), so the stored frames are the manager's Discord-ready Opus output.
- Audio format (`SavedSongAudioFormat`): header `TVRN`, u8 version, i32 sample rate, u8 channels and u16 samples per frame, then `[u16 length][opus packet]` per frame. Duration and seeking come from the frame index.
- Playback: `SavedSong` is a `Song`. `LavaplayerSongReader` loads it as `tavern-saved:<id>` through `SavedSongSourceManager`, which is registered before the YouTube source. `SavedSongAudioTrack` streams the frames from the store through `OpusPacketRouter` (passthrough, no re-encoding) and seeks by reopening the stream and skipping frames.
- `/music play`/`play-now` (and their message aliases) play saved songs too: `MusicCommandListener` looks up a non-URL query as a guild alias (`SavedSongService.find`) and plays the saved song if it exists; otherwise, or if the lookup fails, the query goes to lavaplayer as a YouTube search. URLs skip the lookup.
- Storage (`repository.mongo`): metadata lives in the `saved_songs` collection (`SavedSongMongoRepository`, `SavedSongCodec`). Its unique index `{guildId, alias}` is created on startup, which the `readWrite` user can do, and a duplicate key is reported as alias taken. Audio lives in the GridFS bucket `saved_song_audio` (`GridFsSavedSongAudioStore`), and failed uploads are aborted.

## Configuration and running

Start from `tavern-discord.properties.template` to create the local `tavern-discord.properties` file. It needs the Discord token file and the MongoDB settings; Spotify credentials are optional. The local properties file is ignored by Git—do not commit credentials or paste secret values into source, tests, or documentation.

Discord settings (`TavernDiscordConfig`): `discord.tokenFile` is required and points at a file containing only the bot token (with Compose, `/run/secrets/discord_token`; on the host, e.g. `secrets/discord_token`). `App` reads it like the Mongo password file (trimmed, must not be empty). A plain `discord.token` is rejected at startup so the token never sits in the properties file.

MongoDB settings (`TavernMongoConfig`): `mongo.connectionString` and `mongo.database` are required. `mongo.username` with `mongo.passwordFile` supplies credentials; `mongo.authDatabase` is optional and defaults to `mongo.database`. Keep passwords out of the connection string—the password is read from `mongo.passwordFile` (with Compose, `/run/secrets/mongo_tavern_password`). Config `toString()` output must not expose secrets.

Run from the repository root with the Gradle application task:

```bash
./gradlew :app:run
./gradlew :app:run --args="--config /path/to/tavern-discord.properties"
```

The app defaults to `tavern-discord.properties` and accepts a custom path via `--config`. The Dockerfile uses Temurin 25 for both its JDK build stage and JRE runtime stage; the Gradle build does not declare a Java toolchain or source-compatibility version.

For container workflows, see `Dockerfile` and `compose.yaml`; the Compose setup mounts the local properties file into the container.

- The builder stage runs Gradle with a BuildKit cache mount on `/root/.gradle`, so rebuilds (including `docker compose up --watch`, which rebuilds on every change) reuse downloaded dependencies instead of fetching them all from Maven Central again, which rate-limits with HTTP 429. The watch and `.dockerignore` exclude `.git`, `.idea` and `.junie` so IDE/agent files don't trigger rebuilds.
- The runtime image runs as a non-root `app` user. Keep a glibc-based (Ubuntu) Temurin image: the Linux `libdave` needs glibc 2.38+ and libstdc++, so Alpine images won't work. JDave extracts `libdave` to `java.io.tmpdir`, which must stay writable.
- Compose also runs a `mongo` service (`mongo:8.0`) reachable only from the Compose network as host `mongo`; no port is published, so `./gradlew :app:run` on the host cannot reach it. Data lives in the `mongo-data` volume, and `tavern` waits for its health check.
- Credentials are Compose secrets read from the Git- and Docker-ignored `secrets/` folder: `discord_token`, `mongo_root_username`, `mongo_root_password`, and `mongo_tavern_password` (only `discord_token` and `mongo_tavern_password` are given to the `tavern` container). See `README.md` for creating them and their permissions.
- `docker/mongo/init/create-tavern-user.js` creates the least-privileged `tavern` user (`readWrite` on the `tavern` database) only when the `mongo-data` volume is first initialized. The bot must never connect as root.