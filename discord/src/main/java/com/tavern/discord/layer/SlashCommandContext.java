package com.tavern.discord.layer;

import com.tavern.discord.layer.command.CommandContext;
import jakarta.annotation.Nullable;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import net.dv8tion.jda.api.utils.messages.MessageEditData;

final class SlashCommandContext implements CommandContext {
    private final SlashCommandInteractionEvent event;
    private boolean acknowledged = false;
    private boolean deferred = false;

    SlashCommandContext(SlashCommandInteractionEvent event) {
        this.event = event;
    }

    @Override
    public JDA getJDA() {
        return event.getJDA();
    }

    @Override
    public User getUser() {
        return event.getUser();
    }

    @Nullable
    @Override
    public Member getMember() {
        return event.getMember();
    }

    @Nullable
    @Override
    public Guild getGuild() {
        return event.getGuild();
    }

    @Override
    public MessageChannel getChannel() {
        return event.getChannel();
    }

    @Override
    public boolean isMessageCommand() {
        return false;
    }

    @Override
    public void deferReply() {
        if (!acknowledged) {
            acknowledged = true;
            deferred = true;
            event.deferReply().queue();
        }
    }

    @Override
    public void reply(MessageCreateData data, boolean ephemeral) {
        if (!acknowledged) {
            acknowledged = true;
            event.reply(data).setEphemeral(ephemeral).queue();
        } else if (deferred) {
            // Complete the deferred "thinking..." reply
            deferred = false;
            event.getHook().editOriginal(MessageEditData.fromCreateData(data)).queue();
        } else {
            event.getHook().sendMessage(data).setEphemeral(ephemeral).queue();
        }
    }
}
