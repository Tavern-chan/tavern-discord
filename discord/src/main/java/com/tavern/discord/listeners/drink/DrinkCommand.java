package com.tavern.discord.listeners.drink;

import com.tavern.discord.layer.command.slash.annotations.*;

@SlashCommand(
    name = "drink",
    description = "Take a drink",
    aliases = {
        @MessageCommand(alias = "drink", format = "drink")
    }
)
public class DrinkCommand {
    @SlashCommandCreator
    public DrinkCommand() {
    }
}
