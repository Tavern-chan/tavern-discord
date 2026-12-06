package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.command.slash.annotations.MessageCommand;
import com.tavern.discord.layer.command.slash.annotations.SlashCommand;
import com.tavern.discord.layer.command.slash.annotations.SlashCommandCreator;

@SlashCommand(
        name = "now-playing",
        description = "Get the current song",
        aliases = {
                @MessageCommand(alias = "np", format = "np"),
                @MessageCommand(alias = "nowplaying", format = "nowplaying")
        }
)
public class NowPlayingCommand {
    @SlashCommandCreator
    public NowPlayingCommand() { }
}
