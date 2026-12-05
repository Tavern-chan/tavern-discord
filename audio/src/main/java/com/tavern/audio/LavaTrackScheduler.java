package com.tavern.audio;

import com.sedmelluq.discord.lavaplayer.player.AudioPlayer;
import com.sedmelluq.discord.lavaplayer.player.event.AudioEventAdapter;
import com.sedmelluq.discord.lavaplayer.tools.FriendlyException;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackEndReason;
import com.tavern.domain.model.audio.RepeatOption;
import com.tavern.domain.model.audio.ShuffleOption;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.util.*;

/**
 * Queue of tracks for a single {@link AudioPlayer}. Starts the next track when the current one ends, taking the repeat
 * and shuffle modes into account.
 * <p>
 * Note: The audio player is never called while holding {@code lock}. Lavaplayer dispatches track end events while
 * holding its own internal lock, so calling into the player while holding ours could deadlock.
 */
public class LavaTrackScheduler extends AudioEventAdapter {
    private static final XLogger logger = XLoggerFactory.getXLogger(LavaTrackScheduler.class);

    private final AudioPlayer player;
    private final Random random;
    private final Object lock = new Object();
    private final LinkedList<AudioTrack> queue = new LinkedList<>();

    private volatile RepeatOption repeat = RepeatOption.OFF;
    private volatile boolean continuousShuffle = false;

    public LavaTrackScheduler(AudioPlayer player) {
        this(player, new Random());
    }

    public LavaTrackScheduler(AudioPlayer player, Random random) {
        this.player = player;
        this.random = random;
    }

    /**
     * Add tracks to the end of the queue. Starts playing if nothing is playing.
     */
    public void queue(List<AudioTrack> tracks) {
        synchronized (lock) {
            queue.addAll(tracks);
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
                skipped.forEach(track -> queue.addLast(track.makeClone()));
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

    public void shuffle(ShuffleOption option) {
        switch (option) {
            case ONCE -> {
                synchronized (lock) {
                    Collections.shuffle(queue, random);
                }
            }
            case CONTINUOUS -> continuousShuffle = true;
            case OFF -> continuousShuffle = false;
        }
    }

    public ShuffleOption getShuffle() {
        return continuousShuffle ? ShuffleOption.CONTINUOUS : ShuffleOption.OFF;
    }

    public void repeat(RepeatOption option) {
        this.repeat = Objects.requireNonNull(option);
    }

    public RepeatOption getRepeat() {
        return repeat;
    }

    public boolean isContinuousShuffle() {
        return continuousShuffle;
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
        RepeatOption repeat = this.repeat;
        if (canRepeat && RepeatOption.SINGLE == repeat) {
            player.startTrack(track.makeClone(), false);
            return;
        }
        if (canRepeat && RepeatOption.PLAYLIST == repeat) {
            synchronized (lock) {
                queue.addLast(track.makeClone());
            }
        }

        AudioTrack next = pollNext();
        if (null != next) {
            player.startTrack(next, false);
        }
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

    private AudioTrack pollNext() {
        synchronized (lock) {
            if (queue.isEmpty()) {
                return null;
            }
            return continuousShuffle
                ? queue.remove(random.nextInt(queue.size()))
                : queue.poll();
        }
    }
}
