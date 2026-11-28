package com.tavern.discord.layer.command.message

import com.tavern.utilities.convert.TypeConverterRegistries
import spock.lang.Specification

class MessageOptionConverterTest extends Specification {
    private final MessageOptionConverter converter = new MessageOptionConverter(TypeConverterRegistries.defaultRegistry())

    def "convert converts text to supported option types"() {
        expect:
        converter.convert(value, type) == expected

        where:
        value   | type          | expected
        "song"  | String        | "song"
        "2"     | Integer       | 2
        "2"     | Integer.TYPE  | 2
        "3"     | Long.TYPE     | 3L
        "1.5"   | Double        | 1.5d
        "yes"   | Boolean.TYPE  | true
        "off"   | Boolean       | false
    }

    def "convert rejects invalid values"() {
        when:
        converter.convert(value, type)

        then:
        def ex = thrown(IllegalArgumentException)
        ex.message.contains(value)

        where:
        value   | type
        "two"   | Integer.TYPE
        "maybe" | Boolean
    }

    def "supports rejects discord types"() {
        expect:
        converter.supports(Integer.TYPE)
        !converter.supports(net.dv8tion.jda.api.entities.User)
    }
}
