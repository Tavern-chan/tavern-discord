package com.tavern.discord.listeners.drink;

import com.tavern.discord.layer.command.slash.annotations.*;

@SlashCommand(
    name = "get",
    description = "Get your meaningless drink points",
    aliases = @MessageCommand(alias="drinks", format="drinks")
)
public class GetDrinkPointCommand {

    @SlashCommandCreator
    public GetDrinkPointCommand() {
    }

}
