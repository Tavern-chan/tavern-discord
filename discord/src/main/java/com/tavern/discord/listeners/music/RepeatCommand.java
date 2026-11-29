package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.command.slash.annotations.*;
import com.tavern.domain.model.audio.RepeatOption;

import java.util.Locale;

@SlashCommand(
    name = "repeat",
    description = "Repeat the current song or the whole queue",
    aliases = {
        @MessageCommand(alias = "repeat", format = "repeat {mode}")
    }
)
public class RepeatCommand {
    static final String MODE_OPTION = "mode";

    private final RepeatOption mode;

    @SlashCommandCreator
    public RepeatCommand(
        @SlashCommandOption(name = MODE_OPTION, required = true, description = "What to repeat") String mode
    ) {
        this.mode = RepeatOption.valueOf(mode.toUpperCase(Locale.ROOT));
    }

    public RepeatOption getMode() {
        return mode;
    }
}
