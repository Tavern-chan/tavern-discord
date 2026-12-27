package com.tavern.audio

import spock.lang.Specification

class SavedSongAudioFormatTest extends Specification {

    def "written frames are read back in order"() {
        given:
        List<byte[]> frames = (1..5).collect { i -> (0..<(i * 10)).collect { (byte) (it + i) } as byte[] }
        byte[] data = write(frames)

        when:
        def reader = new SavedSongAudioFormat.Reader(new ByteArrayInputStream(data))
        List<byte[]> read = []
        int length
        while ((length = reader.nextFrame()) >= 0) {
            read << Arrays.copyOf(reader.buffer, length)
        }

        then:
        reader.sampleRate == 48000
        reader.channels == 2
        reader.frameSamples == 960
        read.size() == frames.size()
        (0..<frames.size()).every { Arrays.equals(read[it], frames[it]) }
        reader.frameIndex == 5
        reader.positionMillis == 100
    }

    def "the duration is calculated from the frame count"() {
        given:
        def writer = new SavedSongAudioFormat.Writer(new ByteArrayOutputStream(), 48000, 2, 960)

        when:
        250.times { writer.writeFrame([1, 2, 3] as byte[]) }

        then:
        writer.frameCount == 250
        writer.durationMillis == 5000
    }

    def "seeking skips to the frame containing the position"() {
        given:
        List<byte[]> frames = (0..<100).collect { [(byte) it, 0, 1] as byte[] }
        def reader = new SavedSongAudioFormat.Reader(new ByteArrayInputStream(write(frames)))

        when:
        long index = reader.skipTo(reader.frameAt(1010))
        int length = reader.nextFrame()

        then:
        index == 50
        length == 3
        reader.buffer[0] == (byte) 50
    }

    def "seeking past the end stops at the last frame"() {
        given:
        def reader = new SavedSongAudioFormat.Reader(new ByteArrayInputStream(write([[1] as byte[], [2] as byte[]])))

        expect:
        reader.skipTo(10) == 2
        reader.nextFrame() == -1
    }

    def "streams in another format are rejected"() {
        when:
        new SavedSongAudioFormat.Reader(new ByteArrayInputStream("OggS-not-tavern".bytes))

        then:
        thrown(IOException)
    }

    private static byte[] write(List<byte[]> frames) {
        def out = new ByteArrayOutputStream()
        def writer = new SavedSongAudioFormat.Writer(out, 48000, 2, 960)
        frames.each { writer.writeFrame(it) }
        writer.flush()
        return out.toByteArray()
    }
}
