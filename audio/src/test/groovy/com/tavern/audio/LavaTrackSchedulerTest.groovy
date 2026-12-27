package com.tavern.audio

import com.sedmelluq.discord.lavaplayer.player.AudioPlayer
import com.sedmelluq.discord.lavaplayer.player.DefaultAudioPlayerManager
import com.sedmelluq.discord.lavaplayer.track.AudioTrack
import com.sedmelluq.discord.lavaplayer.track.AudioTrackEndReason
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo
import com.tavern.domain.model.audio.PlaybackModes
import com.tavern.domain.model.audio.RepeatOption
import com.tavern.domain.model.audio.ShuffleOption
import com.tavern.domain.model.audio.SongStartEvent
import spock.lang.Specification

import java.util.function.Consumer

class LavaTrackSchedulerTest extends Specification {
    AudioPlayer player = Mock()
    List<SongStartEvent> started = []
    LavaTrackScheduler scheduler = new LavaTrackScheduler(player, new Random(0), { started << it } as Consumer<SongStartEvent>)

    def setup() {
        // Like lavaplayer, report the start of each started track
        player.startTrack(_ as AudioTrack, _ as boolean) >> { AudioTrack track, boolean noInterrupt ->
            scheduler.onTrackStart(player, track)
            true
        }
    }

    def "a started track is reported once"() {
        given:
        def track = track("a")

        when:
        scheduler.queue([track])

        then:
        started.collect { it.song().getTitle() } == ["a"]
        started.first().modes() == new PlaybackModes(RepeatOption.OFF, ShuffleOption.OFF, 0)
    }

    def "persistent mode changes advance a shared revision and shuffle-once is transient"() {
        when:
        scheduler.repeat(RepeatOption.SINGLE)
        def afterRepeat = scheduler.getPlaybackModes()
        scheduler.repeat(RepeatOption.SINGLE)
        scheduler.shuffle(ShuffleOption.ONCE)
        def afterShuffleOnce = scheduler.getPlaybackModes()
        scheduler.shuffle(ShuffleOption.CONTINUOUS)
        def afterContinuousShuffle = scheduler.getPlaybackModes()
        scheduler.repeat(RepeatOption.PLAYLIST)
        def afterPlaylistRepeat = scheduler.getPlaybackModes()
        scheduler.shuffle(ShuffleOption.OFF)

        then:
        afterRepeat == new PlaybackModes(RepeatOption.SINGLE, ShuffleOption.OFF, 1)
        afterShuffleOnce == afterRepeat
        afterContinuousShuffle == new PlaybackModes(RepeatOption.SINGLE, ShuffleOption.CONTINUOUS, 2)
        afterPlaylistRepeat == new PlaybackModes(RepeatOption.PLAYLIST, ShuffleOption.CONTINUOUS, 3)
        scheduler.getPlaybackModes() == new PlaybackModes(RepeatOption.PLAYLIST, ShuffleOption.OFF, 4)
    }

    def "toggles cycle repeat and continuous shuffle"() {
        when:
        def repeats = (1..3).collect {
            scheduler.nextRepeat()
            scheduler.getRepeat()
        }
        def shuffles = (1..2).collect {
            scheduler.toggleShuffle()
            scheduler.getShuffle()
        }

        then:
        repeats == [RepeatOption.SINGLE, RepeatOption.PLAYLIST, RepeatOption.OFF]
        shuffles == [ShuffleOption.CONTINUOUS, ShuffleOption.OFF]
        scheduler.getPlaybackModes().revision() == 5
    }

    def "reset clears the queue and turns repeat and continuous shuffle off"() {
        given:
        player.getPlayingTrack() >> track("current")
        scheduler.queue([track("a"), track("b")])
        scheduler.repeat(RepeatOption.PLAYLIST)
        scheduler.shuffle(ShuffleOption.CONTINUOUS)

        when:
        scheduler.reset()

        then:
        scheduler.getQueue().isEmpty()
        scheduler.getPlaybackModes() == new PlaybackModes(RepeatOption.OFF, ShuffleOption.OFF, 4)
    }

    def "reset keeps the revision when the modes are already the defaults"() {
        when:
        scheduler.reset()

        then:
        scheduler.getPlaybackModes() == new PlaybackModes(RepeatOption.OFF, ShuffleOption.OFF, 0)
    }

    def "pause and resume events update the snapshot from the player's state"() {
        given:
        boolean paused = true
        player.isPaused() >> { paused }
        scheduler.repeat(RepeatOption.PLAYLIST)

        when:
        scheduler.onPlayerPause(player)
        def afterPause = scheduler.getPlaybackModes()
        scheduler.onPlayerPause(player)
        scheduler.onTrackStart(player, track("a"))

        then:
        afterPause == new PlaybackModes(RepeatOption.PLAYLIST, ShuffleOption.OFF, true, 2)
        scheduler.getPlaybackModes() == afterPause
        started.first().modes() == afterPause

        when: "a late pause event arrives after the player was resumed"
        paused = false
        scheduler.onPlayerResume(player)
        scheduler.onPlayerPause(player)

        then:
        scheduler.getPlaybackModes() == new PlaybackModes(RepeatOption.PLAYLIST, ShuffleOption.OFF, false, 3)
    }

    def "a real player's pause is in the snapshot as soon as setPaused returns"() {
        given:
        def realPlayer = new DefaultAudioPlayerManager().createPlayer()
        def realScheduler = new LavaTrackScheduler(realPlayer)
        realPlayer.addListener(realScheduler)

        when:
        realPlayer.setPaused(true)
        def afterPause = realScheduler.getPlaybackModes().paused()
        realPlayer.setPaused(false)

        then:
        afterPause
        !realScheduler.getPlaybackModes().paused()
        realScheduler.getPlaybackModes().revision() == 2
    }

    def "a started track carries one coherent playback snapshot"() {
        given:
        scheduler.repeat(RepeatOption.SINGLE)
        scheduler.shuffle(ShuffleOption.CONTINUOUS)

        when:
        scheduler.onTrackStart(player, track("a"))

        then:
        started.size() == 1
        started.first().modes() == new PlaybackModes(RepeatOption.SINGLE, ShuffleOption.CONTINUOUS, 2)
    }

    def "repeat-single restarts aren't reported, but the next track is"() {
        given:
        def first = track("a")
        def clone = track("a clone")
        first.makeClone() >> clone
        def second = track("b")
        scheduler.queue([first, second])
        scheduler.repeat(RepeatOption.SINGLE)

        when:
        scheduler.onTrackEnd(player, first, AudioTrackEndReason.FINISHED)

        then:
        started.collect { it.song().getTitle() } == ["a"]

        when:
        scheduler.repeat(RepeatOption.OFF)
        scheduler.onTrackEnd(player, clone, AudioTrackEndReason.FINISHED)

        then:
        started.collect { it.song().getTitle() } == ["a", "b"]
    }

    def "repeat-playlist wrap-around is reported"() {
        given:
        def first = track("a")
        def clone = track("a clone")
        first.makeClone() >> clone
        scheduler.repeat(RepeatOption.PLAYLIST)
        scheduler.queue([first])

        when:
        scheduler.onTrackEnd(player, first, AudioTrackEndReason.FINISHED)

        then:
        started.collect { it.song().getTitle() } == ["a", "a clone"]
    }

    def "skipping to the next track is reported"() {
        given:
        def first = track("a")
        def second = track("b")
        scheduler.queue([first, second])
        player.getPlayingTrack() >> first

        when:
        scheduler.skip(1)

        then:
        started.collect { it.song().getTitle() } == ["a", "b"]
    }

    def "a failing listener doesn't break playback"() {
        given:
        def failing = new LavaTrackScheduler(player, new Random(0), { throw new IllegalStateException("boom") } as Consumer<SongStartEvent>)

        when:
        failing.onTrackStart(player, track("a"))

        then:
        noExceptionThrown()
    }

    def "continuous shuffle shuffles the queue and the next track is the first queued one"() {
        given:
        player.getPlayingTrack() >> track("current")
        def tracks = (1..20).collect { track("t$it") }
        scheduler.queue(tracks)

        when:
        scheduler.toggleShuffle()
        def shuffled = scheduler.getQueue()
        scheduler.skip(1)

        then:
        shuffled != tracks
        shuffled as Set == tracks as Set
        started.last().song().getTitle() == shuffled.first().getInfo().title
        scheduler.getQueue() == shuffled.drop(1)
    }

    def "songs added during continuous shuffle land at random positions"() {
        given:
        player.getPlayingTrack() >> track("current")
        scheduler.shuffle(ShuffleOption.CONTINUOUS)
        def tracks = (1..20).collect { track("t$it") }

        when:
        scheduler.queue(tracks)

        then:
        scheduler.getQueue() != tracks
        scheduler.getQueue() as Set == tracks as Set
    }

    def "songs added without continuous shuffle keep their order"() {
        given:
        player.getPlayingTrack() >> track("current")
        def tracks = (1..20).collect { track("t$it") }

        when:
        scheduler.queue(tracks)

        then:
        scheduler.getQueue() == tracks
    }

    private AudioTrack track(String title) {
        AudioTrack track = Mock()
        track.getInfo() >> new AudioTrackInfo(title, "author", 1000L, title, false, "https://example.com/" + title)
        return track
    }
}
