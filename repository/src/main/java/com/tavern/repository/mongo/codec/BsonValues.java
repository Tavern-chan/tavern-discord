package com.tavern.repository.mongo.codec;

import jakarta.annotation.Nullable;
import org.bson.BsonReader;
import org.bson.BsonType;
import org.bson.BsonWriter;
import org.bson.codecs.configuration.CodecConfigurationException;
import org.bson.types.ObjectId;

import java.time.Instant;

/**
 * Helpers for codecs reading and writing optional values. Missing optional values are omitted when writing, and both
 * missing fields and BSON nulls read as null.
 */
final class BsonValues {
    private BsonValues() { }

    static void writeOptionalString(BsonWriter writer, String name, @Nullable String value) {
        if (null != value) {
            writer.writeString(name, value);
        }
    }

    static void writeOptionalDateTime(BsonWriter writer, String name, @Nullable Instant value) {
        if (null != value) {
            writer.writeDateTime(name, value.toEpochMilli());
        }
    }

    /**
     * Read the current value, which must be a string or null
     */
    @Nullable
    static String readOptionalString(BsonReader reader) {
        if (BsonType.NULL == reader.getCurrentBsonType()) {
            reader.readNull();
            return null;
        }
        return reader.readString();
    }

    /**
     * Read the current value, which must be a date time or null
     */
    @Nullable
    static Instant readOptionalDateTime(BsonReader reader) {
        if (BsonType.NULL == reader.getCurrentBsonType()) {
            reader.readNull();
            return null;
        }
        return Instant.ofEpochMilli(reader.readDateTime());
    }

    /**
     * Read the current value, which may be any numeric type, as a long
     */
    static long readLong(BsonReader reader) {
        return switch (reader.getCurrentBsonType()) {
            case INT32 -> reader.readInt32();
            case INT64 -> reader.readInt64();
            case DOUBLE -> (long) reader.readDouble();
            default -> throw new CodecConfigurationException("Expected a number but found " + reader.getCurrentBsonType());
        };
    }

    /**
     * Read the current value, which must be an object id, as its hex string
     */
    static String readObjectIdHex(BsonReader reader) {
        ObjectId id = reader.readObjectId();
        return id.toHexString();
    }

    static <T> T required(@Nullable T value, String name) {
        if (null == value) {
            throw new CodecConfigurationException("Missing required field '" + name + "'");
        }
        return value;
    }
}
