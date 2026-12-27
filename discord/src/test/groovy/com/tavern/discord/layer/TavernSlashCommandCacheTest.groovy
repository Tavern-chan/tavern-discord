package com.tavern.discord.layer

import com.tavern.discord.layer.command.CommandId
import com.tavern.discord.layer.command.message.MessageOptionConverter
import com.tavern.discord.layer.command.slash.SlashCommandListener
import com.tavern.discord.layer.command.slash.TavernSlashCommand
import com.tavern.discord.layer.command.slash.TavernSlashCommandFactory
import com.tavern.discord.layer.command.slash.annotations.MessageCommand
import com.tavern.discord.layer.command.slash.annotations.SlashCommand
import com.tavern.discord.layer.command.slash.annotations.SlashCommandCreator
import com.tavern.discord.listeners.dice.ExpressionRollCommand
import com.tavern.discord.listeners.dice.RollSlashCommandListener
import com.tavern.discord.listeners.drink.PopPopCommand
import com.tavern.discord.listeners.drink.PopPopCommandListener
import com.tavern.discord.listeners.music.MusicCommandListener
import com.tavern.discord.listeners.music.ClearCommand
import com.tavern.discord.listeners.music.PlayCommand
import com.tavern.discord.listeners.music.QueueCommand
import com.tavern.discord.listeners.music.ResumeCommand
import com.tavern.discord.listeners.music.SongEmbedFactory
import com.tavern.discord.listeners.music.StopCommand
import com.tavern.discord.listeners.song.AddSongCommand
import com.tavern.discord.listeners.song.ListSongsCommand
import com.tavern.discord.listeners.song.PlaySongCommand
import com.tavern.discord.listeners.song.RemoveSongCommand
import com.tavern.discord.listeners.song.SongCommandListener
import com.tavern.domain.model.audio.PlaybackModes
import com.tavern.domain.model.audio.RepeatOption
import com.tavern.domain.model.audio.ShuffleOption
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

    def "#alias message command routes to /music #alias"() {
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
        messageCommands[0].commandId() == new CommandId("music", null, alias)
        messageCommands[0].commandClass() == commandClass
        messageCommands[0].format().match(alias.toUpperCase()) == Optional.of([:])

        where:
        alias    || commandClass
        "resume" || ResumeCommand
        "clear"  || ClearCommand
        "queue"  || QueueCommand
        "stop"   || StopCommand
    }

    def "roll message command '#message' routes to /roll expression"() {
        given:
        def cache = new TavernSlashCommandCache(
            new TavernSlashCommandFactory(),
            [RollSlashCommandListener],
            new MessageOptionConverter(TypeConverterRegistries.defaultRegistry())
        )

        when:
        def messageCommands = cache.getMessageCommands("roll")

        then:
        messageCommands.size() == 1
        messageCommands[0].commandId() == new CommandId("roll", null, "expression")
        messageCommands[0].commandClass() == ExpressionRollCommand
        messageCommands[0].format().getFormat() == "roll {expression}"
        messageCommands[0].format().match(message) == Optional.of([expression: expression])

        where:
        message                 || expression
        "roll 2d6"              || "2d6"
        "ROLL 1d20 + 5"         || "1d20 + 5"
        "roll 2d6 - 1d4 + 3  "  || "2d6 - 1d4 + 3"
    }

    def "poppop message command '#message' routes to /poppop"() {
        given:
        def cache = new TavernSlashCommandCache(
            new TavernSlashCommandFactory(),
            [PopPopCommandListener],
            new MessageOptionConverter(TypeConverterRegistries.defaultRegistry())
        )

        when:
        def messageCommands = cache.getMessageCommands("poppop")

        then:
        messageCommands.size() == 1
        messageCommands[0].commandId() == new CommandId("poppop", null, null)
        messageCommands[0].commandClass() == PopPopCommand
        messageCommands[0].format().match(message) == Optional.of([:])

        where:
        message << ["poppop", "POPPOP"]
    }

    def "music buttons run their /music subcommands"() {
        given:
        def cache = new TavernSlashCommandCache(
            new TavernSlashCommandFactory(),
            [MusicCommandListener],
            new MessageOptionConverter(TypeConverterRegistries.defaultRegistry())
        )

        when:
        def commandIds = SongEmbedFactory.getMusicButtons(
            new PlaybackModes(RepeatOption.OFF, ShuffleOption.OFF, 0)
        ).getButtons()*.getCustomId().collect { CommandId.parse(it) }

        then:
        commandIds == [
            new CommandId("music", null, "shuffle-toggle"),
            new CommandId("music", null, "repeat-toggle"),
            new CommandId("music", null, "pause-toggle"),
            new CommandId("music", null, "skip")
        ]
        commandIds.every { cache.getCommand(it.command()).isValid(it) && null != cache.createListener(it) }
    }

    def "command id '#id' parses"() {
        expect:
        CommandId.parse(id) == commandId
        CommandId.parse(id).toString() == id

        where:
        id                    || commandId
        "poppop"              || new CommandId("poppop", null, null)
        "music:skip"          || new CommandId("music", null, "skip")
        "music:queue:remove"  || new CommandId("music", "queue", "remove")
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

    def "help groups subcommands under their parent command and top-level commands under other at the end, sorted by alias"() {
        given:
        def cache = new TavernSlashCommandCache(
            new TavernSlashCommandFactory(),
            [MusicCommandListener, PopPopCommandListener, RollSlashCommandListener],
            new MessageOptionConverter(TypeConverterRegistries.defaultRegistry())
        )

        when:
        def help = cache.messageCommandHelp("\$")

        then:
        cache.getAllMessageCommands()*.format()*.getFormat() == [
            "clear", "join", "leave", "nowplaying", "np", "p {song}", "pause", "play {song}", "pn {song}", "poppop", "pp", "queue", "repeat {mode}",
            "resume", "roll {expression}", "shuffle", "shuffle {mode}", "skip", "skip {count}", "stop"
        ]
        help == """# Message Commands

## music
`\$clear`: Clear the queue
`\$join`: Join your voice channel, or move to it from another one
`\$leave`: Stop playing, clear the queue and leave the voice channel
`\$nowplaying`: Get the current song
`\$np`: Get the current song
`\$p {song}`: Add a song to the end of the queue
`\$pause`: Pause the current song
`\$play {song}`: Add a song to the end of the queue
`\$pn {song}`: Add a song to the start of the queue
`\$queue`: Show the current song and the queue
`\$repeat {mode}`: Repeat the current song or the whole queue
`\$resume`: Resume the current song
`\$shuffle`: Shuffle the queue. Default: once
`\$shuffle {mode}`: Shuffle the queue. Default: once
`\$skip`: Skip the current song
`\$skip {count}`: Skip the current song
`\$stop`: Stop playing, clear the queue and leave the voice channel
## roll
`\$roll {expression}`: Custom roll expression similar to roll20
## other
`\$help`: Show this message
`\$poppop`: Pop pop!
`\$pp`: Pop pop!"""
    }

    def "'#message' routes to /song #subCommand"() {
        given:
        def cache = new TavernSlashCommandCache(
            new TavernSlashCommandFactory(),
            [SongCommandListener],
            new MessageOptionConverter(TypeConverterRegistries.defaultRegistry())
        )

        when:
        def messageCommands = cache.getMessageCommands(message.split(" ")[0])

        then:
        messageCommands.size() == 1
        messageCommands[0].commandId() == new CommandId("song", null, subCommand)
        messageCommands[0].commandClass() == commandClass
        messageCommands[0].format().match(message) == Optional.of(options)

        where:
        message                                || subCommand | commandClass      | options
        "save intro https://youtu.be/abc"      || "add"      | AddSongCommand    | [alias: "intro", url: "https://youtu.be/abc"]
        "unsave intro"                         || "remove"   | RemoveSongCommand | [alias: "intro"]
        "songs"                                || "list"     | ListSongsCommand  | [:]
        "ps intro"                             || "play"     | PlaySongCommand   | [alias: "intro"]
    }

    def "help lists the song commands under song"() {
        given:
        def cache = new TavernSlashCommandCache(
            new TavernSlashCommandFactory(),
            [SongCommandListener],
            new MessageOptionConverter(TypeConverterRegistries.defaultRegistry())
        )

        expect:
        cache.messageCommandHelp("\$") == """# Message Commands

## song
`\$ps {alias}`: Add a saved song to the end of the queue
`\$save {alias} {url}`: Save a youtube song under an alias to play it later
`\$songs`: List the saved songs of this server
`\$unsave {alias}`: Delete a saved song
## other
`\$help`: Show this message"""
    }

    def "help alias is reserved"() {
        when:
        new TavernSlashCommandCache(
            new TavernSlashCommandFactory(),
            [HelpAliasListener],
            new MessageOptionConverter(TypeConverterRegistries.defaultRegistry())
        )

        then:
        def ex = thrown(IllegalArgumentException)
        ex.message.contains("reserved")
    }

    @SlashCommand(name = "helper", description = "Help", aliases = [@MessageCommand(alias = "HELP", format = "HELP")])
    static class HelpAliasCommand {
        @SlashCommandCreator
        HelpAliasCommand() {
        }
    }

    static class HelpAliasListener implements SlashCommandListener {
        @Override
        TavernSlashCommand getCommand(TavernSlashCommandFactory factory) {
            return factory.simple(HelpAliasCommand)
        }
    }
}
