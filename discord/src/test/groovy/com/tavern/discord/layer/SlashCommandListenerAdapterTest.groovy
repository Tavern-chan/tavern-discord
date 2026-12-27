package com.tavern.discord.layer

import com.tavern.discord.layer.command.message.MessageOptionConverter
import com.tavern.discord.layer.command.slash.TavernSlashCommandFactory
import com.tavern.domain.model.guild.GuildId
import com.tavern.utilities.convert.TypeConverterRegistries
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.User
import net.dv8tion.jda.api.events.message.MessageReceivedEvent
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction
import net.dv8tion.jda.api.utils.messages.MessageCreateData
import spock.lang.Specification

import java.util.function.Function

class SlashCommandListenerAdapterTest extends Specification {
    private static final GuildId GUILD_ID = new GuildId("guild")

    MessageCreateAction action = Mock()
    Message message = Mock()

    def setup() {
        action.mentionRepliedUser(_) >> action
    }

    def "message commands use the guild's own prefix"() {
        given:
        SlashCommandListenerAdapter adapter = adapter({ GUILD_ID == it ? Optional.of("!") : Optional.empty() })

        when:
        adapter.onMessageReceived(event(content, true))

        then:
        replies * message.reply({ MessageCreateData data -> data.content.contains("`!help`") }) >> action
        0 * message.reply(_)

        where:
        content   || replies
        "!help"   || 1
        "\$help"  || 0
    }

    def "message commands use the default prefix when the guild has none, the lookup fails or outside guilds"() {
        given:
        Function<GuildId, Optional<String>> guildPrefix = switch (lookup) {
            case "none" -> { GuildId id -> Optional.empty() }
            case "fails" -> { GuildId id -> throw new IllegalStateException("mongo down") }
            default -> { GuildId id -> Optional.of("!") }
        }
        SlashCommandListenerAdapter adapter = adapter(guildPrefix)

        when:
        adapter.onMessageReceived(event("\$help", fromGuild))

        then:
        1 * message.reply({ MessageCreateData data -> data.content.contains("`\$help`") }) >> action

        where:
        lookup  | fromGuild
        "none"  | true
        "fails" | true
        "set"   | false
    }

    private static SlashCommandListenerAdapter adapter(Function<GuildId, Optional<String>> guildPrefix) {
        MessageOptionConverter converter = new MessageOptionConverter(TypeConverterRegistries.defaultRegistry())
        return new SlashCommandListenerAdapter(
            "\$",
            guildPrefix,
            new Injectables.Builder().build(),
            TypeConverterRegistries.defaultRegistry(),
            converter,
            new TavernSlashCommandCache(new TavernSlashCommandFactory(), [], converter)
        )
    }

    private MessageReceivedEvent event(String content, boolean fromGuild) {
        User author = Stub()
        author.isBot() >> false
        Guild guild = Stub()
        guild.getId() >> GUILD_ID.id
        message.getContentRaw() >> content

        MessageReceivedEvent event = Stub()
        event.getAuthor() >> author
        event.isWebhookMessage() >> false
        event.getMessage() >> message
        event.isFromGuild() >> fromGuild
        event.getGuild() >> guild
        return event
    }
}
