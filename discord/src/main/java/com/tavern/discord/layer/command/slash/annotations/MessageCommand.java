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
     * Formats of the message command. A message runs the command with the first format it matches (in declaration
     * order) whose values convert to the option types
     * <example>
     *     /play {song}
     *     format = "play {song}"
     * </example>
     * <example>
     *     /dice roll {count} {sides}
     *     format = {"roll {count}d{sides}", "roll {count} {sides}"}
     * </example>
     * @return The command formats
     */
    String[] format();
}
