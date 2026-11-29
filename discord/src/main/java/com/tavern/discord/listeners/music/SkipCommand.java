package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.command.slash.annotations.*;

import java.util.Objects;

@SlashCommand(
    name = "skip",
    description = "Skip the current song",
    aliases = {
        @MessageCommand(alias = "skip", format = "skip"),
        @MessageCommand(alias = "skip", format = "skip {count}")
    }
)
public class SkipCommand {
    private final int count;

    @SlashCommandCreator
    public SkipCommand(
        @SlashCommandOption(name = "count", description = "The number of songs to skip. Default: 1") Integer count
    ) {
        this.count = Objects.requireNonNullElse(count, 1);
    }

    public int getCount() {
        return count;
    }
}
