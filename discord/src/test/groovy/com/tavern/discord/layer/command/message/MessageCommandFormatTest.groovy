package com.tavern.discord.layer.command.message

import com.tavern.discord.layer.command.slash.annotations.MessageCommand
import spock.lang.Specification

class MessageCommandFormatTest extends Specification {

    def "match extracts the remaining text into the trailing placeholder"() {
        given:
        def format = MessageCommandFormat.parse(alias, "$alias {song}")

        when:
        def result = format.match(content)

        then:
        result == Optional.of([song: song])

        where:
        alias  | content                                                  | song
        "play" | "play https://www.youtube.com/watch?v=WCdmNRu3Vjo"       | "https://www.youtube.com/watch?v=WCdmNRu3Vjo"
        "p"    | "p https://www.youtube.com/watch?v=WCdmNRu3Vjo"          | "https://www.youtube.com/watch?v=WCdmNRu3Vjo"
        "play" | "PLAY   never gonna give you up  "                        | "never gonna give you up"
    }

    def "match extracts multiple placeholders separated by literal text"() {
        given:
        def format = MessageCommandFormat.parse("roll", "roll {count}d{sides}")

        expect:
        format.match("roll 2d6") == Optional.of([count: "2", sides: "6"])
        format.match("roll 10D20") == Optional.of([count: "10", sides: "20"])
    }

    def "match is empty when the content doesn't follow the format"() {
        given:
        def format = MessageCommandFormat.parse(alias, pattern)

        expect:
        format.match(content).isEmpty()

        where:
        alias  | pattern                | content
        "play" | "play {song}"          | "play"
        "play" | "play {song}"          | "playsong"
        "p"    | "p {song}"             | "play song"
        "roll" | "roll {count}d{sides}" | "roll 2"
        "roll" | "roll {count}d{sides}" | "roll d6"
    }

    def "match supports formats without placeholders"() {
        given:
        def format = MessageCommandFormat.parse("skip", "skip")

        expect:
        format.match("skip") == Optional.of([:])
        format.match("skip 2").isEmpty()
    }

    def "parse exposes placeholders in order"() {
        expect:
        MessageCommandFormat.parse("roll", "roll {count}d{sides}").placeholders == ["count", "sides"]
    }

    def "of parses every format in declaration order"() {
        when:
        def formats = MessageCommandFormat.of(MultiFormatCommand.getAnnotation(MessageCommand))

        then:
        formats*.getFormat() == ["roll {count}d{sides}", "roll {count} {sides}"]
        formats.find { it.match(message).isPresent() }?.match(message) == Optional.of(expected)

        where:
        message       || expected
        "roll 2d6"    || [count: "2", sides: "6"]
        "roll 2 6"    || [count: "2", sides: "6"]
        "roll 3d 20"  || [count: "3", sides: "20"]
    }

    def "of rejects missing and duplicate formats"() {
        when:
        MessageCommandFormat.of(commandClass.getAnnotation(MessageCommand))

        then:
        thrown(IllegalArgumentException)

        where:
        commandClass << [NoFormatCommand, DuplicateFormatCommand]
    }

    def "parse rejects invalid formats"() {
        when:
        MessageCommandFormat.parse(alias, pattern)

        then:
        thrown(IllegalArgumentException)

        where:
        alias      | pattern
        ""         | "play {song}"
        "pl ay"    | "pl ay {song}"
        "play"     | ""
        "play"     | "p {song}"
        "play"     | "play {a}{b}"
        "play"     | "play {song} {song}"
        "play"     | "play {song"
    }

    @MessageCommand(alias = "roll", format = ["roll {count}d{sides}", "roll {count} {sides}"])
    static class MultiFormatCommand {
    }

    @MessageCommand(alias = "roll", format = [])
    static class NoFormatCommand {
    }

    @MessageCommand(alias = "roll", format = ["roll {count}d{sides}", "ROLL {count}d{sides}"])
    static class DuplicateFormatCommand {
    }
}
