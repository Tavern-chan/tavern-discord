package com.tavern.discord.listeners.music

import com.tavern.discord.layer.command.CommandContext
import com.tavern.domain.model.audio.GuildAudioPlayer
import com.tavern.domain.model.audio.PlaybackModes
import com.tavern.domain.model.audio.RepeatOption
import com.tavern.domain.model.audio.ShuffleOption
import com.tavern.domain.model.audio.song.SavedSong
import com.tavern.domain.model.audio.song.SavedSongId
import com.tavern.domain.model.audio.song.SavedSongService
import com.tavern.domain.model.audio.song.SongMetadata
import com.tavern.domain.model.audio.song.YoutubeSearchSong
import com.tavern.domain.model.audio.song.YoutubeSong
import com.tavern.domain.model.discord.UserId
import com.tavern.domain.model.discord.VoiceChannelId
import com.tavern.domain.model.guild.GuildId
import com.tavern.domain.model.guild.GuildService
import com.tavern.domain.model.guild.GuildServiceCache
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.entities.GuildVoiceState
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.User
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel
import net.dv8tion.jda.api.entities.channel.unions.AudioChannelUnion
import net.dv8tion.jda.api.entities.SelfMember
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel
import net.dv8tion.jda.api.requests.restaction.MessageEditAction
import spock.lang.Specification

import java.time.Duration
import java.time.Instant
import java.util.Collection
import java.util.Optional
import java.util.function.Consumer

class MusicCommandListenerTest extends Specification {
    private static final String CHANNEL_ID = "channel"
    private static final GuildId GUILD_ID = new GuildId("guild")

    CommandContext context = Mock()
    SavedSongService savedSongService = Mock()
    MusicCommandListener listener = new MusicCommandListener()
    Optional<Message> sourceMessage = Optional.empty()

    def setup() {
        usePlayer(null)
        setField("context", context)
        setField("guildId", GUILD_ID)
        setField("savedSongService", savedSongService)
        context.getSourceMessage() >> { sourceMessage }
        Member member = Mock()
        User user = Mock()
        Guild guild = Mock()
        SelfMember self = Mock()
        user.getId() >> "user"
        guild.getSelfMember() >> self
        context.getMember() >> member
        context.getUser() >> user
        context.getGuild() >> guild
    }

    def "playing a saved song's alias queues the saved song"() {
        given:
        GuildAudioPlayer player = joinWithPlayer()
        SavedSong song = new SavedSong(new SavedSongId("id"), GUILD_ID, "intro", "Title", "Artist",
            Duration.ofSeconds(90), "https://youtu.be/abc", null, "audio", new UserId("user"), Instant.now())
        savedSongService.find(GUILD_ID, "Intro") >> Optional.of(song)

        when:
        listener.handle(new PlayCommand("Intro"))

        then:
        1 * player.play(song) >> [metadata()]
        1 * context.reply("Added **Title** by Artist (1:30) to the queue")
    }

    def "playing a saved song's alias now queues the saved song first"() {
        given:
        GuildAudioPlayer player = joinWithPlayer()
        SavedSong song = new SavedSong(new SavedSongId("id"), GUILD_ID, "intro", "Title", "Artist",
            Duration.ofSeconds(90), "https://youtu.be/abc", null, "audio", new UserId("user"), Instant.now())
        savedSongService.find(GUILD_ID, "intro") >> Optional.of(song)

        when:
        listener.handle(new PlayNowCommand("intro"))

        then:
        1 * player.playNow(song) >> [metadata()]
        1 * context.reply("Added **Title** by Artist (1:30) to the start of the queue")
    }

    def "queries that aren't saved aliases search youtube"() {
        given:
        GuildAudioPlayer player = joinWithPlayer()
        savedSongService.find(GUILD_ID, "some song") >> Optional.empty()

        when:
        listener.handle(new PlayCommand("some song"))

        then:
        1 * player.play({ it instanceof YoutubeSearchSong }) >> [metadata()]
    }

    def "urls are played without looking up saved songs"() {
        given:
        GuildAudioPlayer player = joinWithPlayer()

        when:
        listener.handle(new PlayCommand("https://youtu.be/abc"))

        then:
        0 * savedSongService.find(_, _)
        1 * player.play({ it instanceof YoutubeSong }) >> [metadata()]
    }

    def "a failed saved song lookup falls back to searching youtube"() {
        given:
        GuildAudioPlayer player = joinWithPlayer()
        savedSongService.find(GUILD_ID, "intro") >> { throw new IllegalStateException("mongo down") }

        when:
        listener.handle(new PlayCommand("intro"))

        then:
        1 * player.play({ it instanceof YoutubeSearchSong }) >> [metadata()]
    }

    def "repeat commands retain their existing response while applying the selected mode"() {
        given:
        GuildAudioPlayer player = Mock()
        usePlayer(player)
        player.getPlaybackModes() >> new PlaybackModes(RepeatOption.SINGLE, ShuffleOption.OFF, 1)
        player.getSongStartListener() >> Optional.empty()

        when:
        String response = listener.handle(new RepeatCommand("single"))

        then:
        1 * player.repeat(RepeatOption.SINGLE)
        response == "Repeating the current song"
    }

    def "one-time shuffle preserves the existing response and playback snapshot"() {
        given:
        GuildAudioPlayer player = Mock()
        PlaybackModes unchanged = new PlaybackModes(RepeatOption.OFF, ShuffleOption.OFF, 0)
        usePlayer(player)
        player.getPlaybackModes() >> unchanged
        player.getSongStartListener() >> Optional.empty()

        when:
        String response = listener.handle(new ShuffleCommand(null))

        then:
        1 * player.shuffle(ShuffleOption.ONCE)
        1 * player.getPlaybackModes() >> unchanged
        response == "Shuffled the queue"
    }

    def "a button mode change refreshes its originating manual card"() {
        given:
        JDA jda = Mock()
        GuildMessageChannel channel = Mock()
        MessageEditAction editAction = Mock()
        Message message = Mock()
        message.getId() >> "manual-card"
        message.getChannelId() >> CHANNEL_ID
        jda.getChannelById(GuildMessageChannel.class, CHANNEL_ID) >> channel
        channel.editMessageComponentsById("manual-card", _ as Collection) >> editAction
        editAction.queue(_ as Consumer<Message>, _ as Consumer<Throwable>) >> {}

        NowPlayingAnnouncer announcer = new NowPlayingAnnouncer(jda, CHANNEL_ID)
        GuildAudioPlayer player = Mock()
        usePlayer(player)
        player.getPlaybackModes() >> new PlaybackModes(RepeatOption.SINGLE, ShuffleOption.OFF, 1)
        player.getSongStartListener() >> Optional.of(announcer)
        player.getRepeatMode() >> RepeatOption.SINGLE
        sourceMessage = Optional.of(message)

        when:
        String response = listener.repeatToggle()

        then:
        1 * player.nextRepeatMode()
        response == "Repeat: single"
        1 * channel.editMessageComponentsById("manual-card", { Collection components ->
            components.first().getButtons()[1].getEmoji().getFormatted() == "🔂"
        }) >> editAction
    }

    def "a play/pause click resumes a paused song and shows the pause icon on its card"() {
        given:
        JDA jda = Mock()
        GuildMessageChannel channel = Mock()
        MessageEditAction editAction = Mock()
        Message message = Mock()
        message.getId() >> "manual-card"
        message.getChannelId() >> CHANNEL_ID
        jda.getChannelById(GuildMessageChannel.class, CHANNEL_ID) >> channel
        editAction.queue(_ as Consumer<Message>, _ as Consumer<Throwable>) >> {}

        NowPlayingAnnouncer announcer = new NowPlayingAnnouncer(jda, CHANNEL_ID)
        GuildAudioPlayer player = Mock()
        usePlayer(player)
        player.isPaused() >> true
        player.getPlaybackModes() >> new PlaybackModes(RepeatOption.OFF, ShuffleOption.OFF, false, 1)
        player.getSongStartListener() >> Optional.of(announcer)
        sourceMessage = Optional.of(message)

        when:
        String response = listener.pauseToggle()

        then:
        1 * player.resume()
        0 * player.pause()
        response == "Resumed"
        1 * channel.editMessageComponentsById("manual-card", { Collection components ->
            components.first().getButtons()[2].getEmoji().getFormatted() == "⏸️"
        }) >> editAction
    }

    def "join #scenario"() {
        given:
        GuildAudioPlayer player = Mock()
        usePlayer(player)
        inVoice(context.getMember(), "user-voice")
        inVoice(context.getGuild().getSelfMember(), selfChannel)

        when:
        listener.handle(new JoinCommand())

        then:
        joins * player.join(new VoiceChannelId("user-voice"))
        1 * context.reply(response)

        where:
        scenario                              | selfChannel  | joins | response
        "connects when not in a voice channel" | null         | 1     | "Joined <#user-voice>"
        "moves from another voice channel"     | "other"      | 1     | "Moved to <#user-voice>"
    }

    def "join does nothing when already in the caller's voice channel"() {
        given:
        GuildAudioPlayer player = Mock()
        usePlayer(player)
        inVoice(context.getMember(), "user-voice")
        inVoice(context.getGuild().getSelfMember(), "user-voice")

        when:
        listener.handle(new JoinCommand())

        then:
        0 * player.join(_)
        1 * context.replyEphemeral("Already in <#user-voice>")
    }

    def "join asks the caller to join a voice channel first"() {
        given:
        GuildAudioPlayer player = Mock()
        usePlayer(player)
        inVoice(context.getMember(), null)

        when:
        listener.handle(new JoinCommand())

        then:
        0 * player.join(_)
        1 * context.replyEphemeral("Join a voice channel first")
    }

    def "missing players keep the existing mode command response"() {
        expect:
        listener.repeatToggle() == "Nothing is playing"
    }

    private GuildAudioPlayer joinWithPlayer() {
        AudioChannelUnion voice = Stub()
        voice.getId() >> "voice"
        GuildVoiceState state = Stub()
        state.getChannel() >> voice
        Member member = Stub()
        member.getVoiceState() >> state
        context.getMember() >> member
        User user = Stub()
        user.getId() >> "user"
        context.getUser() >> user
        MessageChannel channel = Stub()
        channel.getId() >> "text"
        context.getChannel() >> channel
        context.getJDA() >> Stub(JDA)

        GuildAudioPlayer player = Mock()
        player.getSongStartListener() >> Optional.empty()
        usePlayer(player)
        return player
    }

    private SongMetadata metadata() {
        SongMetadata metadata = Stub()
        metadata.getTitle() >> "Title"
        metadata.getArtist() >> "Artist"
        metadata.getDuration() >> Duration.ofSeconds(90)
        return metadata
    }

    private void inVoice(Member member, String channelId) {
        GuildVoiceState state = Mock()
        member.getVoiceState() >> state
        if (null != channelId) {
            AudioChannelUnion channel = Mock()
            channel.getId() >> channelId
            channel.getAsMention() >> "<#$channelId>"
            state.getChannel() >> channel
        }
    }

    private void usePlayer(GuildAudioPlayer player) {
        def cache = new GuildServiceCache<GuildAudioPlayer>({ id, user -> player })
        if (null != player) {
            cache.getOrCreate(GUILD_ID, new UserId("user"))
        }
        setField("guildService", new GuildService(null, null, cache))
    }

    private void setField(String name, Object value) {
        def field = MusicCommandListener.getDeclaredField(name)
        field.accessible = true
        field.set(listener, value)
    }
}
