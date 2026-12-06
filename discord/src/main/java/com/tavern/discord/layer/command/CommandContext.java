package com.tavern.discord.layer.command;

import jakarta.annotation.Nullable;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;

import java.util.Optional;

/**
 * Source independent context of a command invocation, either a slash command or a message command.
 * Inject with {@code @Context CommandContext} to reply regardless of how the command was invoked
 */
public interface CommandContext {
    JDA getJDA();

    User getUser();

    @Nullable
    Member getMember();

    @Nullable
    Guild getGuild();

    MessageChannel getChannel();

    default Optional<Message> getSourceMessage() {
        return Optional.empty();
    }

    /**
     * @return Whether this command was invoked via a message (prefix + alias) instead of a slash command
     */
    boolean isMessageCommand();

    /**
     * Acknowledge the command before a long-running operation (e.g. longer than discord's 3 second reply deadline).
     * The next {@link #reply} completes the deferred reply
     */
    void deferReply();

    /**
     * Reply to the command. Subsequent replies are sent as follow-up messages
     * @param ephemeral Only visible to the invoking user. Not supported by message commands, which reply normally
     */
    void reply(MessageCreateData data, boolean ephemeral);

    default void reply(MessageCreateData data) {
        reply(data, false);
    }

    default void reply(String message) {
        reply(MessageCreateData.fromContent(message), false);
    }

    default void replyEphemeral(String message) {
        reply(MessageCreateData.fromContent(message), true);
    }
}
