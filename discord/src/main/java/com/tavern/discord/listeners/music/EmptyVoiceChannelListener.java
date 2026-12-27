package com.tavern.discord.listeners.music;

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import com.tavern.domain.model.audio.GuildAudioPlayer;
import com.tavern.domain.model.guild.GuildId;
import com.tavern.domain.model.guild.GuildService;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.GuildVoiceState;
import net.dv8tion.jda.api.entities.channel.middleman.AudioChannel;
import net.dv8tion.jda.api.events.guild.voice.GuildVoiceUpdateEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Stops the guild's player (clearing the queue) and leaves the voice channel once no users (only bots) are left in the
 * bot's voice channel for {@code gracePeriod}. Leaving is cancelled when a user joins again before that.
 */
public final class EmptyVoiceChannelListener extends ListenerAdapter implements AutoCloseable {
    private static final XLogger logger = XLoggerFactory.getXLogger(EmptyVoiceChannelListener.class);

    public static final Duration DEFAULT_GRACE_PERIOD = Duration.ofSeconds(30);

    private final GuildService guildService;
    private final Duration gracePeriod;
    private final ScheduledExecutorService scheduler;
    private final Map<String, ScheduledFuture<?>> pendingLeaves = new HashMap<>();

    public EmptyVoiceChannelListener(GuildService guildService) {
        this(guildService, DEFAULT_GRACE_PERIOD, Executors.newSingleThreadScheduledExecutor(new ThreadFactoryBuilder()
            .setNameFormat("Empty Voice Channel")
            .setDaemon(true)
            .build()));
    }

    EmptyVoiceChannelListener(GuildService guildService, Duration gracePeriod, ScheduledExecutorService scheduler) {
        this.guildService = guildService;
        this.gracePeriod = gracePeriod;
        this.scheduler = scheduler;
    }

    @Override
    public void onGuildVoiceUpdate(GuildVoiceUpdateEvent event) {
        // Covers users joining / leaving / moving as well as the bot itself joining, moving or being disconnected
        check(event.getGuild());
    }

    synchronized void check(Guild guild) {
        Optional<AudioChannel> channel = connectedChannel(guild);
        if (channel.isEmpty() || hasUsers(channel.get())) {
            ScheduledFuture<?> pending = pendingLeaves.remove(guild.getId());
            if (pending != null) {
                pending.cancel(false);
                logger.debug("Cancelled leaving the voice channel in guild {}", guild.getId());
            }
        } else if (!pendingLeaves.containsKey(guild.getId())) {
            logger.debug("Voice channel {} in guild {} is empty, leaving in {}", channel.get().getId(), guild.getId(), gracePeriod);
            pendingLeaves.put(guild.getId(), scheduler.schedule(() -> leaveIfEmpty(guild), gracePeriod.toMillis(), TimeUnit.MILLISECONDS));
        }
    }

    synchronized void leaveIfEmpty(Guild guild) {
        pendingLeaves.remove(guild.getId());
        Optional<AudioChannel> channel = connectedChannel(guild);
        if (channel.isEmpty() || hasUsers(channel.get())) {
            return;
        }
        logger.info("Leaving empty voice channel {} in guild {}", channel.get().getId(), guild.getId());
        try {
            guildService.getAudioPlayer(new GuildId(guild.getId()))
                .ifPresentOrElse(GuildAudioPlayer::stop, () -> guild.getAudioManager().closeAudioConnection());
        } catch (RuntimeException ex) {
            logger.error("Failed to leave empty voice channel in guild {}", guild.getId(), ex);
        }
    }

    @Override
    public void close() {
        scheduler.shutdownNow();
    }

    private static Optional<AudioChannel> connectedChannel(Guild guild) {
        return Optional.ofNullable(guild.getSelfMember().getVoiceState())
            .map(GuildVoiceState::getChannel);
    }

    private static boolean hasUsers(AudioChannel channel) {
        return channel.getMembers().stream().anyMatch(member -> !member.getUser().isBot());
    }
}
