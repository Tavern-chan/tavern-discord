package com.tavern.audio;

import com.sedmelluq.discord.lavaplayer.player.AudioPlayer;
import com.sedmelluq.discord.lavaplayer.player.event.AudioEventAdapter;
import com.sedmelluq.discord.lavaplayer.tools.FriendlyException;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackEndReason;
import com.tavern.domain.model.audio.PlaybackModes;
import com.tavern.domain.model.audio.RepeatOption;
import com.tavern.domain.model.audio.ShuffleOption;
import com.tavern.domain.model.audio.SongStartEvent;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Queue of tracks for a single {@link AudioPlayer}. Starts the next track when the current one ends, taking the repeat
 * and shuffle modes into account.
 * <p>
 * While continuous shuffle is on, the queue is kept in a shuffled order: enabling it shuffles the queue and tracks added
 * to the end of the queue are inserted at random positions, so the queue always shows the order tracks will play in.
 * <p>
 * Note: The audio player is never called while holding {@code lock}. Lavaplayer dispatches track end events while
 * holding its own internal lock, so calling into the player while holding ours could deadlock.
 */
public class LavaTrackScheduler extends AudioEventAdapter {
    private static final XLogger logger = XLoggerFactory.getXLogger(LavaTrackScheduler.class);

    private final AudioPlayer player;
    private final Random random;
    private final Consumer<SongStartEvent> onNewTrack;
    private final Object lock = new Object();
    private final LinkedList<AudioTrack> queue = new LinkedList<>();

    private final AtomicReference<PlaybackModes> playbackModes = new AtomicReference<>(
        new PlaybackModes(RepeatOption.OFF, ShuffleOption.OFF, 0)
    );
    /**
     * Set while the current track is restarted because of {@link RepeatOption#SINGLE}, so its start isn't reported
     */
    private volatile boolean repeatingSingle = false;

    public LavaTrackScheduler(AudioPlayer player) {
        this(player, new Random());
    }

    public LavaTrackScheduler(AudioPlayer player, Random random) {
        this(player, random, track -> {});
    }

    /**
     * @param onNewTrack Called when a different track starts playing, but not when a track is restarted because of
     *                   {@link RepeatOption#SINGLE}. Runs on the audio player's thread.
     */
    public LavaTrackScheduler(AudioPlayer player, Random random, Consumer<SongStartEvent> onNewTrack) {
        this.player = player;
        this.random = random;
        this.onNewTrack = Objects.requireNonNull(onNewTrack);
    }

    /**
     * Add tracks to the end of the queue, or at random positions while continuous shuffle is on. Starts playing if
     * nothing is playing.
     */
    public void queue(List<AudioTrack> tracks) {
        synchronized (lock) {
            tracks.forEach(this::addToQueue);
        }
        startIfIdle();
    }

    /**
     * Add tracks to the start of the queue, preserving their order. Starts playing if nothing is playing.
     */
    public void queueFirst(List<AudioTrack> tracks) {
        synchronized (lock) {
            queue.addAll(0, tracks);
        }
        startIfIdle();
    }

    /**
     * Skip the current track and the next {@code count - 1} queued tracks
     */
    public void skip(int count) {
        if (count < 1) {
            throw new IllegalArgumentException("Must skip at least 1 song");
        }

        AudioTrack current = player.getPlayingTrack();
        RepeatOption repeat = getRepeat();
        synchronized (lock) {
            List<AudioTrack> skipped = new ArrayList<>();
            if (null != current) {
                skipped.add(current);
            }
            for (int i = 1; i < count && !queue.isEmpty(); i++) {
                skipped.add(queue.poll());
            }
            // Skipped songs are still part of a repeating playlist
            if (RepeatOption.PLAYLIST == repeat) {
                skipped.forEach(track -> addToQueue(track.makeClone()));
            }
        }

        AudioTrack next = pollNext();
        if (null != next) {
            player.startTrack(next, false);
        } else {
            player.stopTrack();
        }
    }

    /**
     * Remove queued tracks between {@code start} (inclusive) and {@code end} (exclusive)
     */
    public void remove(int start, int end) {
        synchronized (lock) {
            if (start < 0 || end > queue.size() || start > end) {
                throw new IndexOutOfBoundsException("Invalid range [%d, %d) for a queue of %d songs".formatted(start, end, queue.size()));
            }
            queue.subList(start, end).clear();
        }
    }

    public void clear() {
        synchronized (lock) {
            queue.clear();
        }
    }

    /**
     * Turns repeat and continuous shuffle off and clears the queue. The modes are reset first, so a track ending
     * concurrently isn't re-queued by a repeating playlist after the queue was cleared.
     */
    public void reset() {
        updatePlaybackModes(modes -> withShuffle(withRepeat(modes, RepeatOption.OFF), ShuffleOption.OFF));
        clear();
    }

    public void shuffle(ShuffleOption option) {
        Objects.requireNonNull(option);
        switch (option) {
            case ONCE -> {
                synchronized (lock) {
                    Collections.shuffle(queue, random);
                }
            }
            case CONTINUOUS -> {
                updatePlaybackModes(modes -> withShuffle(modes, ShuffleOption.CONTINUOUS));
                shuffleQueueIfContinuous();
            }
            case OFF -> updatePlaybackModes(modes -> withShuffle(modes, ShuffleOption.OFF));
        }
    }

    /**
     * Atomically toggles continuous shuffle on or off
     */
    public void toggleShuffle() {
        updatePlaybackModes(modes -> withShuffle(
            modes,
            ShuffleOption.CONTINUOUS == modes.shuffle() ? ShuffleOption.OFF : ShuffleOption.CONTINUOUS
        ));
        shuffleQueueIfContinuous();
    }

    public ShuffleOption getShuffle() {
        return playbackModes.get().shuffle();
    }

    public void repeat(RepeatOption option) {
        Objects.requireNonNull(option);
        updatePlaybackModes(modes -> withRepeat(modes, option));
    }

    /**
     * Atomically cycles the repeat mode {@code OFF -> SINGLE -> PLAYLIST -> OFF}
     */
    public void nextRepeat() {
        updatePlaybackModes(modes -> withRepeat(modes, switch (modes.repeat()) {
            case OFF -> RepeatOption.SINGLE;
            case SINGLE -> RepeatOption.PLAYLIST;
            case PLAYLIST -> RepeatOption.OFF;
        }));
    }

    public RepeatOption getRepeat() {
        return playbackModes.get().repeat();
    }

    public PlaybackModes getPlaybackModes() {
        return playbackModes.get();
    }

    public boolean isContinuousShuffle() {
        return ShuffleOption.CONTINUOUS == playbackModes.get().shuffle();
    }

    /**
     * @return A copy of the queued tracks, not including the currently playing track
     */
    public List<AudioTrack> getQueue() {
        synchronized (lock) {
            return List.copyOf(queue);
        }
    }

    @Override
    public void onTrackEnd(AudioPlayer player, AudioTrack track, AudioTrackEndReason endReason) {
        if (!endReason.mayStartNext) {
            return;
        }

        // Don't repeat tracks that failed to load, they would most likely fail again
        boolean canRepeat = AudioTrackEndReason.LOAD_FAILED != endReason;
        RepeatOption repeat = getRepeat();
        if (canRepeat && RepeatOption.SINGLE == repeat) {
            repeatingSingle = true;
            if (!player.startTrack(track.makeClone(), false)) {
                repeatingSingle = false;
            }
            return;
        }
        if (canRepeat && RepeatOption.PLAYLIST == repeat) {
            synchronized (lock) {
                addToQueue(track.makeClone());
            }
        }

        AudioTrack next = pollNext();
        if (null != next) {
            player.startTrack(next, false);
        }
    }

    @Override
    public void onTrackStart(AudioPlayer player, AudioTrack track) {
        if (repeatingSingle) {
            repeatingSingle = false;
            return;
        }

        // Never hold the lock here, and don't let a failing listener break playback
        try {
            PlaybackModes modes = playbackModes.get();
            onNewTrack.accept(new SongStartEvent(LavaplayerSongMetadata.of(track), modes));
        } catch (RuntimeException ex) {
            logger.warn("Track start listener failed for '{}'", track.getInfo().title, ex);
        }
    }

    @Override
    public void onPlayerPause(AudioPlayer player) {
        syncPaused(player);
    }

    @Override
    public void onPlayerResume(AudioPlayer player) {
        syncPaused(player);
    }

    /**
     * Reads the player's current state instead of trusting the event, so racing pause and resume events still end up
     * with the player's final state
     */
    private void syncPaused(AudioPlayer player) {
        updatePlaybackModes(modes -> withPaused(modes, player.isPaused()));
    }

    @Override
    public void onTrackException(AudioPlayer player, AudioTrack track, FriendlyException exception) {
        logger.warn("Failed to play track '{}'", track.getInfo().title, exception);
    }

    private void startIfIdle() {
        if (null != player.getPlayingTrack()) {
            return;
        }

        AudioTrack next = pollNext();
        if (null != next && !player.startTrack(next, true)) {
            // Another track was started concurrently, put this one back
            synchronized (lock) {
                queue.addFirst(next);
            }
        }
    }

    /**
     * The queue is already in shuffled order while continuous shuffle is on, so the next track is always the first one
     */
    private AudioTrack pollNext() {
        synchronized (lock) {
            return queue.poll();
        }
    }

    /**
     * Must be called while holding {@code lock}
     */
    private void addToQueue(AudioTrack track) {
        if (isContinuousShuffle()) {
            queue.add(random.nextInt(queue.size() + 1), track);
        } else {
            queue.addLast(track);
        }
    }

    private void shuffleQueueIfContinuous() {
        synchronized (lock) {
            if (isContinuousShuffle()) {
                Collections.shuffle(queue, random);
            }
        }
    }

    private void updatePlaybackModes(java.util.function.UnaryOperator<PlaybackModes> update) {
        playbackModes.updateAndGet(update);
    }

    private static PlaybackModes withRepeat(PlaybackModes current, RepeatOption repeat) {
        if (current.repeat() == repeat) {
            return current;
        }
        return new PlaybackModes(repeat, current.shuffle(), current.paused(), current.revision() + 1);
    }

    private static PlaybackModes withShuffle(PlaybackModes current, ShuffleOption shuffle) {
        if (current.shuffle() == shuffle) {
            return current;
        }
        return new PlaybackModes(current.repeat(), shuffle, current.paused(), current.revision() + 1);
    }

    private static PlaybackModes withPaused(PlaybackModes current, boolean paused) {
        if (current.paused() == paused) {
            return current;
        }
        return new PlaybackModes(current.repeat(), current.shuffle(), paused, current.revision() + 1);
    }
}
