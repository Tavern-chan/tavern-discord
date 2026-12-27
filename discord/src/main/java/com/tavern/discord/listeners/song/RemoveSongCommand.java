package com.tavern.discord.listeners.song;

import com.tavern.discord.layer.command.slash.annotations.*;

@SlashCommand(
    name = "remove",
    description = "Delete a saved song",
    aliases = {
        @MessageCommand(alias = "unsave", format = "unsave {alias}")
    }
)
public class RemoveSongCommand {
    private final String alias;

    @SlashCommandCreator
    public RemoveSongCommand(
        @SlashCommandOption(name = "alias", required = true, description = "Alias of the saved song") String alias
    ) {
        this.alias = alias;
    }

    public String getAlias() {
        return alias;
    }
}
