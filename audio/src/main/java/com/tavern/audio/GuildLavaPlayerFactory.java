package com.tavern.audio;

import com.sedmelluq.discord.lavaplayer.player.AudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.player.DefaultAudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.source.AudioSourceManagers;
import com.tavern.domain.model.audio.GuildAudioPlayer;
import com.tavern.domain.model.discord.DiscordInterface;
import com.tavern.domain.model.guild.GuildId;
import dev.lavalink.youtube.YoutubeAudioSourceManager;

/**
 * Creates lavaplayer backed audio players for guilds. All players share a single {@link AudioPlayerManager}.
 */
public final class GuildLavaPlayerFactory implements AutoCloseable {
    private final DiscordInterface discordInterface;
    private final AudioPlayerManager audioPlayerManager;

    public GuildLavaPlayerFactory(DiscordInterface discordInterface) {
        this.discordInterface = discordInterface;
        this.audioPlayerManager = new DefaultAudioPlayerManager();

        // Use the maintained youtube source instead of lavaplayer's deprecated built-in one
        audioPlayerManager.registerSourceManager(new YoutubeAudioSourceManager());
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
