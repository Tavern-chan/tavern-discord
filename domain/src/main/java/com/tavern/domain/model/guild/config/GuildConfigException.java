package com.tavern.domain.model.guild.config;

/**
 * Thrown when a guild configuration change is invalid. The message can be shown to users.
 */
public class GuildConfigException extends RuntimeException {
    public GuildConfigException(String message) {
        super(message);
    }
}
