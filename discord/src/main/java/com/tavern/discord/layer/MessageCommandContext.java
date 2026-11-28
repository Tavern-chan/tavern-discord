package com.tavern.discord.layer;

import com.tavern.discord.layer.command.CommandContext;
import jakarta.annotation.Nullable;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;

final class MessageCommandContext implements CommandContext {
    private final MessageReceivedEvent event;

    MessageCommandContext(MessageReceivedEvent event) {
        this.event = event;
    }

    @Override
    public JDA getJDA() {
        return event.getJDA();
    }

    @Override
    public User getUser() {
        return event.getAuthor();
    }

    @Nullable
    @Override
    public Member getMember() {
        return event.getMember();
    }

    @Nullable
    @Override
    public Guild getGuild() {
        return event.isFromGuild() ? event.getGuild() : null;
    }

    @Override
    public MessageChannel getChannel() {
        return event.getChannel();
    }

    @Override
    public boolean isMessageCommand() {
        return true;
    }

    @Override
    public void deferReply() {
        // Closest equivalent of a deferred reply; shown until the next message is sent (or ~10 seconds)
        event.getChannel().sendTyping().queue();
    }

    @Override
    public void reply(MessageCreateData data, boolean ephemeral) {
        // Messages can't be ephemeral, reply normally
        event.getMessage().reply(data)
            .mentionRepliedUser(false)
            .queue();
    }
}
