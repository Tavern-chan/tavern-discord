package com.tavern.app.config;

import com.tavern.utilities.StringUtils;

public final class TavernMongoConfig {
    private String connectionString;
    private String database;
    private String username;
    private String authDatabase;
    private String passwordFile;

    @Override
    public String toString() {
        return "TavernMongoConfig{" +
            "connectionString='" + (StringUtils.isNullOrBlank(connectionString) ? "null" : "******") + '\'' +
            ", database='" + database + '\'' +
            ", username='" + username + '\'' +
            ", authDatabase='" + authDatabase + '\'' +
            ", passwordFile='" + passwordFile + '\'' +
            '}';
    }

    public String getConnectionString() {
        return connectionString;
    }

    private void setConnectionString(String connectionString) {
        this.connectionString = connectionString;
    }

    public String getDatabase() {
        return database;
    }

    private void setDatabase(String database) {
        this.database = database;
    }

    public String getUsername() {
        return username;
    }

    private void setUsername(String username) {
        this.username = username;
    }

    /**
     * Database the user is defined in. Defaults to {@link #getDatabase()} when not set
     */
    public String getAuthDatabase() {
        return StringUtils.isNullOrBlank(authDatabase) ? database : authDatabase;
    }

    private void setAuthDatabase(String authDatabase) {
        this.authDatabase = authDatabase;
    }

    /**
     * Path to a file containing only the password of {@link #getUsername()}, e.g. a compose secret
     */
    public String getPasswordFile() {
        return passwordFile;
    }

    private void setPasswordFile(String passwordFile) {
        this.passwordFile = passwordFile;
    }
}
