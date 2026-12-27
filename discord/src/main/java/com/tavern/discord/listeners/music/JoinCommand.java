package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.command.slash.annotations.*;

@SlashCommand(
    name = "join",
    description = "Join your voice channel, or move to it from another one",
    aliases = @MessageCommand(alias = "join", format = "join")
)
public class JoinCommand {
    @SlashCommandCreator
    public JoinCommand() {}

}
