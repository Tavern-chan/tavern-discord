package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.command.slash.annotations.*;
import com.tavern.domain.model.audio.ShuffleOption;

import java.util.Locale;

@SlashCommand(
    name = "shuffle",
    description = "Shuffle the queue. Default: once",
    aliases = {
        @MessageCommand(alias = "shuffle", format = "shuffle"),
        @MessageCommand(alias = "shuffle", format = "shuffle {mode}")
    }
)
public class ShuffleCommand {
    static final String MODE_OPTION = "mode";

    private final ShuffleOption mode;

    @SlashCommandCreator
    public ShuffleCommand(
        @SlashCommandOption(name = MODE_OPTION, description = "How to shuffle") String mode
    ) {
        this.mode = null == mode ? ShuffleOption.ONCE : ShuffleOption.valueOf(mode.toUpperCase(Locale.ROOT));
    }

    public ShuffleOption getMode() {
        return mode;
    }
}
