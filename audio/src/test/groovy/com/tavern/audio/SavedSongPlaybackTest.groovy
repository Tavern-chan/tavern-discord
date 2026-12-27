package com.tavern.audio

import com.sedmelluq.discord.lavaplayer.player.AudioPlayerManager
import com.sedmelluq.discord.lavaplayer.player.DefaultAudioPlayerManager
import com.tavern.domain.model.audio.song.SavedSong
import com.tavern.domain.model.audio.song.SavedSongAudioStore
import com.tavern.domain.model.audio.song.SavedSongId
import com.tavern.domain.model.audio.song.SavedSongRepository
import com.tavern.domain.model.audio.song.SongLoadException
import com.tavern.domain.model.audio.song.SongMetadata
import com.tavern.domain.model.guild.GuildId
import spock.lang.Specification

import java.time.Duration

/**
 * Plays saved songs through a real player manager. Recording a saved song exercises both the playback of stored
 * frames and the recorder, without needing youtube.
 */
class SavedSongPlaybackTest extends Specification {
    // Opus TOC byte for a 20 ms, full band CELT stereo frame
    private static final byte TOC = (byte) 0xFC
    private static final int FRAMES = 150

    Map<String, byte[]> files = [:]
    SavedSongAudioStore audioStore = new SavedSongAudioStore() {
        @Override
        String upload(String filename, SavedSongAudioStore.AudioWriter writer) throws IOException {
            def out = new ByteArrayOutputStream()
            writer.write(out)
            String id = "audio-" + files.size()
            files[id] = out.toByteArray()
            return id
        }

        @Override
        InputStream open(String audioId) throws IOException {
            return new ByteArrayInputStream(files[audioId])
        }

        @Override
        void delete(String audioId) {
            files.remove(audioId)
        }
    }
    SavedSongRepository repository = Stub()
    AudioPlayerManager manager = new DefaultAudioPlayerManager()

    def setup() {
        manager.registerSourceManager(new SavedSongSourceManager(repository, audioStore))
        files["original"] = frames(FRAMES)
        repository.get(new SavedSongId("song")) >> Optional.of(savedSong(Duration.ofMillis(FRAMES * 20)))
    }

    def cleanup() {
        manager.shutdown()
    }

    def "stored frames play back unchanged and can be recorded again"() {
        given:
        def recorder = new LavaplayerSongRecorder(manager)
        def out = new ByteArrayOutputStream()

        when:
        SongMetadata metadata = recorder.record(savedSong(Duration.ofMillis(FRAMES * 20)), Duration.ofMinutes(1), out)

        then:
        metadata.title == "Title"
        metadata.duration == Duration.ofMillis(FRAMES * 20)
        readFrames(out.toByteArray()) == readFrames(files["original"])
    }

    def "songs longer than the maximum duration aren't recorded"() {
        when:
        new LavaplayerSongRecorder(manager).record(savedSong(Duration.ofMillis(FRAMES * 20)), Duration.ofSeconds(1), new ByteArrayOutputStream())

        then:
        thrown(SongLoadException)
    }

    def "a seek before playback starts at the frame of the position"() {
        given:
        def track = new LavaplayerSongReader(manager, new Object()).read(savedSong(Duration.ofMillis(FRAMES * 20))).first()
        def player = manager.createPlayer()
        track.setPosition(1000)

        when:
        player.playTrack(track)
        def frame = null
        while (null == frame) {
            frame = player.provide(1, java.util.concurrent.TimeUnit.SECONDS)
        }

        then:
        frame.data[1] == (byte) 50

        cleanup:
        player.destroy()
    }

    private static SavedSong savedSong(Duration duration) {
        return new SavedSong(new SavedSongId("song"), new GuildId("guild"), "alias", "Title", "Artist", duration,
            "https://youtu.be/abc", null, "original", null, null)
    }

    private static byte[] frames(int count) {
        def out = new ByteArrayOutputStream()
        def writer = new SavedSongAudioFormat.Writer(out, 48000, 2, 960)
        count.times { i -> writer.writeFrame([TOC, (byte) i, 1, 2, 3] as byte[]) }
        writer.flush()
        return out.toByteArray()
    }

    private static List<List<Byte>> readFrames(byte[] data) {
        def reader = new SavedSongAudioFormat.Reader(new ByteArrayInputStream(data))
        List<List<Byte>> frames = []
        int length
        while ((length = reader.nextFrame()) >= 0) {
            frames << (Arrays.copyOf(reader.buffer, length) as List<Byte>)
        }
        return frames
    }
}
