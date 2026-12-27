package com.tavern.domain.model.audio.song;

import com.tavern.domain.model.guild.GuildId;
import com.tavern.domain.model.repository.GetOneRepository;
import com.tavern.domain.model.repository.SaveRepository;

import java.util.List;
import java.util.Optional;

/**
 * Stores the metadata of saved songs. Aliases are unique within a guild.
 */
public interface SavedSongRepository extends GetOneRepository<SavedSongId, SavedSong>, SaveRepository<SavedSongId, SavedSong> {
    /**
     * {@inheritDoc}
     * @throws SavedSongAliasTakenException If another song in the guild already uses the alias
     */
    @Override
    SavedSongId save(SavedSong song);

    /**
     * @param guildId The guild the song belongs to
     * @param alias The normalized alias
     * @return The song saved under the alias, empty if there is none
     */
    Optional<SavedSong> findByAlias(GuildId guildId, String alias);

    /**
     * @param guildId The guild to list the songs of
     * @return The songs of the guild, sorted by alias
     */
    List<SavedSong> findByGuild(GuildId guildId);

    /**
     * @param id The song to delete
     * @return True if the song existed and was deleted
     */
    boolean delete(SavedSongId id);
}
