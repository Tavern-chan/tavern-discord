package com.tavern.discord.listeners.song;

import com.tavern.discord.layer.command.slash.annotations.*;

@SlashCommand(
    name = "play",
    description = "Add a saved song to the end of the queue",
    aliases = {
        @MessageCommand(alias = "ps", format = "ps {alias}")
    }
)
public class PlaySongCommand {
    private final String alias;

    @SlashCommandCreator
    public PlaySongCommand(
        @SlashCommandOption(name = "alias", required = true, description = "Alias of the saved song") String alias
    ) {
        this.alias = alias;
    }

    public String getAlias() {
        return alias;
    }
}
