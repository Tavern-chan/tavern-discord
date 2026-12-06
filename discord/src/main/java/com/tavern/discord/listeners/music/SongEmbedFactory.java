package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.command.CommandId;
import com.tavern.domain.model.audio.PlaybackModes;
import com.tavern.domain.model.audio.RepeatOption;
import com.tavern.domain.model.audio.ShuffleOption;
import com.tavern.domain.model.audio.song.SongMetadata;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.time.Duration;

public final class SongEmbedFactory {
    private static final XLogger logger = XLoggerFactory.getXLogger(SongEmbedFactory.class);

    private SongEmbedFactory() {}

    public static MessageEmbed sendPlaying(SongMetadata song) {
        EmbedBuilder eb = new EmbedBuilder();

        logger.warn("URIS: {}, {}", song.getUri(), song.getArtworkUrl());

        eb.setTitle(song.getTitle(), song.getUri());
        eb.setThumbnail(getImageUrlFromYtUrl(song.getUri()));
        eb.setDescription("By: " + song.getArtist());
        eb.addField(
            "Duration:",
            String.format(
                    "%s/%s",
                    formatTime(song.getCurrentTime()),
                    formatTime(song.getDuration())
            ),
            false
        );
        eb.setColor(0x5865F2); // blurple UwU

        return eb.build();
    }

    /**
     * Each button's ID is the {@link CommandId} of the {@code /music} subcommand it runs when clicked
     */
    public static ActionRow getMusicButtons(PlaybackModes modes) {
        Button shuffle = ShuffleOption.CONTINUOUS == modes.shuffle()
            ? Button.primary(musicButtonId(MusicCommandListener.SHUFFLE_TOGGLE), Emoji.fromUnicode("🔀"))
            : Button.secondary(musicButtonId(MusicCommandListener.SHUFFLE_TOGGLE), Emoji.fromUnicode("🔀"));
        Button repeat = switch (modes.repeat()) {
            case SINGLE -> Button.primary(musicButtonId(MusicCommandListener.REPEAT_TOGGLE), Emoji.fromUnicode("🔂"));
            case PLAYLIST -> Button.primary(musicButtonId(MusicCommandListener.REPEAT_TOGGLE), Emoji.fromUnicode("🔁"));
            case OFF -> Button.secondary(musicButtonId(MusicCommandListener.REPEAT_TOGGLE), Emoji.fromUnicode("🔁"));
        };

        // Shows the action a click performs: play while paused, pause while playing
        Button playPause = Button.primary(
            musicButtonId(MusicCommandListener.PAUSE_TOGGLE),
            Emoji.fromUnicode(modes.paused() ? "▶️" : "⏸️")
        );

        return ActionRow.of(
                shuffle,
                repeat,
                playPause,
                Button.primary(musicButtonId("skip"), Emoji.fromUnicode("⏭️"))
        );
    }

    private static String musicButtonId(String subCommand) {
        return new CommandId(MusicCommandListener.COMMAND, null, subCommand).toString();
    }

    public static MessageEmbed none() {
        EmbedBuilder eb = new EmbedBuilder();
        eb.setDescription("No song found");
        return eb.build();
    }

    public static String getImageUrlFromYtUrl(String ytUrl) {
        try {
            String videoImageId = ytUrl.split("(?<=watch\\?v=)")[1];
            return String.format("https://img.youtube.com/vi/%s/sddefault.jpg", videoImageId);
        } catch (Exception ex) {
            logger.info("No VideoImage Found", ex);
            return null;
        }
    }

    private static String formatTime(Duration duration) {
        return String.format(
            "%d:%02d",
            Long.valueOf(duration.getSeconds() / 60).intValue(),
            Long.valueOf(duration.getSeconds() % 60).intValue()
        );
    }

}
