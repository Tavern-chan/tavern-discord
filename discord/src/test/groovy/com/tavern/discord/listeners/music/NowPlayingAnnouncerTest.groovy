package com.tavern.discord.listeners.music

import com.tavern.domain.model.audio.PlaybackModes
import com.tavern.domain.model.audio.RepeatOption
import com.tavern.domain.model.audio.ShuffleOption
import com.tavern.domain.model.audio.SongStartEvent
import com.tavern.domain.model.audio.song.SongMetadata
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.MessageEmbed
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction
import net.dv8tion.jda.api.requests.restaction.MessageEditAction
import spock.lang.Specification

import java.time.Duration
import java.util.function.Consumer

class NowPlayingAnnouncerTest extends Specification {
    private static final String CHANNEL_ID = "channel"

    JDA jda = Mock()
    GuildMessageChannel channel = Mock()
    MessageEditAction editAction = Mock()
    List<MessageCreateAction> sendActions = []
    List<Consumer<Message>> sendSuccess = []
    List<Consumer<Throwable>> sendFailure = []
    List<List<?>> sentComponents = []
    List<List<?>> editedComponents = []
    List<Consumer<Message>> editSuccess = []
    List<Consumer<Throwable>> editFailure = []
    NowPlayingAnnouncer announcer = new NowPlayingAnnouncer(jda, CHANNEL_ID)

    def setup() {
        jda.getChannelById(GuildMessageChannel.class, CHANNEL_ID) >> channel
        channel.getId() >> CHANNEL_ID
        channel.sendMessageEmbeds(_ as MessageEmbed, _ as MessageEmbed[]) >> { sendActions.remove(0) }
        channel.sendMessageEmbeds(_ as Collection) >> { sendActions.remove(0) }
        channel.editMessageComponentsById(_ as String, _ as Collection) >> { String id, Collection components ->
            editedComponents << [id, components]
            editAction
        }
        editAction.queue(_ as Consumer<Message>, _ as Consumer<Throwable>) >> {
            Consumer<Message> success, Consumer<Throwable> failure ->
                if (!editedComponents.last()[1].isEmpty()) {
                    editSuccess << success
                    editFailure << failure
                }
            }
    }

    def "a stale song-start snapshot cannot replace newer modes"() {
        given:
        queueSendAction()
        PlaybackModes newer = modes(RepeatOption.SINGLE, ShuffleOption.CONTINUOUS, 2)
        announcer.updatePlaybackModes(newer)

        when:
        announcer.accept(event("song", modes(RepeatOption.OFF, ShuffleOption.OFF, 1)))

        then:
        sentComponents.size() == 1
        sentButtons(0)[0].getEmoji().getFormatted() == "🔀"
        sentButtons(0)[0].getStyle().name() == "PRIMARY"
        sentButtons(0)[1].getEmoji().getFormatted() == "🔂"
    }

    def "mode updates during delivery are reconciled and in-flight edits are coalesced"() {
        given:
        queueSendAction()
        announcer.accept(event("song", modes(RepeatOption.OFF, ShuffleOption.OFF, 0)))
        sendSuccess[0].accept(message("current"))

        when:
        announcer.updatePlaybackModes(modes(RepeatOption.SINGLE, ShuffleOption.OFF, 1))
        announcer.updatePlaybackModes(modes(RepeatOption.PLAYLIST, ShuffleOption.CONTINUOUS, 2))

        then:
        editedComponents.size() == 1
        sentButtonsFromEdit(0)[1].getEmoji().getFormatted() == "🔂"

        when:
        editSuccess[0].accept(null)

        then:
        editedComponents.size() == 2
        sentButtonsFromEdit(1)[0].getStyle().name() == "PRIMARY"
        sentButtonsFromEdit(1)[1].getEmoji().getFormatted() == "🔁"
    }

    def "a delayed send for a replaced automatic card is retired"() {
        given:
        queueSendAction()
        queueSendAction()
        announcer.accept(event("older", modes(RepeatOption.OFF, ShuffleOption.OFF, 0)))
        announcer.accept(event("newer", modes(RepeatOption.OFF, ShuffleOption.OFF, 0)))

        when:
        sendSuccess[1].accept(message("newer-card"))
        sendSuccess[0].accept(message("older-card"))

        then:
        editedComponents == [["older-card", []]]
    }

    def "retiring a card waits for its component edit before removing its buttons"() {
        given:
        queueSendAction()
        queueSendAction()
        announcer.accept(event("older", modes(RepeatOption.OFF, ShuffleOption.OFF, 0)))
        sendSuccess[0].accept(message("older-card"))
        announcer.updatePlaybackModes(modes(RepeatOption.SINGLE, ShuffleOption.OFF, 1))

        when:
        announcer.accept(event("newer", modes(RepeatOption.SINGLE, ShuffleOption.OFF, 1)))

        then:
        editedComponents.size() == 1
        !editedComponents[0][1].isEmpty()

        when:
        editSuccess[0].accept(null)

        then:
        editedComponents.size() == 2
        editedComponents[1] == ["older-card", []]
    }

    def "failed edits do not block later revisions or disrupt song-start callbacks"() {
        given:
        queueSendAction()
        announcer.accept(event("song", modes(RepeatOption.OFF, ShuffleOption.OFF, 0)))
        sendSuccess[0].accept(message("current"))

        when:
        announcer.updatePlaybackModes(modes(RepeatOption.SINGLE, ShuffleOption.OFF, 1))
        editFailure[0].accept(new IllegalStateException("message deleted"))
        announcer.updatePlaybackModes(modes(RepeatOption.PLAYLIST, ShuffleOption.CONTINUOUS, 2))

        then:
        editedComponents.size() == 2
        sentButtonsFromEdit(1)[0].getStyle().name() == "PRIMARY"
        sentButtonsFromEdit(1)[1].getEmoji().getFormatted() == "🔁"
    }

    def "a clicked manual card is refreshed alongside the automatic card"() {
        given:
        queueSendAction()
        announcer.accept(event("song", modes(RepeatOption.OFF, ShuffleOption.OFF, 0)))
        sendSuccess[0].accept(message("automatic"))

        when:
        announcer.updatePlaybackModes(modes(RepeatOption.SINGLE, ShuffleOption.CONTINUOUS, 1), message("manual"))

        then:
        editedComponents*.first() == ["automatic", "manual"]
        sentButtonsFromEdit(0)[0].getStyle().name() == "PRIMARY"
        sentButtonsFromEdit(1)[1].getEmoji().getFormatted() == "🔂"
    }

    def "a click on the automatic card is refreshed only once"() {
        given:
        queueSendAction()
        announcer.accept(event("song", modes(RepeatOption.OFF, ShuffleOption.OFF, 0)))
        Message automatic = message("automatic")
        sendSuccess[0].accept(automatic)

        when:
        announcer.updatePlaybackModes(modes(RepeatOption.SINGLE, ShuffleOption.OFF, 1), automatic)

        then:
        editedComponents*.first() == ["automatic"]
    }

    def "concurrent clicks on a manual card serialize to the latest mode revision"() {
        given:
        Message manual = message("manual")
        announcer.updatePlaybackModes(modes(RepeatOption.OFF, ShuffleOption.OFF, 0))

        when:
        announcer.updatePlaybackModes(modes(RepeatOption.SINGLE, ShuffleOption.OFF, 1), manual)
        announcer.updatePlaybackModes(modes(RepeatOption.PLAYLIST, ShuffleOption.CONTINUOUS, 2), manual)

        then:
        editedComponents*.first() == ["manual"]
        sentButtonsFromEdit(0)[1].getEmoji().getFormatted() == "🔂"

        when:
        editSuccess[0].accept(null)

        then:
        editedComponents*.first() == ["manual", "manual"]
        sentButtonsFromEdit(1)[0].getStyle().name() == "PRIMARY"
        sentButtonsFromEdit(1)[1].getEmoji().getFormatted() == "🔁"
    }

    private void queueSendAction() {
        MessageCreateAction action = Mock()
        action.setComponents(_ as Object[]) >> { Object[] components ->
            sentComponents << components.toList()
            action
        }
        action.setComponents(_ as Object, _ as Object[]) >> { Object first, Object[] other ->
            sentComponents << ([first] + other.toList())
            action
        }
        action.queue(_ as Consumer<Message>, _ as Consumer<Throwable>) >> {
            Consumer<Message> success, Consumer<Throwable> failure ->
                sendSuccess << success
                sendFailure << failure
        }
        sendActions << action
    }

    private List<?> sentButtons(int index) {
        def row = sentComponents[index][0]
        if (row instanceof Collection) {
            row = row[0]
        }
        while (row instanceof Object[]) {
            row = row[0]
        }
        row.getButtons()
    }

    private List<?> sentButtonsFromEdit(int index) {
        editedComponents[index][1][0].getButtons()
    }

    private static PlaybackModes modes(RepeatOption repeat, ShuffleOption shuffle, long revision) {
        new PlaybackModes(repeat, shuffle, revision)
    }

    private SongStartEvent event(String title, PlaybackModes modes) {
        SongMetadata song = Mock()
        song.getTitle() >> title
        song.getId() >> title
        song.getArtist() >> "artist"
        song.getCurrentTime() >> Duration.ZERO
        song.getDuration() >> Duration.ofMinutes(1)
        song.getUri() >> "https://youtube.com/watch?v=video"
        song.getArtworkUrl() >> "artwork"
        new SongStartEvent(song, modes)
    }

    private Message message(String id) {
        Message message = Mock()
        message.getId() >> id
        message.getChannelId() >> CHANNEL_ID
        message
    }
}