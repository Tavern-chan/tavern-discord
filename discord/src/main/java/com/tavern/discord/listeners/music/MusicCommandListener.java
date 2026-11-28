package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.annotations.*;
import com.tavern.discord.layer.command.slash.*;
import com.tavern.discord.layer.command.slash.annotations.SlashCommandHandler;
import com.tavern.domain.model.audio.GuildAudioPlayer;
import com.tavern.domain.model.audio.song.*;
import com.tavern.domain.model.discord.UserId;
import com.tavern.domain.model.discord.VoiceChannelId;
import com.tavern.domain.model.guild.GuildId;
import com.tavern.domain.model.guild.GuildService;
import net.dv8tion.jda.api.entities.GuildVoiceState;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.middleman.AudioChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

public class MusicCommandListener implements SlashCommandListener {
    private static final XLogger logger = XLoggerFactory.getXLogger(MusicCommandListener.class);

    static final String COMMAND = "music";
    private static final Pattern URL_PATTERN = Pattern.compile("^https?://\\S+$", Pattern.CASE_INSENSITIVE);
    private static final int MAX_LISTED_SONGS = 10;
    private static final String NOTHING_PLAYING = "Nothing is playing";

    @Inject
    private GuildService guildService;

    @Context
    private SlashCommandInteractionEvent event;

    @Context
    private GuildId guildId;

    @Override
    public TavernSlashCommand getCommand(TavernSlashCommandFactory factory) {
        return factory.builder(COMMAND, "Play music in a voice channel")
            .addSubCommand(PlayCommand.class)
            .addSubCommand(PlayNowCommand.class)
            .addSimpleSubCommand("pause", "Pause the current song")
            .addSimpleSubCommand("resume", "Resume the current song")
            .addSubCommand(SkipCommand.class)
            .addSubCommand(RepeatCommand.class, sub -> addChoices(sub, RepeatCommand.MODE_OPTION, "single", "playlist", "off"))
            .addSubCommand(ShuffleCommand.class, sub -> addChoices(sub, ShuffleCommand.MODE_OPTION, "once", "continuous", "off"))
            .addSimpleSubCommand("clear", "Clear the queue")
            .addSimpleSubCommand("queue", "Show the current song and the queue")
            .addSimpleSubCommand("stop", "Stop playing, clear the queue and leave the voice channel")
            .build();
    }

    @SlashCommandHandler
    public void handle(PlayCommand command) {
        play(command.getSong(), false);
    }

    @SlashCommandHandler
    public void handle(PlayNowCommand command) {
        play(command.getSong(), true);
    }

    @SlashCommandHandler(command = COMMAND, subCommand = "pause")
    public String pause() {
        return withPlayer(player -> {
            player.pause();
            return "Paused";
        });
    }

    @SlashCommandHandler(command = COMMAND, subCommand = "resume")
    public String resume() {
        return withPlayer(player -> {
            player.resume();
            return "Resumed";
        });
    }

    @SlashCommandHandler(errorResponses = {
        @ErrorResponse(IllegalArgumentException.class)
    })
    public String handle(SkipCommand command) {
        return withPlayer(player -> {
            player.skip(command.getCount());
            return player.nowPlaying()
                .map(song -> "Skipped. Now playing " + format(song))
                .orElse("Skipped. The queue is empty");
        });
    }

    @SlashCommandHandler
    public String handle(RepeatCommand command) {
        return withPlayer(player -> {
            player.repeat(command.getMode());
            return switch (command.getMode()) {
                case SINGLE -> "Repeating the current song";
                case PLAYLIST -> "Repeating the queue";
                case OFF -> "Repeat disabled";
            };
        });
    }

    @SlashCommandHandler
    public String handle(ShuffleCommand command) {
        return withPlayer(player -> {
            player.shuffle(command.getMode());
            return switch (command.getMode()) {
                case ONCE -> "Shuffled the queue";
                case CONTINUOUS -> "Continuous shuffle enabled";
                case OFF -> "Continuous shuffle disabled";
            };
        });
    }

    @SlashCommandHandler(command = COMMAND, subCommand = "clear")
    public String clear() {
        return withPlayer(player -> {
            player.clear();
            return "Cleared the queue";
        });
    }

    @SlashCommandHandler(command = COMMAND, subCommand = "queue")
    public String queue() {
        return withPlayer(player -> {
            StringBuilder sb = new StringBuilder()
                .append("Now playing: ")
                .append(player.nowPlaying().map(MusicCommandListener::format).orElse("nothing"));

            List<SongMetadata> queue = player.getQueue();
            if (queue.isEmpty()) {
                return sb.append("\nThe queue is empty").toString();
            }
            sb.append("\nUp next:");
            for (int i = 0; i < Math.min(queue.size(), MAX_LISTED_SONGS); i++) {
                sb.append("\n").append(i + 1).append(". ").append(format(queue.get(i)));
            }
            if (queue.size() > MAX_LISTED_SONGS) {
                sb.append("\n...and %d more".formatted(queue.size() - MAX_LISTED_SONGS));
            }
            return sb.toString();
        });
    }

    @SlashCommandHandler(command = COMMAND, subCommand = "stop")
    public String stop() {
        return withPlayer(player -> {
            player.stop();
            return "Stopped";
        });
    }

    private void play(String query, boolean now) {
        Optional<AudioChannel> channel = Optional.ofNullable(event.getMember())
            .map(Member::getVoiceState)
            .map(GuildVoiceState::getChannel);
        if (channel.isEmpty()) {
            event.reply("Join a voice channel first").setEphemeral(true).queue();
            return;
        }

        // Loading songs can take longer than discord's 3 second reply deadline
        event.deferReply().queue();
        try {
            GuildAudioPlayer player = guildService.getOrCreateAudioPlayer(guildId, new UserId(event.getUser().getId()));
            player.join(new VoiceChannelId(channel.get().getId()));

            List<SongMetadata> songs = now ? player.playNow(toSong(query)) : player.play(toSong(query));
            String position = now ? "the start of the queue" : "the queue";
            String message = 1 == songs.size()
                ? "Added %s to %s".formatted(format(songs.getFirst()), position)
                : "Added %d songs to %s".formatted(songs.size(), position);
            event.getHook().editOriginal(message).queue();
        } catch (SongLoadException | IllegalStateException ex) {
            logger.debug("Failed to play '{}'", query, ex);
            event.getHook().editOriginal(ex.getMessage()).queue();
        } catch (RuntimeException ex) {
            logger.error("Failed to play '{}'", query, ex);
            event.getHook().editOriginal("Failed to play '%s'".formatted(query)).queue();
        }
    }

    private String withPlayer(Function<GuildAudioPlayer, String> action) {
        return guildService.getAudioPlayer(guildId)
            .map(action)
            .orElse(NOTHING_PLAYING);
    }

    static Song toSong(String query) {
        String trimmed = query.trim();
        return URL_PATTERN.matcher(trimmed).matches()
            ? new YoutubeSong(trimmed)
            : new YoutubeSearchSong(trimmed);
    }

    static String format(SongMetadata song) {
        String length = song.isStream() ? "live" : formatDuration(Duration.ofMillis(song.getLength()));
        return "**%s** by %s (%s)".formatted(song.getTitle(), song.getArtist(), length);
    }

    private static String formatDuration(Duration duration) {
        return duration.toHoursPart() > 0
            ? "%d:%02d:%02d".formatted(duration.toHours(), duration.toMinutesPart(), duration.toSecondsPart())
            : "%d:%02d".formatted(duration.toMinutes(), duration.toSecondsPart());
    }

    private static void addChoices(SubcommandData subCommand, String option, String... choices) {
        subCommand.getOptions().stream()
            .filter(o -> o.getName().equals(option))
            .forEach(o -> {
                for (String choice: choices) {
                    o.addChoice(choice.substring(0, 1).toUpperCase(Locale.ROOT) + choice.substring(1), choice);
                }
            });
    }
}
