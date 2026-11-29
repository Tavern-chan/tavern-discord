package com.tavern.app.config;

import com.tavern.utilities.StringUtils;

public final class TavernDiscordConfig {
    private String token;
    private String tokenFile;
    private String commandPrefix;

    @Override
    public String toString() {
        return "TavernDiscordConfig{" +
            "token='" + (StringUtils.isNullOrBlank(token) ? "null" : "******") + '\'' +
            ", tokenFile='" + tokenFile + '\'' +
            ", commandPrefix='" + commandPrefix + '\'' +
            '}';
    }

    /**
     * No longer supported, use {@link #getTokenFile()}. Only read so a leftover token fails with a clear error
     */
    public String getToken() {
        return token;
    }

    private void setToken(String token) {
        this.token = token;
    }

    /**
     * Path to a file containing only the Discord bot token, e.g. a compose secret
     */
    public String getTokenFile() {
        return tokenFile;
    }

    private void setTokenFile(String tokenFile) {
        this.tokenFile = tokenFile;
    }

    public String getCommandPrefix() {
        return commandPrefix;
    }

    private void setCommandPrefix(String commandPrefix) {
        this.commandPrefix = commandPrefix;
    }
}
