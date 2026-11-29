package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.command.slash.annotations.*;

@SlashCommand(
    name = "pause",
    description = "Pause the current song",
    aliases = {
        @MessageCommand(alias = "pause", format = "pause")
    }
)
public class PauseCommand {
    @SlashCommandCreator
    public PauseCommand() {}

}
