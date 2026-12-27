package com.tavern.domain.model.guild

import com.tavern.domain.model.audio.GuildAudioPlayer
import com.tavern.domain.model.discord.ChannelId
import com.tavern.domain.model.discord.DiscordInterface
import com.tavern.domain.model.discord.Role
import com.tavern.domain.model.guild.config.DrinkConfig
import com.tavern.domain.model.guild.config.GuildConfig
import com.tavern.domain.model.guild.config.GuildConfigException
import com.tavern.domain.model.guild.config.GuildConfigRepository
import spock.lang.Specification

class GuildServiceTest extends Specification {
    private static final GuildId GUILD_ID = new GuildId("guild")

    DiscordInterface discordInterface = Mock()
    GuildConfigRepository repository = Mock()
    GuildService service = new GuildService(discordInterface, repository, new GuildServiceCache<GuildAudioPlayer>({ id, user -> null }))

    def "the command prefix is read from the guild config without initializing the guild"() {
        when:
        Optional<String> prefix = service.getCommandPrefix(GUILD_ID)

        then:
        1 * repository.get(GUILD_ID) >> config
        0 * discordInterface.newGuild(_)
        prefix == expected

        where:
        config                                     || expected
        Optional.empty()                           || Optional.empty()
        Optional.of(config(null))                  || Optional.empty()
        Optional.of(config("!"))                   || Optional.of("!")
    }

    def "setting the command prefix keeps the rest of the config"() {
        given:
        GuildConfig existing = config(null)
        repository.get(GUILD_ID) >> Optional.of(existing)

        when:
        String prefix = service.setCommandPrefix(GUILD_ID, "  !!  ")

        then:
        prefix == "!!"
        1 * repository.save({ GuildConfig saved ->
            saved.id == GUILD_ID && saved.commandPrefix == Optional.of("!!") && saved.drinkConfig.is(existing.drinkConfig)
        })
        0 * discordInterface.newGuild(_)
    }

    def "setting the command prefix of an uninitialized guild initializes it"() {
        given:
        repository.get(GUILD_ID) >> Optional.empty()

        when:
        service.setCommandPrefix(GUILD_ID, "?")

        then:
        1 * discordInterface.newGuild(GUILD_ID) >> config(null)
        1 * repository.save({ GuildConfig saved -> saved.commandPrefix.isEmpty() })
        1 * repository.save({ GuildConfig saved -> saved.commandPrefix == Optional.of("?") })
    }

    def "invalid command prefixes are rejected"() {
        when:
        service.setCommandPrefix(GUILD_ID, prefix)

        then:
        GuildConfigException ex = thrown()
        ex.message == message
        0 * repository.save(_)

        where:
        prefix   || message
        null     || "The prefix can't be empty"
        "   "    || "The prefix can't be empty"
        "123456" || "The prefix can be at most 5 characters"
        "a b"    || "The prefix can't contain spaces or backticks"
        "`"      || "The prefix can't contain spaces or backticks"
    }

    def "prefixes are measured in characters, not chars"() {
        expect:
        GuildService.normalizeCommandPrefix("🍺🍺🍺🍺🍺") == "🍺🍺🍺🍺🍺"
    }

    private static GuildConfig config(String prefix) {
        return new GuildConfig(GUILD_ID, new DrinkConfig(new Role("role"), new ChannelId("channel")), prefix)
    }
}
