package com.tavern.discord.layer.command.slash.annotations;

import java.lang.annotation.*;

/**
 * Annotation for a slash command
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface SlashCommand {
    /**
     * The name of the slash command
     * @return The command name
     */
    String name();
    /**
     * A description of the slash command
     * @return The command description
     */
    String description();
    /**
     * Optional aliases for this slash command to be called via a message with {prefix}{alias}...
     * @return The command aliases
     */
    MessageCommand[] aliases() default {};
}
