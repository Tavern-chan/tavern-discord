package com.tavern.audio;

import com.sedmelluq.discord.lavaplayer.player.AudioPlayer;
import com.sedmelluq.discord.lavaplayer.player.AudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.tavern.domain.model.audio.*;
import com.tavern.domain.model.audio.song.*;
import com.tavern.domain.model.discord.DiscordInterface;
import com.tavern.domain.model.discord.VoiceChannelId;
import com.tavern.domain.model.guild.GuildId;
import jakarta.annotation.Nullable;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.function.Consumer;

public class GuildLavaPlayer implements GuildAudioPlayer {
    private static final XLogger logger = XLoggerFactory.getXLogger(GuildLavaPlayer.class);

    private final DiscordInterface discordInterface;
    private final GuildId guildId;
    private final AudioPlayerManager audioPlayerManager;
    private final AudioPlayer audioPlayer;
    private final LavaTrackScheduler scheduler;
    private final AudioFrameSource frameSource;

    private volatile Consumer<SongStartEvent> songStartListener;

    public GuildLavaPlayer(DiscordInterface discordInterface, GuildId guildId, AudioPlayerManager audioPlayerManager) {
        this.discordInterface = discordInterface;
        this.guildId = guildId;
        this.audioPlayerManager = audioPlayerManager;
        this.audioPlayer = audioPlayerManager.createPlayer();
        this.scheduler = new LavaTrackScheduler(audioPlayer, new Random(), this::onNewTrack);
        this.audioPlayer.addListener(scheduler);
        this.frameSource = new LavaplayerFrameSource(audioPlayer);
    }

    @Override
    public void join(VoiceChannelId channelId) {
        discordInterface.joinVc(this.guildId, channelId, frameSource);
    }

    @Override
    public void leave() {
        discordInterface.leaveVc(this.guildId);
    }

    @Override
    public void stop() {
        scheduler.reset();
        audioPlayer.stopTrack();
        audioPlayer.setPaused(false);
        leave();
    }

    @Override
    public void pause() {
        audioPlayer.setPaused(true);
    }

    @Override
    public void resume() {
        audioPlayer.setPaused(false);
    }

    @Override
    public boolean isPaused() {
        return audioPlayer.isPaused();
    }

    @Override
    public void skip(int skip) {
        scheduler.skip(skip);
    }

    @Override
    public void remove(int start, int end) {
        scheduler.remove(start, end);
    }

    @Override
    public void clear() {
        scheduler.clear();
    }

    @Override
    public List<SongMetadata> play(Song song) {
        List<AudioTrack> tracks = load(song);
        scheduler.queue(tracks);
        return toMetadata(tracks);
    }

    @Override
    public List<SongMetadata> playNow(Song song) {
        List<AudioTrack> tracks = load(song);
        scheduler.queueFirst(tracks);
        return toMetadata(tracks);
    }

    @Override
    public Optional<SongMetadata> nowPlaying() {
        return Optional.ofNullable(audioPlayer.getPlayingTrack()).map(LavaplayerSongMetadata::of);
    }

    @Override
    public List<SongMetadata> getQueue() {
        return toMetadata(scheduler.getQueue());
    }

    @Override
    public void setSongStartListener(@Nullable Consumer<SongStartEvent> listener) {
        this.songStartListener = listener;
    }

    @Override
    public Optional<Consumer<SongStartEvent>> getSongStartListener() {
        return Optional.ofNullable(songStartListener);
    }

    @Override
    public PlaybackModes getPlaybackModes() {
        return scheduler.getPlaybackModes();
    }

    @Override
    public void weave(Song song) {
        throw new UnsupportedOperationException("Weave isn't supported yet.");
    }

    @Override
    public void playMode(String category) {
        throw new UnsupportedOperationException("Play mode isn't supported yet.");
    }

    @Override
    public void shuffle(ShuffleOption shuffleOption) {
        scheduler.shuffle(shuffleOption);
    }

    @Override
    public void toggleShuffleMode() {
        scheduler.toggleShuffle();
    }

    @Override
    public ShuffleOption getShuffleMode() {
        return scheduler.getShuffle();
    }

    @Override
    public void nextRepeatMode() {
        scheduler.nextRepeat();
    }

    @Override
    public RepeatOption getRepeatMode() {
        return scheduler.getRepeat();
    }

    @Override
    public void repeat(RepeatOption repeatOption) {
        scheduler.repeat(repeatOption);
    }

    private void onNewTrack(SongStartEvent event) {
        Consumer<SongStartEvent> listener = songStartListener;
        if (null != listener) {
            listener.accept(event);
        }
    }

    private List<AudioTrack> load(Song song) {
        List<AudioTrack> tracks = new LavaplayerSongReader(audioPlayerManager, audioPlayer).read(song);
        logger.debug("Loaded {} track(s) for guild {}", tracks.size(), guildId);
        return tracks;
    }

    private static List<SongMetadata> toMetadata(List<AudioTrack> tracks) {
        return tracks.stream()
            .<SongMetadata>map(LavaplayerSongMetadata::of)
            .toList();
    }
}
