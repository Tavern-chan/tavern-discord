package com.tavern.discord.layer

import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import net.dv8tion.jda.api.events.message.MessageReceivedEvent
import spock.lang.Specification

class CommandContextTest extends Specification {
    def "only button command contexts expose their originating message"() {
        given:
        Message message = Mock()
        ButtonInteractionEvent buttonEvent = Mock()
        buttonEvent.getMessage() >> message

        when:
        def buttonContext = new ButtonCommandContext(buttonEvent)
        def slashContext = new SlashCommandContext(Mock(SlashCommandInteractionEvent))
        def messageContext = new MessageCommandContext(Mock(MessageReceivedEvent))

        then:
        buttonContext.getSourceMessage().orElseThrow().is(message)
        slashContext.getSourceMessage().isEmpty()
        messageContext.getSourceMessage().isEmpty()
    }
}