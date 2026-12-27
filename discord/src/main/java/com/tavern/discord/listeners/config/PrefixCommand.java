package com.tavern.discord.listeners.config;

import com.tavern.discord.layer.command.slash.annotations.*;

@SlashCommand(name = "prefix", description = "Change the prefix of message commands, e.g. $ for $play")
public class PrefixCommand {
    private final String prefix;

    @SlashCommandCreator
    public PrefixCommand(
        @SlashCommandOption(name = "prefix", required = true, description = "The new prefix, up to 5 characters without spaces") String prefix
    ) {
        this.prefix = prefix;
    }

    public String getPrefix() {
        return prefix;
    }
}
