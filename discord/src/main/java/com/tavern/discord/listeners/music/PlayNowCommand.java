package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.command.slash.annotations.*;

@SlashCommand(
    name = "play-now",
    description = "Add a song to the start of the queue",
    aliases = {
        @MessageCommand(alias = "pn", format = "pn {song}")
    }
)
public class PlayNowCommand {
    private final String song;

    @SlashCommandCreator
    public PlayNowCommand(
        @SlashCommandOption(name = "song", required = true, description = "A song/playlist url, a saved song alias or a youtube search") String song
    ) {
        this.song = song;
    }

    public String getSong() {
        return song;
    }
}
