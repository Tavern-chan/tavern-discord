package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.command.slash.annotations.*;

@SlashCommand(name = "play", description = "Add a song to the end of the queue")
public class PlayCommand {
    private final String song;

    @SlashCommandCreator
    public PlayCommand(
        @SlashCommandOption(name = "song", required = true, description = "A song/playlist url or a youtube search") String song
    ) {
        this.song = song;
    }

    public String getSong() {
        return song;
    }
}
