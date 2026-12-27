package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.annotations.*;
import com.tavern.discord.layer.command.CommandContext;
import com.tavern.discord.layer.command.slash.*;
import com.tavern.discord.layer.command.slash.annotations.SlashCommandHandler;
import com.tavern.domain.model.audio.GuildAudioPlayer;
import com.tavern.domain.model.audio.PlaybackModes;
import com.tavern.domain.model.audio.song.*;
import com.tavern.domain.model.discord.UserId;
import com.tavern.domain.model.discord.VoiceChannelId;
import com.tavern.domain.model.guild.GuildId;
import com.tavern.domain.model.guild.GuildService;
import net.dv8tion.jda.api.entities.*;
import net.dv8tion.jda.api.entities.channel.middleman.AudioChannel;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

public class MusicCommandListener implements SlashCommandListener {
    private static final XLogger logger = XLoggerFactory.getXLogger(MusicCommandListener.class);

    static final String COMMAND = "music";
    static final String SHUFFLE_TOGGLE = "shuffle-toggle";
    static final String REPEAT_TOGGLE = "repeat-toggle";
    static final String PAUSE_TOGGLE = "pause-toggle";
    private static final Pattern URL_PATTERN = Pattern.compile("^https?://\\S+$", Pattern.CASE_INSENSITIVE);
    private static final int MAX_LISTED_SONGS = 10;
    private static final String NOTHING_PLAYING = "Nothing is playing";

    @Inject
    private GuildService guildService;

    @Inject
    private SavedSongService savedSongService;

    @Context
    private CommandContext context;

    @Context
    private GuildId guildId;

    @Override
    public TavernSlashCommand getCommand(TavernSlashCommandFactory factory) {
        return factory.builder(COMMAND, "Play music in a voice channel")
            .addSubCommand(PlayCommand.class)
            .addSubCommand(PlayNowCommand.class)
            .addSubCommand(JoinCommand.class)
            .addSubCommand(PauseCommand.class)
            .addSubCommand(ResumeCommand.class)
            .addSubCommand(SkipCommand.class)
            .addSubCommand(RepeatCommand.class, sub -> addChoices(sub, RepeatCommand.MODE_OPTION, "single", "playlist", "off"))
            .addSubCommand(ShuffleCommand.class, sub -> addChoices(sub, ShuffleCommand.MODE_OPTION, "once", "continuous", "off"))
            .addSubCommand(ClearCommand.class)
            .addSubCommand(QueueCommand.class)
            .addSubCommand(StopCommand.class)
            .addSubCommand(NowPlayingCommand.class)
            .addSimpleSubCommand(SHUFFLE_TOGGLE, "Toggle Shuffle Mode")
            .addSimpleSubCommand(REPEAT_TOGGLE, "Toggle Repeat Mode")
            .addSimpleSubCommand(PAUSE_TOGGLE, "Pause or resume the current song")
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

    @SlashCommandHandler
    public void handle(JoinCommand command) {
        Optional<AudioChannel> channel = callerChannel();
        if (channel.isEmpty()) {
            context.replyEphemeral("Join a voice channel first");
            return;
        }

        Optional<AudioChannel> current = Optional.ofNullable(context.getGuild())
            .map(guild -> guild.getSelfMember().getVoiceState())
            .map(GuildVoiceState::getChannel);
        String target = channel.get().getAsMention();
        if (current.filter(c -> c.getId().equals(channel.get().getId())).isPresent()) {
            context.replyEphemeral("Already in " + target);
            return;
        }

        try {
            // Opening a connection while connected elsewhere moves the bot to the new channel
            GuildAudioPlayer player = guildService.getOrCreateAudioPlayer(guildId, new UserId(context.getUser().getId()));
            player.join(new VoiceChannelId(channel.get().getId()));
            context.reply((current.isPresent() ? "Moved to " : "Joined ") + target);
        } catch (IllegalStateException ex) {
            logger.debug("Failed to join voice channel {}", channel.get().getId(), ex);
            context.reply(ex.getMessage());
        } catch (RuntimeException ex) {
            logger.error("Failed to join voice channel {}", channel.get().getId(), ex);
            context.reply("Failed to join " + target);
        }
    }

    @SlashCommandHandler(command = COMMAND, subCommand = "pause")
    public String pause() {
        return withPlayer(player -> {
            player.pause();
            refreshPlaybackCards(player);
            return "Paused";
        });
    }

    @SlashCommandHandler(command = COMMAND, subCommand = "resume")
    public String resume() {
        return withPlayer(player -> {
            player.resume();
            refreshPlaybackCards(player);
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
            refreshPlaybackCards(player);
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
            refreshPlaybackCards(player);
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
            refreshPlaybackCards(player);
            return "Stopped";
        });
    }

    @SlashCommandHandler(command = COMMAND, subCommand = "now-playing")
    public void nowPlaying() {
        Optional<GuildAudioPlayer> player = guildService.getAudioPlayer(guildId);
        Optional<MessageEmbed> playing = player
            .flatMap(GuildAudioPlayer::nowPlaying)
            .map(SongEmbedFactory::sendPlaying);

        MessageCreateBuilder message = new MessageCreateBuilder()
            .setEmbeds(playing.orElseGet(SongEmbedFactory::none));
        if (playing.isPresent()) {
            PlaybackModes modes = player.map(GuildAudioPlayer::getPlaybackModes).orElseThrow();
            message.setComponents(SongEmbedFactory.getMusicButtons(modes));
        }

        context.reply(message.build());
    }

    @SlashCommandHandler(command = COMMAND, subCommand = SHUFFLE_TOGGLE)
    public String shuffleToggle() {
        return withPlayer(player -> {
            player.toggleShuffleMode();
            refreshPlaybackCards(player);
            return "Shuffle: " + player.getShuffleMode().name().toLowerCase(Locale.ROOT);
        });
    }

    @SlashCommandHandler(command = COMMAND, subCommand = REPEAT_TOGGLE)
    public String repeatToggle() {
        return withPlayer(player -> {
            player.nextRepeatMode();
            refreshPlaybackCards(player);
            return "Repeat: " + player.getRepeatMode().name().toLowerCase(Locale.ROOT);
        });
    }

    @SlashCommandHandler(command = COMMAND, subCommand = PAUSE_TOGGLE)
    public String pauseToggle() {
        return withPlayer(player -> {
            boolean resume = player.isPaused();
            if (resume) {
                player.resume();
            } else {
                player.pause();
            }
            refreshPlaybackCards(player);
            return resume ? "Resumed" : "Paused";
        });
    }

    private Optional<AudioChannel> callerChannel() {
        return Optional.ofNullable(context.getMember())
            .map(Member::getVoiceState)
            .map(GuildVoiceState::getChannel);
    }

    private void play(String query, boolean now) {
        Optional<SavedSong> saved = findSavedSong(query);
        if (saved.isPresent()) {
            new MusicPlayback(context, guildService, guildId).play(saved.get(), saved.get().getAlias(), now);
        } else {
            new MusicPlayback(context, guildService, guildId).play(toSong(query), query, now);
        }
    }

    /**
     * @return The guild's song saved under the query as alias, empty for urls, unknown aliases or a failed lookup
     */
    private Optional<SavedSong> findSavedSong(String query) {
        if (null == savedSongService || null == query || URL_PATTERN.matcher(query.trim()).matches()) {
            return Optional.empty();
        }
        try {
            return savedSongService.find(guildId, query);
        } catch (RuntimeException ex) {
            // Searching youtube is a better fallback than failing the command
            logger.warn("Failed to look up saved song '{}' in guild {}", query, guildId, ex);
            return Optional.empty();
        }
    }

    private void refreshPlaybackCards(GuildAudioPlayer player) {
        PlaybackModes modes = player.getPlaybackModes();
        player.getSongStartListener()
            .filter(NowPlayingAnnouncer.class::isInstance)
            .map(NowPlayingAnnouncer.class::cast)
            .ifPresent(announcer -> announcer.updatePlaybackModes(modes, context.getSourceMessage().orElse(null)));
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
        return MusicPlayback.format(song);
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
