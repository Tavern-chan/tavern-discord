package com.tavern.discord.listeners.music

import com.tavern.domain.model.audio.PlaybackModes
import com.tavern.domain.model.audio.RepeatOption
import com.tavern.domain.model.audio.ShuffleOption
import net.dv8tion.jda.api.components.buttons.ButtonStyle
import spock.lang.Specification
import spock.lang.Unroll

class SongEmbedFactoryTest extends Specification {
    @Unroll
    def "buttons render #repeat and #shuffle state"() {
        when:
        def buttons = SongEmbedFactory.getMusicButtons(new PlaybackModes(repeat, shuffle, 0)).getButtons()

        then:
        buttons*.getCustomId() == [
            "music:shuffle-toggle",
            "music:repeat-toggle",
            "music:pause-toggle",
            "music:skip"
        ]
        buttons[0].getEmoji().getFormatted() == "🔀"
        buttons[0].getStyle() == shuffleStyle
        buttons[0].getLabel().isEmpty()
        buttons[1].getEmoji().getFormatted() == repeatEmoji
        buttons[1].getStyle() == repeatStyle
        buttons[1].getLabel().isEmpty()
        buttons[2].getEmoji().getFormatted() == "⏸️"
        buttons[2].getStyle() == ButtonStyle.PRIMARY
        buttons[2].getLabel().isEmpty()
        buttons[3].getEmoji().getFormatted() == "⏭️"
        buttons[3].getStyle() == ButtonStyle.PRIMARY
        buttons[3].getLabel().isEmpty()

        where:
        repeat                | shuffle                   | repeatEmoji | repeatStyle           | shuffleStyle
        RepeatOption.OFF      | ShuffleOption.OFF         | "🔁"        | ButtonStyle.SECONDARY | ButtonStyle.SECONDARY
        RepeatOption.SINGLE   | ShuffleOption.OFF         | "🔂"        | ButtonStyle.PRIMARY   | ButtonStyle.SECONDARY
        RepeatOption.PLAYLIST | ShuffleOption.OFF         | "🔁"        | ButtonStyle.PRIMARY   | ButtonStyle.SECONDARY
        RepeatOption.OFF      | ShuffleOption.CONTINUOUS | "🔁"        | ButtonStyle.SECONDARY | ButtonStyle.PRIMARY
        RepeatOption.SINGLE   | ShuffleOption.CONTINUOUS | "🔂"        | ButtonStyle.PRIMARY   | ButtonStyle.PRIMARY
        RepeatOption.PLAYLIST | ShuffleOption.CONTINUOUS | "🔁"        | ButtonStyle.PRIMARY   | ButtonStyle.PRIMARY
    }

    @Unroll
    def "play/pause shows #emoji when paused is #paused"() {
        when:
        def button = SongEmbedFactory.getMusicButtons(
            new PlaybackModes(RepeatOption.OFF, ShuffleOption.OFF, paused, 0)
        ).getButtons()[2]

        then:
        button.getCustomId() == "music:pause-toggle"
        button.getEmoji().getFormatted() == emoji
        button.getStyle() == ButtonStyle.PRIMARY
        button.getLabel().isEmpty()

        where:
        paused | emoji
        true   | "▶️"
        false  | "⏸️"
    }
}