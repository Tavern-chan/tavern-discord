package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.command.slash.annotations.*;

@SlashCommand(
    name = "stop",
    description = "Stop playing, clear the queue and leave the voice channel",
    aliases = {
        @MessageCommand(alias = "stop", format = "stop"),
        @MessageCommand(alias = "leave", format = "leave")
    }
)
public class StopCommand {
    @SlashCommandCreator
    public StopCommand() {}

}
