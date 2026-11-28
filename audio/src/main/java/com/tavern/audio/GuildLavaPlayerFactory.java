package com.tavern.audio;

import com.sedmelluq.discord.lavaplayer.player.AudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.player.DefaultAudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.source.AudioSourceManagers;
import com.tavern.domain.model.audio.GuildAudioPlayer;
import com.tavern.domain.model.discord.DiscordInterface;
import com.tavern.domain.model.guild.GuildId;
import dev.lavalink.youtube.YoutubeAudioSourceManager;
import dev.lavalink.youtube.clients.*;
import dev.lavalink.youtube.clients.skeleton.Client;

/**
 * Creates lavaplayer backed audio players for guilds. All players share a single {@link AudioPlayerManager}.
 */
public final class GuildLavaPlayerFactory implements AutoCloseable {
    private final DiscordInterface discordInterface;
    private final AudioPlayerManager audioPlayerManager;

    /**
     * Clients used to resolve youtube tracks, queried in the order they are declared.
     * The library defaults (MUSIC, ANDROID_VR, WEB, WEBEMBEDDED) leave no working
     * fallback when youtube tightens its restrictions, which results in
     * AllClientsFailedException for every track. ANDROID and IOS are added as
     * fallbacks, MUSIC is kept for the ytmsearch: prefix.
     */
    private static final Client[] YOUTUBE_CLIENTS = new Client[] {
        new Music(),
        new AndroidVr(),
        // Broken with no fix, don't include
        // new Android(),
        new Ios(),
        new Web(),
        new MWeb(),
        new WebEmbedded(),
    };

    public GuildLavaPlayerFactory(DiscordInterface discordInterface) {
        this.discordInterface = discordInterface;
        this.audioPlayerManager = new DefaultAudioPlayerManager();

        // Use the maintained youtube source instead of lavaplayer's deprecated built-in one
        audioPlayerManager.registerSourceManager(new YoutubeAudioSourceManager(true, true, true, YOUTUBE_CLIENTS));
        AudioSourceManagers.registerRemoteSources(
            audioPlayerManager,
            com.sedmelluq.discord.lavaplayer.source.youtube.YoutubeAudioSourceManager.class
        );
    }

    public GuildAudioPlayer create(GuildId guildId) {
        return new GuildLavaPlayer(discordInterface, guildId, audioPlayerManager);
    }

    @Override
    public void close() {
        audioPlayerManager.shutdown();
    }
}
