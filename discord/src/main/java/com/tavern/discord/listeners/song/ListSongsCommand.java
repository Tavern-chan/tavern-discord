package com.tavern.discord.listeners.song;

import com.tavern.discord.layer.command.slash.annotations.*;

@SlashCommand(
    name = "list",
    description = "List the saved songs of this server",
    aliases = {
        @MessageCommand(alias = "songs", format = "songs")
    }
)
public class ListSongsCommand {
    @SlashCommandCreator
    public ListSongsCommand() {}

}
