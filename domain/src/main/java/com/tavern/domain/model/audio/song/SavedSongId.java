package com.tavern.domain.model.audio.song;

import com.tavern.domain.model.Identifier;

public class SavedSongId extends Identifier {
    private SavedSongId() { }

    public SavedSongId(String id) {
        super(id);
    }
}
