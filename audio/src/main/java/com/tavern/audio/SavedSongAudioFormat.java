package com.tavern.audio;

import java.io.*;
import java.util.Arrays;

/**
 * Binary format of recorded saved song audio: a header followed by length prefixed Opus packets.
 * <pre>
 * header: "TVRN" | u8 version | i32 sample rate | u8 channels | u16 samples per frame
 * frame:  u16 packet length | packet bytes
 * </pre>
 */
public final class SavedSongAudioFormat {
    static final byte[] MAGIC = {'T', 'V', 'R', 'N'};
    static final int VERSION = 1;
    static final int MAX_PACKET_LENGTH = 0xFFFF;

    private SavedSongAudioFormat() { }

    /**
     * Writes recorded frames. Doesn't close the underlying stream.
     */
    public static final class Writer implements Flushable {
        private final DataOutputStream out;
        private final int sampleRate;
        private final int frameSamples;
        private long frameCount;

        public Writer(OutputStream out, int sampleRate, int channels, int frameSamples) throws IOException {
            if (sampleRate <= 0 || channels <= 0 || channels > 0xFF || frameSamples <= 0 || frameSamples > 0xFFFF) {
                throw new IllegalArgumentException("Unsupported audio format %d Hz, %d channel(s), %d samples per frame"
                    .formatted(sampleRate, channels, frameSamples));
            }
            this.out = new DataOutputStream(new BufferedOutputStream(out));
            this.sampleRate = sampleRate;
            this.frameSamples = frameSamples;
            this.out.write(MAGIC);
            this.out.writeByte(VERSION);
            this.out.writeInt(sampleRate);
            this.out.writeByte(channels);
            this.out.writeShort(frameSamples);
        }

        public void writeFrame(byte[] packet) throws IOException {
            writeFrame(packet, 0, packet.length);
        }

        public void writeFrame(byte[] packet, int offset, int length) throws IOException {
            if (length <= 0 || length > MAX_PACKET_LENGTH) {
                throw new IllegalArgumentException("Invalid packet length " + length);
            }
            out.writeShort(length);
            out.write(packet, offset, length);
            frameCount++;
        }

        public long getFrameCount() {
            return frameCount;
        }

        /**
         * @return The duration of the written frames in milliseconds
         */
        public long getDurationMillis() {
            return frameCount * frameSamples * 1000 / sampleRate;
        }

        @Override
        public void flush() throws IOException {
            out.flush();
        }
    }

    /**
     * Reads recorded frames.
     */
    public static final class Reader implements Closeable {
        private final DataInputStream in;
        private final int sampleRate;
        private final int channels;
        private final int frameSamples;
        private byte[] buffer = new byte[1024];
        private long frameIndex;

        /**
         * Reads the header of the stream
         * @throws IOException If the stream isn't in this format
         */
        public Reader(InputStream in) throws IOException {
            this.in = new DataInputStream(new BufferedInputStream(in));
            byte[] magic = new byte[MAGIC.length];
            this.in.readFully(magic);
            if (!Arrays.equals(MAGIC, magic)) {
                throw new IOException("Not a saved song audio stream");
            }
            int version = this.in.readUnsignedByte();
            if (VERSION != version) {
                throw new IOException("Unsupported saved song audio version " + version);
            }
            this.sampleRate = this.in.readInt();
            this.channels = this.in.readUnsignedByte();
            this.frameSamples = this.in.readUnsignedShort();
            if (sampleRate <= 0 || channels <= 0 || frameSamples <= 0) {
                throw new IOException("Invalid saved song audio header");
            }
        }

        public int getSampleRate() {
            return sampleRate;
        }

        public int getChannels() {
            return channels;
        }

        public int getFrameSamples() {
            return frameSamples;
        }

        /**
         * @return Index of the next frame that will be read
         */
        public long getFrameIndex() {
            return frameIndex;
        }

        /**
         * @return Position of the next frame in milliseconds
         */
        public long getPositionMillis() {
            return frameIndex * frameSamples * 1000 / sampleRate;
        }

        /**
         * @return Index of the frame that contains the position
         */
        public long frameAt(long positionMillis) {
            return Math.max(0, positionMillis) * sampleRate / (1000L * frameSamples);
        }

        /**
         * Read the next frame. The returned array is reused by the following reads.
         * @return The length of the packet in {@link #getBuffer()}, -1 at the end of the stream
         */
        public int nextFrame() throws IOException {
            int first = in.read();
            if (first < 0) {
                return -1;
            }
            int length = (first << 8) | in.readUnsignedByte();
            if (buffer.length < length) {
                buffer = new byte[length];
            }
            in.readFully(buffer, 0, length);
            frameIndex++;
            return length;
        }

        /**
         * @return The packet read by the last {@link #nextFrame()}
         */
        public byte[] getBuffer() {
            return buffer;
        }

        /**
         * Skip frames until the frame at the index is next, or the stream ends
         * @return The index of the next frame
         */
        public long skipTo(long index) throws IOException {
            while (frameIndex < index) {
                int first = in.read();
                if (first < 0) {
                    break;
                }
                int length = (first << 8) | in.readUnsignedByte();
                in.skipNBytes(length);
                frameIndex++;
            }
            return frameIndex;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }
}
