package com.tavern.discord.layer;

import com.tavern.discord.layer.command.CommandContext;
import jakarta.annotation.Nullable;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import net.dv8tion.jda.api.utils.messages.MessageEditData;

import java.util.Optional;

/**
 * Context of a command run by clicking a button whose ID is a {@link com.tavern.discord.layer.command.CommandId}.
 * Replies are always ephemeral so clicks don't flood the channel
 */
final class ButtonCommandContext implements CommandContext {
    private final ButtonInteractionEvent event;
    private boolean acknowledged = false;
    private boolean deferred = false;

    ButtonCommandContext(ButtonInteractionEvent event) {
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
    public Optional<Message> getSourceMessage() {
        return Optional.of(event.getMessage());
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
            event.deferReply(true).queue();
        }
    }

    @Override
    public void reply(MessageCreateData data, boolean ephemeral) {
        if (!acknowledged) {
            acknowledged = true;
            event.reply(data).setEphemeral(true).queue();
        } else if (deferred) {
            // Complete the deferred "thinking..." reply
            deferred = false;
            event.getHook().editOriginal(MessageEditData.fromCreateData(data)).queue();
        } else {
            event.getHook().sendMessage(data).setEphemeral(true).queue();
        }
    }

    /**
     * Discord shows "This interaction failed" for clicks that are never acknowledged
     */
    void acknowledgeIfUnanswered() {
        if (!acknowledged) {
            acknowledged = true;
            event.deferEdit().queue();
        }
    }
}
