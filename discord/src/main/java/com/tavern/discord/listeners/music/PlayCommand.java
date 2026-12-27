package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.command.slash.annotations.*;

@SlashCommand(
    name = "play",
    description = "Add a song to the end of the queue",
    aliases = {
        @MessageCommand(alias = "play", format = "play {song}"),
        @MessageCommand(alias = "p", format = "p {song}")
    }
)
public class PlayCommand {
    private final String song;

    @SlashCommandCreator
    public PlayCommand(
        @SlashCommandOption(name = "song", required = true, description = "A song/playlist url, a saved song alias or a youtube search") String song
    ) {
        this.song = song;
    }

    public String getSong() {
        return song;
    }
}
