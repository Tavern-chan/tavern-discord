package com.tavern.discord.listeners.music

import com.tavern.domain.model.audio.GuildAudioPlayer
import com.tavern.domain.model.discord.DiscordInterface
import com.tavern.domain.model.discord.UserId
import com.tavern.domain.model.guild.GuildId
import com.tavern.domain.model.guild.GuildService
import com.tavern.domain.model.guild.GuildServiceCache
import com.tavern.domain.model.guild.config.GuildConfigRepository
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.GuildVoiceState
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.SelfMember
import net.dv8tion.jda.api.entities.User
import net.dv8tion.jda.api.entities.channel.unions.AudioChannelUnion
import net.dv8tion.jda.api.managers.AudioManager
import spock.lang.Specification

import java.time.Duration
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

class EmptyVoiceChannelListenerTest extends Specification {
    private static final String GUILD_ID = "guild"

    GuildAudioPlayer player = Mock()
    ScheduledExecutorService scheduler = Mock()
    ScheduledFuture<?> future = Mock()
    Guild guild = Mock()
    AudioManager audioManager = Mock()
    AudioChannelUnion channel = Mock()
    SelfMember self = Mock()
    GuildVoiceState selfVoiceState = Mock()
    List<Member> members = []
    List<Runnable> scheduled = []
    GuildService guildService = new GuildService(Mock(DiscordInterface), Mock(GuildConfigRepository), new GuildServiceCache<>({ _1, _2 -> player }))
    EmptyVoiceChannelListener listener = new EmptyVoiceChannelListener(guildService, Duration.ofSeconds(30), scheduler)

    def setup() {
        guild.getId() >> GUILD_ID
        guild.getSelfMember() >> self
        guild.getAudioManager() >> audioManager
        self.getVoiceState() >> selfVoiceState
        selfVoiceState.getChannel() >> channel
        channel.getId() >> "voice"
        channel.getMembers() >> { members }
        scheduler.schedule(_ as Runnable, 30_000L, TimeUnit.MILLISECONDS) >> { Runnable task, long delay, TimeUnit unit ->
            scheduled << task
            future
        }
        members << member(true)
    }

    def "leaves and stops the player once only bots are left after the grace period"() {
        given:
        guildService.getOrCreateAudioPlayer(new GuildId(GUILD_ID), new UserId("user"))

        when:
        listener.check(guild)

        then:
        scheduled.size() == 1
        0 * player.stop()

        when:
        scheduled[0].run()

        then:
        1 * player.stop()
    }

    def "closes the audio connection when the guild has no player"() {
        when:
        listener.check(guild)
        scheduled[0].run()

        then:
        1 * audioManager.closeAudioConnection()
    }

    def "stays while a user is in the channel"() {
        given:
        members << member(false)

        when:
        listener.check(guild)

        then:
        scheduled.isEmpty()
    }

    def "a user rejoining cancels leaving"() {
        given:
        guildService.getOrCreateAudioPlayer(new GuildId(GUILD_ID), new UserId("user"))
        listener.check(guild)
        Member user = member(false)

        when:
        members << user
        listener.check(guild)

        then:
        1 * future.cancel(false)

        when: "the cancelled task still runs"
        scheduled[0].run()

        then:
        0 * player.stop()
    }

    def "schedules leaving only once while the channel stays empty"() {
        when:
        listener.check(guild)
        listener.check(guild)

        then:
        scheduled.size() == 1
    }

    def "does nothing while not in a voice channel"() {
        when:
        listener.check(guild)

        then:
        selfVoiceState.getChannel() >> null
        scheduled.isEmpty()
    }

    private Member member(boolean bot) {
        User user = Mock()
        user.isBot() >> bot
        Member member = Mock()
        member.getUser() >> user
        member
    }
}
