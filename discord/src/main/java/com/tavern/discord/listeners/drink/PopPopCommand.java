package com.tavern.discord.listeners.drink;

import com.tavern.discord.layer.command.slash.annotations.MessageCommand;
import com.tavern.discord.layer.command.slash.annotations.SlashCommand;
import com.tavern.discord.layer.command.slash.annotations.SlashCommandCreator;

@SlashCommand(
    name = "poppop",
    description = "Pop pop!",
    aliases = {
        @MessageCommand(alias = "poppop", format = "poppop"),
        @MessageCommand(alias = "pp", format = "pp")
    }
)
public class PopPopCommand {
    @SlashCommandCreator
    public PopPopCommand() {
    }
}
