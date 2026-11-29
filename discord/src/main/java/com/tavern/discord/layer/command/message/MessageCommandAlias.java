package com.tavern.discord.layer.command.message;

import com.tavern.discord.layer.command.CommandId;

/**
 * A message command routed to the slash command {@code commandId}, whose options are built by {@code commandClass}
 */
public record MessageCommandAlias(CommandId commandId, Class<?> commandClass, MessageCommandFormat format) {
}
