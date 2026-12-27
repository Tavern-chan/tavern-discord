package com.tavern.repository.mongo;

import com.mongodb.MongoGridFSException;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.gridfs.GridFSBucket;
import com.mongodb.client.gridfs.GridFSBuckets;
import com.mongodb.client.gridfs.GridFSUploadStream;
import com.tavern.domain.model.audio.song.SavedSongAudioStore;
import org.bson.types.ObjectId;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Stores saved song audio in the {@code saved_song_audio} GridFS bucket.
 */
public class GridFsSavedSongAudioStore implements SavedSongAudioStore {
    private static final XLogger logger = XLoggerFactory.getXLogger(GridFsSavedSongAudioStore.class);

    public static final String BUCKET = "saved_song_audio";

    private final GridFSBucket bucket;

    public GridFsSavedSongAudioStore(MongoDatabase database) {
        this.bucket = GridFSBuckets.create(database, BUCKET);
    }

    @Override
    public String upload(String filename, AudioWriter writer) throws IOException {
        GridFSUploadStream upload = bucket.openUploadStream(filename);
        try {
            // Keep the writer from closing the upload, which would store a partial file
            writer.write(new FilterOutputStream(upload) {
                @Override
                public void write(byte[] b, int off, int len) throws IOException {
                    out.write(b, off, len);
                }

                @Override
                public void close() throws IOException {
                    flush();
                }
            });
        } catch (IOException | RuntimeException | Error ex) {
            abort(upload, ex);
            throw ex;
        }
        upload.close();
        return upload.getObjectId().toHexString();
    }

    @Override
    public InputStream open(String audioId) throws IOException {
        if (!ObjectId.isValid(audioId)) {
            throw new IOException("Invalid audio id '%s'".formatted(audioId));
        }
        try {
            return bucket.openDownloadStream(new ObjectId(audioId));
        } catch (MongoGridFSException ex) {
            throw new IOException("Failed to open audio '%s'".formatted(audioId), ex);
        }
    }

    @Override
    public void delete(String audioId) {
        if (!ObjectId.isValid(audioId)) {
            return;
        }
        try {
            bucket.delete(new ObjectId(audioId));
        } catch (MongoGridFSException ex) {
            logger.debug("Audio '{}' was already deleted", audioId, ex);
        }
    }

    private static void abort(GridFSUploadStream upload, Throwable cause) {
        try {
            upload.abort();
        } catch (RuntimeException ex) {
            cause.addSuppressed(ex);
        }
    }
}
