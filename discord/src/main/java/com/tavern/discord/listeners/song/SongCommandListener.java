package com.tavern.discord.listeners.song;

import com.tavern.discord.layer.annotations.*;
import com.tavern.discord.layer.command.CommandContext;
import com.tavern.discord.layer.command.slash.*;
import com.tavern.discord.layer.command.slash.annotations.SlashCommandHandler;
import com.tavern.discord.listeners.music.MusicPlayback;
import com.tavern.domain.model.audio.song.*;
import com.tavern.domain.model.discord.UserId;
import com.tavern.domain.model.guild.GuildId;
import com.tavern.domain.model.guild.GuildService;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Saves youtube songs under per server aliases and plays them, even after the video is gone.
 */
public class SongCommandListener implements SlashCommandListener {
    private static final XLogger logger = XLoggerFactory.getXLogger(SongCommandListener.class);

    static final String COMMAND = "song";
    static final String NO_SAVED_SONGS = "No saved songs";
    static final int MAX_LISTED_SONGS = 25;
    // Leaves room for the "...and N more" line within discord's 2000 character message limit
    private static final int MAX_LIST_LENGTH = 1900;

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
        return factory.builder(COMMAND, "Save songs and play them later")
            .addSubCommand(AddSongCommand.class)
            .addSubCommand(RemoveSongCommand.class)
            .addSubCommand(ListSongsCommand.class)
            .addSubCommand(PlaySongCommand.class)
            .build();
    }

    @SlashCommandHandler
    public void handle(AddSongCommand command) {
        CompletableFuture<SavedSong> saving;
        try {
            saving = savedSongService.add(guildId, command.getAlias(), command.getUrl(), new UserId(context.getUser().getId()));
        } catch (SavedSongException ex) {
            context.replyEphemeral(ex.getMessage());
            return;
        }

        // Recording takes much longer than discord's 3 second reply deadline. Defer before waiting on the recording,
        // so the reply always completes the deferred one
        context.deferReply();
        saving.whenComplete((song, error) -> {
            if (null == error) {
                context.reply("Saved %s as `%s`".formatted(format(song), song.getAlias()));
            } else {
                context.reply(addErrorMessage(command, error));
            }
        });
    }

    @SlashCommandHandler
    public String handle(RemoveSongCommand command) {
        return savedSongService.remove(guildId, command.getAlias())
            .map(song -> "Removed `%s` (%s)".formatted(song.getAlias(), format(song)))
            .orElseGet(() -> noSavedSong(command.getAlias()));
    }

    @SlashCommandHandler
    public String handle(ListSongsCommand command) {
        List<SavedSong> songs = savedSongService.list(guildId);
        if (songs.isEmpty()) {
            return NO_SAVED_SONGS;
        }

        StringBuilder sb = new StringBuilder("Saved songs:");
        int listed = 0;
        for (SavedSong song : songs) {
            String line = "\n`%s` — %s".formatted(song.getAlias(), format(song));
            if (listed >= MAX_LISTED_SONGS || sb.length() + line.length() > MAX_LIST_LENGTH) {
                break;
            }
            sb.append(line);
            listed++;
        }
        if (songs.size() > listed) {
            sb.append("\n...and %d more".formatted(songs.size() - listed));
        }
        return sb.toString();
    }

    @SlashCommandHandler
    public void handle(PlaySongCommand command) {
        MusicPlayback playback = new MusicPlayback(context, guildService, guildId);
        if (playback.getVoiceChannel().isEmpty()) {
            context.replyEphemeral("Join a voice channel first");
            return;
        }

        Optional<SavedSong> song = savedSongService.find(guildId, command.getAlias());
        if (song.isEmpty()) {
            context.replyEphemeral(noSavedSong(command.getAlias()));
            return;
        }
        playback.play(song.get(), song.get().getAlias(), false);
    }

    private static String addErrorMessage(AddSongCommand command, Throwable error) {
        Throwable cause = error instanceof CompletionException && null != error.getCause() ? error.getCause() : error;
        if (cause instanceof SavedSongException || cause instanceof SongLoadException) {
            logger.debug("Failed to save '{}' as '{}'", command.getUrl(), command.getAlias(), cause);
            return cause.getMessage();
        }
        logger.error("Failed to save '{}' as '{}'", command.getUrl(), command.getAlias(), cause);
        return "Failed to save '%s'".formatted(command.getUrl());
    }

    private static String noSavedSong(String alias) {
        return "No saved song named `%s`".formatted(SavedSongService.normalizeAlias(alias));
    }

    static String format(SavedSong song) {
        return MusicPlayback.format(song.getTitle(), song.getArtist(), song.getDuration());
    }
}
