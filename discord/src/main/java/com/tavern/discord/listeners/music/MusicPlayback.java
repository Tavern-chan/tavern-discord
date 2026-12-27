package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.command.CommandContext;
import com.tavern.domain.model.audio.GuildAudioPlayer;
import com.tavern.domain.model.audio.song.Song;
import com.tavern.domain.model.audio.song.SongLoadException;
import com.tavern.domain.model.audio.song.SongMetadata;
import com.tavern.domain.model.discord.UserId;
import com.tavern.domain.model.discord.VoiceChannelId;
import com.tavern.domain.model.guild.GuildId;
import com.tavern.domain.model.guild.GuildService;
import net.dv8tion.jda.api.entities.GuildVoiceState;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.middleman.AudioChannel;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Queues songs for a command: joins the invoking user's voice channel, posts now-playing cards in the command's
 * channel and replies with what was added.
 */
public final class MusicPlayback {
    private static final XLogger logger = XLoggerFactory.getXLogger(MusicPlayback.class);

    static final String JOIN_VOICE_CHANNEL = "Join a voice channel first";

    private final CommandContext context;
    private final GuildService guildService;
    private final GuildId guildId;

    public MusicPlayback(CommandContext context, GuildService guildService, GuildId guildId) {
        this.context = context;
        this.guildService = guildService;
        this.guildId = guildId;
    }

    /**
     * @return The voice channel of the invoking user, empty if they aren't in one
     */
    public Optional<AudioChannel> getVoiceChannel() {
        return Optional.ofNullable(context.getMember())
            .map(Member::getVoiceState)
            .map(GuildVoiceState::getChannel);
    }

    /**
     * Queue a song and reply with the result
     * @param song The song to queue
     * @param description Describes the song in error replies, e.g. the query or alias
     * @param now Whether to queue the song at the start of the queue
     */
    public void play(Song song, String description, boolean now) {
        Optional<AudioChannel> channel = getVoiceChannel();
        if (channel.isEmpty()) {
            context.replyEphemeral(JOIN_VOICE_CHANNEL);
            return;
        }

        // Loading songs can take longer than discord's 3 second reply deadline
        context.deferReply();
        try {
            GuildAudioPlayer player = guildService.getOrCreateAudioPlayer(guildId, new UserId(context.getUser().getId()));
            player.join(new VoiceChannelId(channel.get().getId()));
            announceInThisChannel(player);

            List<SongMetadata> songs = now ? player.playNow(song) : player.play(song);
            String position = now ? "the start of the queue" : "the queue";
            String message = 1 == songs.size()
                ? "Added %s to %s".formatted(format(songs.getFirst()), position)
                : "Added %d songs to %s".formatted(songs.size(), position);
            context.reply(message);
        } catch (SongLoadException | IllegalStateException ex) {
            logger.debug("Failed to play '{}'", description, ex);
            context.reply(ex.getMessage());
        } catch (RuntimeException ex) {
            logger.error("Failed to play '{}'", description, ex);
            context.reply("Failed to play '%s'".formatted(description));
        }
    }

    /**
     * Post the cards of the following songs to this channel. Reuses the player's announcer, so the previous card still
     * gets its buttons removed. Must run before the song is queued, since the first song starts right away.
     */
    private void announceInThisChannel(GuildAudioPlayer player) {
        String channelId = context.getChannel().getId();
        player.getSongStartListener()
            .filter(NowPlayingAnnouncer.class::isInstance)
            .map(NowPlayingAnnouncer.class::cast)
            .ifPresentOrElse(
                announcer -> announcer.setChannel(channelId),
                () -> player.setSongStartListener(new NowPlayingAnnouncer(context.getJDA(), channelId))
            );
    }

    public static String format(SongMetadata song) {
        String length = song.isStream() ? "live" : formatDuration(song.getDuration());
        return format(song.getTitle(), song.getArtist(), length);
    }

    public static String format(String title, String artist, Duration duration) {
        return format(title, artist, formatDuration(duration));
    }

    public static String formatDuration(Duration duration) {
        return duration.toHoursPart() > 0
            ? "%d:%02d:%02d".formatted(duration.toHours(), duration.toMinutesPart(), duration.toSecondsPart())
            : "%d:%02d".formatted(duration.toMinutes(), duration.toSecondsPart());
    }

    private static String format(String title, String artist, String length) {
        return "**%s** by %s (%s)".formatted(title, artist, length);
    }
}
