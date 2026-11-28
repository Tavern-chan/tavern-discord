package com.tavern.discord.layer

import com.tavern.discord.layer.command.CommandId
import com.tavern.discord.layer.command.message.MessageOptionConverter
import com.tavern.discord.layer.command.slash.TavernSlashCommandFactory
import com.tavern.discord.listeners.music.MusicCommandListener
import com.tavern.discord.listeners.music.PlayCommand
import com.tavern.utilities.convert.TypeConverterRegistries
import spock.lang.Specification

class TavernSlashCommandCacheTest extends Specification {

    def "message command aliases route to their slash sub command"() {
        given:
        def cache = new TavernSlashCommandCache(
            new TavernSlashCommandFactory(),
            [MusicCommandListener],
            new MessageOptionConverter(TypeConverterRegistries.defaultRegistry())
        )

        when:
        def messageCommands = cache.getMessageCommands(alias)

        then:
        messageCommands.size() == 1
        messageCommands[0].commandId() == new CommandId("music", null, "play")
        messageCommands[0].commandClass() == PlayCommand
        messageCommands[0].format().match("$alias https://www.youtube.com/watch?v=WCdmNRu3Vjo") ==
            Optional.of([song: "https://www.youtube.com/watch?v=WCdmNRu3Vjo"])

        where:
        alias << ["play", "p", "PLAY"]
    }

    def "unknown aliases have no message commands"() {
        given:
        def cache = new TavernSlashCommandCache(
            new TavernSlashCommandFactory(),
            [MusicCommandListener],
            new MessageOptionConverter(TypeConverterRegistries.defaultRegistry())
        )

        expect:
        cache.getMessageCommands("music").isEmpty()
    }
}
