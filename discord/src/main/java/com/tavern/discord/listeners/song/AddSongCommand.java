package com.tavern.discord.listeners.song;

import com.tavern.discord.layer.command.slash.annotations.*;

@SlashCommand(
    name = "add",
    description = "Save a youtube song under an alias to play it later",
    aliases = {
        @MessageCommand(alias = "save", format = "save {alias} {url}")
    }
)
public class AddSongCommand {
    private final String alias;
    private final String url;

    @SlashCommandCreator
    public AddSongCommand(
        @SlashCommandOption(name = "alias", required = true, description = "Name to play the song by (letters, numbers, - and _)") String alias,
        @SlashCommandOption(name = "url", required = true, description = "Url of a single youtube video") String url
    ) {
        this.alias = alias;
        this.url = url;
    }

    public String getAlias() {
        return alias;
    }

    public String getUrl() {
        return url;
    }
}
