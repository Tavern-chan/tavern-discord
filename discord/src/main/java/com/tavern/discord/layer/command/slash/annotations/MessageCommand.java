package com.tavern.discord.layer.command.slash.annotations;

import java.lang.annotation.*;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface MessageCommand {
    /**
     * An alias for the slash command to be used as a message command
     * @return The command alias
     */
    String alias();
    /**
     * Format of the message command
     * <example>
     *     /play {song}
     *     play {song}
     * </example>
     * <example>
     *     /dice roll {count} {sides}
     *     roll {count}d{sides}
     * </example>
     * @return The command format
     */
    String format();
}
