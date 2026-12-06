---
sessionId: session-261206-091241-e6uv
---

# Requirements

### Behavior
- Show emoji-only shuffle and repeat buttons on song cards; keep play/pause and skip unchanged.
- Repeat cycles `OFF → SINGLE → PLAYLIST → OFF`. Use 🔁 for off and playlist, and 🔂 for single; distinguish off from playlist with muted versus colored button styling.
- Shuffle toggles continuous shuffle off/on, using 🔀 with muted/colored styling. One-time shuffle does not change the continuous mode.
- New automatic and manually requested cards show current modes. Mode commands refresh the latest automatic card; a button click also refreshes its originating card. Older manual cards need not update until clicked.
- Preserve existing command IDs, responses, and previous automatic-card button removal.

# Technical Design

### Approach
`SongEmbedFactory.getMusicButtons()` currently creates static labeled buttons. `MusicCommandListener` handles both explicit mode commands and button toggles, while `NowPlayingAnnouncer` asynchronously posts cards from the audio thread.

Use the selected audio-event snapshot approach: capture modes at track start and pass them with the song, without calling back into the player on the audio thread. Publish an immutable, monotonically versioned mode snapshot so delayed song-start and Discord callbacks cannot overwrite newer modes. Store and update it atomically in the scheduler; preserve one-time shuffle behavior and existing repeat-single event suppression.

The announcer tracks the newest snapshot and latest automatic message. Serialize/coalesce component edits per message, reconcile changes that occur while a card is being sent, and ensure retiring an automatic card cannot be undone by a late edit. Deduplicate updates when the clicked card is the automatic card. Continue asynchronous JDA requests and tolerate deleted messages, missing channels, and permission failures without disrupting playback.

### Contracts
- `PlaybackModes(RepeatOption repeat, ShuffleOption shuffle, long revision)`: shuffle is `OFF` or `CONTINUOUS`; revision advances on persistent mode changes.
- `SongStartEvent(SongMetadata song, PlaybackModes modes)`: passed to `GuildAudioPlayer.setSongStartListener` and returned by its listener accessor. Add `GuildAudioPlayer.getPlaybackModes()` for command and manual-card snapshots; preserve existing mode methods.
- `SongEmbedFactory.getMusicButtons(PlaybackModes modes)`: constructs the existing command IDs with mode-dependent emoji and styling.
- Add an optional originating button message to `CommandContext`; `ButtonCommandContext` supplies it and other contexts return empty. Component edits remain separate from the existing ephemeral interaction acknowledgment.

### Files
- Add the snapshot and event records under `domain/src/main/java/com/tavern/domain/model/audio/`; update `GuildAudioPlayer.java`.
- Update `audio/src/main/java/com/tavern/audio/LavaTrackScheduler.java` and `GuildLavaPlayer.java`.
- Update `discord/src/main/java/com/tavern/discord/listeners/music/{SongEmbedFactory,NowPlayingAnnouncer,MusicCommandListener}.java` and `discord/src/main/java/com/tavern/discord/layer/{ButtonCommandContext,command/CommandContext}.java`.
- Update `AGENTS.md` to describe stateful song buttons and event snapshots; add or update affected Spock specifications.

### Flow
```mermaid
graph LR
Scheduler -->|song and modes| GuildPlayer
GuildPlayer --> Announcer
Commands -->|mode snapshot| Announcer
Button --> Commands
Announcer --> Cards
Commands -->|initial modes| ManualCard
```

# Testing

### Automated validation
- Extend `LavaTrackSchedulerTest` for coherent mode snapshots, revision ordering, shuffle-once, repeat-single suppression, and listener failures.
- Add Spock coverage for each button's emoji, style, ID, and repeat/shuffle transitions; update `TavernSlashCommandCacheTest` for the new factory signature.
- Test slash, message, and button mode changes, clicked versus automatic cards, unchanged responses, and missing-player behavior.
- Simulate delayed sends and edits, concurrent updates, card replacement, duplicate targets, deleted messages, and request failures; verify old buttons are not restored and latest modes win.
- Run `./gradlew :audio:test :discord:test` and `./gradlew build`.

# Delivery Steps

### ✓ Step 1: Add versioned playback state to song-start events
Song-start events carry coherent playback modes without player callbacks from the audio thread.

- Add domain snapshot and event records and extend the `GuildAudioPlayer` contract.
- Update `LavaTrackScheduler` and `GuildLavaPlayer` to atomically maintain and emit versioned repeat and continuous-shuffle state.
- Adapt the existing announcer callback to the new event contract and preserve repeat-single behavior.
- Extend audio Spock tests for snapshots, mode changes, and track-start behavior.

### ✓ Step 2: Render stateful icons on song cards
New automatic and manual song cards render the appropriate repeat and shuffle icons.

- Update `SongEmbedFactory` to use emoji-only buttons, muted off styles, and unchanged command IDs.
- Supply snapshots for automatic and manually requested cards in `NowPlayingAnnouncer` and `MusicCommandListener`.
- Add button rendering tests and update command-cache routing tests.

### ✓ Step 3: Synchronize automatic card updates
The latest automatic card reflects the newest playback modes despite asynchronous sends and edits.

- Add version-aware snapshot handling and component refresh to `NowPlayingAnnouncer`.
- Coalesce or serialize edits and reconcile mode changes during card delivery.
- Preserve previous-card cleanup and handle missing or inaccessible messages safely.
- Add tests for delayed callbacks, replacement, stale events, and failed requests.

### ✓ Step 4: Refresh cards after mode commands and clicks
Mode commands update the automatic card, and button clicks also update their originating card.

- Expose an optional source message through `CommandContext` and implement it for buttons without changing acknowledgment behavior.
- Connect repeat and shuffle handlers to the announcer refresh path, deduplicating the automatic and clicked targets.
- Test command sources, transitions, one-time shuffle, missing players, and concurrent clicks.
- Update `AGENTS.md` and run the affected tests and full Gradle build.