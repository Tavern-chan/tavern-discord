package com.tavern.discord.listeners.music;

import com.tavern.discord.layer.command.slash.annotations.*;

@SlashCommand(
    name = "queue",
    description = "Show the current song and the queue",
    aliases = {
        @MessageCommand(alias = "queue", format = "queue")
    }
)
public class QueueCommand {
    @SlashCommandCreator
    public QueueCommand() {}

}
