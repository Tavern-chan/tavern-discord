package com.tavern.discord.layer.command;

import com.tavern.utilities.StringUtils;
import jakarta.annotation.Nullable;

public record CommandId(String command, @Nullable String subCommandGroup, @Nullable String subCommand) {

    /**
     * Inverse of {@link #toString()}, e.g. for button IDs: {@code command}, {@code command:subCommand}
     * or {@code command:subCommandGroup:subCommand}
     */
    public static CommandId parse(String id) {
        String[] parts = id.split(":", -1);
        return switch (parts.length) {
            case 1 -> new CommandId(parts[0], null, null);
            case 2 -> new CommandId(parts[0], null, parts[1]);
            case 3 -> new CommandId(parts[0], parts[1], parts[2]);
            default -> throw new IllegalArgumentException(String.format("Invalid command id '%s'", id));
        };
    }

    public String toString() {
        StringBuilder builder = new StringBuilder()
            .append(command);

        if (!StringUtils.isNullOrBlank(subCommandGroup)) {
            builder.append(":").append(subCommandGroup);
        }

        if (!StringUtils.isNullOrBlank(subCommand)) {
            builder.append(":").append(subCommand);
        }

        return builder.toString();
    }
}
