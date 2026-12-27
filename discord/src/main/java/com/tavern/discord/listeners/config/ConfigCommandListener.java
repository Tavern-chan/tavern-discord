package com.tavern.discord.listeners.config;

import com.tavern.discord.layer.annotations.*;
import com.tavern.discord.layer.command.CommandContext;
import com.tavern.discord.layer.command.slash.*;
import com.tavern.discord.layer.command.slash.annotations.SlashCommandHandler;
import com.tavern.domain.model.guild.GuildId;
import com.tavern.domain.model.guild.GuildService;
import com.tavern.domain.model.guild.config.GuildConfigException;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;

/**
 * Configures tavern for a server. Only members who can manage the server may use it.
 */
public class ConfigCommandListener implements SlashCommandListener {
    static final String COMMAND = "config";
    static final Permission REQUIRED_PERMISSION = Permission.MANAGE_SERVER;
    static final String MISSING_PERMISSION = "You need the Manage Server permission to change the configuration";

    @Inject
    private GuildService guildService;

    @Context
    private CommandContext context;

    @Context
    private GuildId guildId;

    @Override
    public TavernSlashCommand getCommand(TavernSlashCommandFactory factory) {
        return factory.builder(COMMAND, "Configure tavern for this server")
            .addSubCommand(PrefixCommand.class)
            // Hides the command from other members; the handlers check again since server admins can override this
            .build(command -> command.setDefaultPermissions(DefaultMemberPermissions.enabledFor(REQUIRED_PERMISSION)));
    }

    @SlashCommandHandler
    public void handle(PrefixCommand command) {
        if (!canConfigure()) {
            context.replyEphemeral(MISSING_PERMISSION);
            return;
        }

        try {
            String prefix = guildService.setCommandPrefix(guildId, command.getPrefix());
            context.reply("Message command prefix set to `%s`, e.g. `%shelp`".formatted(prefix, prefix));
        } catch (GuildConfigException ex) {
            context.replyEphemeral(ex.getMessage());
        }
    }

    private boolean canConfigure() {
        Member member = context.getMember();
        return null != member && member.hasPermission(REQUIRED_PERMISSION);
    }
}
