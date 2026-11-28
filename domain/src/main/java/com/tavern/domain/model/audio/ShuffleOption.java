package com.tavern.domain.model.audio;

public enum ShuffleOption {
    /** Shuffle the current queue once */
    ONCE,
    /** Pick each next song at random from the queue */
    CONTINUOUS,
    /** Disable continuous shuffle */
    OFF
}
