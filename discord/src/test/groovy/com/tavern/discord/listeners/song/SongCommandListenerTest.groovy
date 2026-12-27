package com.tavern.discord.listeners.song

import com.tavern.discord.layer.command.CommandContext
import com.tavern.domain.model.audio.GuildAudioPlayer
import com.tavern.domain.model.audio.song.SavedSong
import com.tavern.domain.model.audio.song.SavedSongAliasTakenException
import com.tavern.domain.model.audio.song.SavedSongException
import com.tavern.domain.model.audio.song.SavedSongId
import com.tavern.domain.model.audio.song.SavedSongService
import com.tavern.domain.model.audio.song.SongLoadException
import com.tavern.domain.model.audio.song.SongMetadata
import com.tavern.domain.model.discord.UserId
import com.tavern.domain.model.discord.VoiceChannelId
import com.tavern.domain.model.guild.GuildId
import com.tavern.domain.model.guild.GuildService
import com.tavern.domain.model.guild.GuildServiceCache
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.entities.GuildVoiceState
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.User
import net.dv8tion.jda.api.entities.channel.unions.AudioChannelUnion
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel
import spock.lang.Specification

import java.time.Duration
import java.time.Instant
import java.util.concurrent.CompletableFuture

class SongCommandListenerTest extends Specification {
    private static final GuildId GUILD_ID = new GuildId("guild")
    private static final UserId USER_ID = new UserId("user")
    private static final String URL = "https://youtu.be/abc"

    CommandContext context = Mock()
    SavedSongService savedSongService = Mock()
    SongCommandListener listener = new SongCommandListener()

    def setup() {
        User user = Stub()
        user.getId() >> USER_ID.id
        context.getUser() >> user
        usePlayer(null)
        setField("savedSongService", savedSongService)
        setField("context", context)
        setField("guildId", GUILD_ID)
    }

    def "adding a song defers and replies once it's saved"() {
        given:
        CompletableFuture<SavedSong> saving = new CompletableFuture<>()
        savedSongService.add(GUILD_ID, "Intro", URL, USER_ID) >> saving

        when:
        listener.handle(new AddSongCommand("Intro", URL))

        then:
        1 * context.deferReply()
        0 * context.reply(_ as String)

        when:
        saving.complete(savedSong("intro"))

        then:
        1 * context.reply("Saved **Title** by Artist (1:30) as `intro`")
    }

    def "invalid adds are rejected without deferring"() {
        given:
        savedSongService.add(GUILD_ID, "intro", URL, USER_ID) >> { throw new SavedSongAliasTakenException("intro") }

        when:
        listener.handle(new AddSongCommand("intro", URL))

        then:
        0 * context.deferReply()
        1 * context.replyEphemeral("A song named `intro` is already saved")
    }

    def "failed recordings reply with the reason"() {
        given:
        savedSongService.add(GUILD_ID, "intro", URL, USER_ID) >> CompletableFuture.failedFuture(error)

        when:
        listener.handle(new AddSongCommand("intro", URL))

        then:
        1 * context.deferReply()
        1 * context.reply(reply)

        where:
        error                                        || reply
        new SongLoadException("Live streams can't be saved") || "Live streams can't be saved"
        new SavedSongException("Too many songs")     || "Too many songs"
        new IllegalStateException("boom")            || "Failed to save '$URL'"
    }

    def "removing a song confirms it"() {
        given:
        savedSongService.remove(GUILD_ID, "Intro") >> Optional.of(savedSong("intro"))

        expect:
        listener.handle(new RemoveSongCommand("Intro")) == "Removed `intro` (**Title** by Artist (1:30))"
    }

    def "removing an unknown song says so"() {
        given:
        savedSongService.remove(GUILD_ID, "Missing") >> Optional.empty()

        expect:
        listener.handle(new RemoveSongCommand("Missing")) == "No saved song named `missing`"
    }

    def "songs are listed with their alias"() {
        given:
        savedSongService.list(GUILD_ID) >> [savedSong("a"), savedSong("b")]

        expect:
        listener.handle(new ListSongsCommand()) == "Saved songs:\n`a` — **Title** by Artist (1:30)\n`b` — **Title** by Artist (1:30)"
    }

    def "long lists are capped"() {
        given:
        savedSongService.list(GUILD_ID) >> (1..30).collect { savedSong("song-$it") }

        when:
        String reply = listener.handle(new ListSongsCommand())

        then:
        reply.readLines().size() == 1 + SongCommandListener.MAX_LISTED_SONGS + 1
        reply.endsWith("\n...and 5 more")
    }

    def "an empty list says there are no saved songs"() {
        given:
        savedSongService.list(GUILD_ID) >> []

        expect:
        listener.handle(new ListSongsCommand()) == "No saved songs"
    }

    def "playing requires a voice channel"() {
        given:
        context.getMember() >> null

        when:
        listener.handle(new PlaySongCommand("intro"))

        then:
        1 * context.replyEphemeral("Join a voice channel first")
        0 * savedSongService.find(_, _)
    }

    def "playing an unknown song says so"() {
        given:
        joinVoiceChannel()
        savedSongService.find(GUILD_ID, "Missing") >> Optional.empty()

        when:
        listener.handle(new PlaySongCommand("Missing"))

        then:
        1 * context.replyEphemeral("No saved song named `missing`")
    }

    def "playing a saved song queues it"() {
        given:
        joinVoiceChannel()
        SavedSong song = savedSong("intro")
        savedSongService.find(GUILD_ID, "intro") >> Optional.of(song)
        MessageChannel channel = Stub()
        channel.getId() >> "text"
        context.getChannel() >> channel
        context.getJDA() >> Stub(JDA)
        GuildAudioPlayer player = Mock()
        player.getSongStartListener() >> Optional.empty()
        usePlayer(player)
        SongMetadata metadata = Stub()
        metadata.getTitle() >> "Title"
        metadata.getArtist() >> "Artist"
        metadata.getDuration() >> Duration.ofSeconds(90)

        when:
        listener.handle(new PlaySongCommand("intro"))

        then:
        1 * context.deferReply()
        1 * player.join(new VoiceChannelId("voice"))
        1 * player.play(song) >> [metadata]
        1 * context.reply("Added **Title** by Artist (1:30) to the queue")
    }

    private void joinVoiceChannel() {
        AudioChannelUnion voice = Stub()
        voice.getId() >> "voice"
        GuildVoiceState state = Stub()
        state.getChannel() >> voice
        Member member = Stub()
        member.getVoiceState() >> state
        context.getMember() >> member
    }

    private static SavedSong savedSong(String alias) {
        return new SavedSong(new SavedSongId("id-$alias"), GUILD_ID, alias, "Title", "Artist", Duration.ofSeconds(90),
            URL, null, "audio", USER_ID, Instant.now())
    }

    private void usePlayer(GuildAudioPlayer player) {
        def cache = new GuildServiceCache<GuildAudioPlayer>({ id, user -> player })
        setField("guildService", new GuildService(null, null, cache))
    }

    private void setField(String name, Object value) {
        def field = SongCommandListener.getDeclaredField(name)
        field.accessible = true
        field.set(listener, value)
    }
}
