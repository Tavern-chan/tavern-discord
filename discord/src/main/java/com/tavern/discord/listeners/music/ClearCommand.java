package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.command.slash.annotations.*;

@SlashCommand(
    name = "clear",
    description = "Clear the queue",
    aliases = {
        @MessageCommand(alias = "clear", format = "clear")
    }
)
public class ClearCommand {
    @SlashCommandCreator
    public ClearCommand() {}

}
