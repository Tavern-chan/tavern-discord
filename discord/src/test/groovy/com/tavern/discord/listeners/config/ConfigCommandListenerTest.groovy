package com.tavern.discord.listeners.config

import com.tavern.discord.layer.command.CommandContext
import com.tavern.discord.layer.command.slash.TavernSlashCommandFactory
import com.tavern.domain.model.audio.GuildAudioPlayer
import com.tavern.domain.model.discord.DiscordInterface
import com.tavern.domain.model.guild.GuildId
import com.tavern.domain.model.guild.GuildService
import com.tavern.domain.model.guild.GuildServiceCache
import com.tavern.domain.model.guild.config.GuildConfig
import com.tavern.domain.model.guild.config.GuildConfigRepository
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions
import spock.lang.Specification

class ConfigCommandListenerTest extends Specification {
    private static final GuildId GUILD_ID = new GuildId("guild")

    CommandContext context = Mock()
    GuildConfigRepository repository = Mock()
    GuildService guildService = new GuildService(Mock(DiscordInterface), repository, new GuildServiceCache<GuildAudioPlayer>({ id, user -> null }))
    ConfigCommandListener listener = new ConfigCommandListener()

    def setup() {
        repository.get(GUILD_ID) >> Optional.of(new GuildConfig(GUILD_ID, null))
        setField("guildService", guildService)
        setField("context", context)
        setField("guildId", GUILD_ID)
    }

    def "the config command is only shown to members who can manage the server"() {
        when:
        def command = listener.getCommand(new TavernSlashCommandFactory()).slashCommand

        then:
        command.name == "config"
        command.subcommands*.name == ["prefix"]
        command.defaultPermissions.permissionsRaw == DefaultMemberPermissions.enabledFor(Permission.MANAGE_SERVER).permissionsRaw
    }

    def "managers can change the prefix"() {
        given:
        context.getMember() >> member(true)

        when:
        listener.handle(new PrefixCommand(" ! "))

        then:
        1 * repository.save({ GuildConfig config -> config.commandPrefix == Optional.of("!") })
        1 * context.reply("Message command prefix set to `!`, e.g. `!help`")
    }

    def "members without manage server can't change the prefix"() {
        given:
        context.getMember() >> (isMember ? member(false) : null)

        when:
        listener.handle(new PrefixCommand("!"))

        then:
        0 * repository.save(_)
        1 * context.replyEphemeral(ConfigCommandListener.MISSING_PERMISSION)

        where:
        isMember << [true, false]
    }

    def "invalid prefixes reply with the reason"() {
        given:
        context.getMember() >> member(true)

        when:
        listener.handle(new PrefixCommand("toolong"))

        then:
        0 * repository.save(_)
        1 * context.replyEphemeral("The prefix can be at most 5 characters")
    }

    private Member member(boolean canManage) {
        Member member = Stub()
        member.hasPermission(Permission.MANAGE_SERVER) >> canManage
        return member
    }

    private void setField(String name, Object value) {
        def field = ConfigCommandListener.getDeclaredField(name)
        field.accessible = true
        field.set(listener, value)
    }
}
