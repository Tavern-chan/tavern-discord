package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.command.slash.annotations.*;

@SlashCommand(
    name = "resume",
    description = "Resume the current song",
    aliases = {
        @MessageCommand(alias = "resume", format = "resume")
    }
)
public class ResumeCommand {
    @SlashCommandCreator
    public ResumeCommand() {}

}
