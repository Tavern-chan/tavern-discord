---
sessionId: session-261127-225120-1s4f
---

# Requirements

### Overview & Goals
Whenever the bot starts playing a **new** song, it posts the song card from `/music now-playing` (`SongEmbedFactory.sendPlaying` plus the Shuffle/Repeat/Play-Pause/Skip buttons) in the text channel where music was last requested.

### Scope
**In scope**
- Post the card for the first song, on auto-advance, after a skip or play-now, and when repeat-playlist starts the queue over.
- Remove the buttons from the previous automatic card when a new one is posted, but keep the message.
- The card goes to the channel of the most recent `/music play`, `/music play-now` or message-command play (`$play`, `$p`, `$pn`).

**Out of scope**
- Changing the `/music now-playing` reply. It stays as it is, and its buttons aren't removed.
- Removing buttons when playback stops or the queue runs out.
- Changing the card's layout.

### User Stories
- As a listener, I want to see which song just started, with its controls, without typing `/music now-playing`.
- As a channel member, I want only the current song's card to have working buttons, so old cards aren't confusing.

### Functional Requirements
- When a track starts, the bot sends one message with the embed and the music buttons.
- When repeat-single restarts the same song, **no** new card is posted.
- When a new card is posted, the previous automatic card is edited to have no buttons. Its embed stays.
- If the previous card has been deleted or can't be edited, the new card is still sent.
- If the bot can't send to the stored channel (deleted, no permission), it logs a warning and playback isn't affected.
- Playing from another channel moves the following cards to that channel. The last card in the old channel still has its buttons removed when the next card is posted.

# Technical Design

### Current Implementation
- Tracks start in `audio/.../LavaTrackScheduler` (`startIfIdle`, `onTrackEnd`, `skip`), which extends lavaplayer's `AudioEventAdapter`. Repeat-single restarts by calling `player.startTrack(track.makeClone(), false)`.
- `GuildLavaPlayer` (which implements the domain's `GuildAudioPlayer`) creates the scheduler. One player per guild is cached through `GuildService`/`GuildServiceCache`.
- `MusicCommandListener.play()` has `context.getChannel()`/`context.getJDA()` and calls `player.join(...)` and then `player.play(...)`. The first song starts **synchronously** inside `play()` (`startIfIdle`).
- `SongEmbedFactory.sendPlaying(SongMetadata)` and `getMusicButtons()` build the card. Nothing posts it automatically today.

### Key Decisions
- **Player callback (your choice):** the domain `GuildAudioPlayer` gets a song-started listener. Sending messages stays in `discord`; `audio` and `domain` only see a `Consumer<SongMetadata>`.
- **Detecting new songs in the scheduler:** `LavaTrackScheduler` overrides `onTrackStart`. It notifies unless the start came from its own repeat-single restart, tracked with a `volatile` flag that is set just before that `startTrack` call and cleared in `onTrackStart`.
- **One announcer per player:** a `NowPlayingAnnouncer` object holds the JDA instance, the target channel ID and the last card's channel and message IDs. `play()` reuses the existing announcer and only updates its channel, so the "previous card" is still tracked across commands.
- **Edit, don't delete (your choice):** the previous card is edited with `editMessageComponentsById(id).setComponents()` (no components). Failures are ignored and logged at debug level.

### Data Models / Contracts
```java
// domain: GuildAudioPlayer
/** Called when a different song starts playing (not on repeat-single restarts). Replaces any previous listener. */
void setSongStartListener(@Nullable Consumer<SongMetadata> listener);
Optional<Consumer<SongMetadata>> getSongStartListener();

// audio: LavaTrackScheduler
public LavaTrackScheduler(AudioPlayer player, Random random, Consumer<AudioTrack> onNewTrack)
@Override public void onTrackStart(AudioPlayer player, AudioTrack track)

// discord: listeners/music/NowPlayingAnnouncer
final class NowPlayingAnnouncer implements Consumer<SongMetadata> {
    NowPlayingAnnouncer(JDA jda, String channelId);
    synchronized void setChannel(String channelId);
    @Override public synchronized void accept(SongMetadata song); // strip buttons from previous card, send new card, remember its id on success
}
```

### Proposed Changes
- **`LavaTrackScheduler`:** new constructor parameter `onNewTrack`. The existing constructors pass a no-op. `onTrackStart` calls it inside a try/catch so a failing listener can't break playback. It never takes `lock` (see the class's deadlock note).
- **`GuildLavaPlayer`:** keeps a `volatile Consumer<SongMetadata>` and passes the scheduler a callback that maps the track to `LavaplayerSongMetadata.of(track)` and calls the listener if one is set. Implements the setter and getter.
- **`NowPlayingAnnouncer` (new, `discord/.../listeners/music`):** finds the channel with `jda.getChannelById(GuildMessageChannel.class, id)`. If the channel is missing, it logs a warning. Otherwise it removes the buttons from the previous card (by its stored channel and message ID) and sends `sendMessageEmbeds(SongEmbedFactory.sendPlaying(song)).setComponents(SongEmbedFactory.getMusicButtons())`. The new message ID is stored in the success callback. Everything uses `queue()`, never `complete()`, because it runs on lavaplayer's thread.
- **`MusicCommandListener.play()`:** after `getOrCreateAudioPlayer`, and **before** `player.play/playNow`, it gets the announcer from `getSongStartListener()` and updates its channel, or sets a new `NowPlayingAnnouncer(context.getJDA(), context.getChannel().getId())`.
- **`AGENTS.md`:** one bullet under Discord commands describing the automatic now-playing cards.

### Architecture Diagram
```mermaid
graph LR
  MCL[MusicCommandListener.play] -->|set or update| NPA[NowPlayingAnnouncer]
  MCL -->|setSongStartListener| GLP[GuildLavaPlayer]
  LP[lavaplayer AudioPlayer] -->|onTrackStart| LTS[LavaTrackScheduler]
  LTS -->|onNewTrack unless repeat-single| GLP
  GLP -->|SongMetadata| NPA
  NPA -->|strip buttons, send card| CH[Text channel]
```

### Risks
- **Threading:** `onTrackStart` runs on lavaplayer threads. The announcer is `synchronized`, its work is short and fully async through JDA `queue()`, and it never calls back into the player.
- **Race on the previous card:** if two songs start quickly (e.g. `$skip 1` twice), the message ID from the first send may arrive after the second card is posted. Remembering the ID only in the success callback, inside `synchronized`, and stripping the replaced card when a later ID arrives keeps at most one card with buttons in the normal case. This is best effort.
- **Double message on the first play:** the user sees the "Added X to the queue" reply and also the card. That is expected.

# Testing

### Validation Approach
Spock specifications for the scheduler's start detection (the logic that's new and easy to get wrong), then `./gradlew :audio:test :discord:test` and `./gradlew build`. Discord message sending can't be checked without a live server and is reviewed by reading the code.

### Key Scenarios (new `audio/src/test/groovy/com/tavern/audio/LavaTrackSchedulerTest.groovy`, mocking `AudioPlayer`/`AudioTrack`)
- `onTrackStart` for a queued track notifies `onNewTrack` once.
- Repeat-single: `onTrackEnd(FINISHED)` followed by `onTrackStart(clone)` does **not** notify. The next real track afterwards does.
- Repeat-playlist wrap-around and skip notify normally.
- An exception thrown by the listener is caught and doesn't propagate.

### Edge Cases
- No listener set on `GuildLavaPlayer`: nothing happens and nothing throws.
- The existing `discord` tests (command cache, help text, buttons) still pass unchanged.

# Delivery Steps

### ✓ Step 1: Emit song-start events from the audio player
`GuildAudioPlayer` reports each newly started song to a listener, skipping repeat-single restarts.
- Add `setSongStartListener(@Nullable Consumer<SongMetadata>)` and `getSongStartListener()` to `domain/.../GuildAudioPlayer`.
- `LavaTrackScheduler`: add an `onNewTrack` constructor parameter (no-op in the existing constructors), override `onTrackStart`, and use a `volatile` repeat-single flag set before the clone restart in `onTrackEnd`. Wrap the listener call in try/catch and never take `lock` while calling it.
- `GuildLavaPlayer`: hold a `volatile` listener, map the track with `LavaplayerSongMetadata.of`, and implement the setter and getter.
- Add `audio/src/test/groovy/com/tavern/audio/LavaTrackSchedulerTest.groovy` covering normal starts, no notification on repeat-single, repeat-playlist and skip, and listener exceptions.
- Run `./gradlew :audio:test`.

### ✓ Step 2: Post now-playing cards from the music commands
Starting a new song posts the card with buttons in the channel of the last play command, and removes the buttons from the previous card.
- New `discord/.../listeners/music/NowPlayingAnnouncer` (`Consumer<SongMetadata>`): stores JDA, the target channel ID and the last card's channel and message IDs, with synchronized `setChannel` and `accept`.
- `accept`: look up the `GuildMessageChannel` (warn if missing), `editMessageComponentsById(prev).setComponents()` (ignore failures), send `SongEmbedFactory.sendPlaying` with `getMusicButtons()`, and store the new message ID on success. All JDA calls are async `queue()`.
- `MusicCommandListener.play()`: before `play`/`playNow`, reuse the player's existing announcer and update its channel, or set a new one using `context.getJDA()` and `context.getChannel().getId()`.
- Add a bullet to the Discord commands section of `AGENTS.md` about the automatic now-playing cards.
- Run `./gradlew :audio:test :discord:test`, then `./gradlew build`.