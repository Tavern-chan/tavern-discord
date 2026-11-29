package com.tavern.app.config;

public final class TavernConfig {
    private TavernDiscordConfig discord;
    private TavernSpotifyConfig spotify;
    private TavernMongoConfig mongo;

    @Override
    public String toString() {
        return "TavernConfig{" +
            "discord=" + discord +
            ", spotify=" + spotify +
            ", mongo=" + mongo +
            '}';
    }

    public TavernDiscordConfig getDiscord() {
        return discord;
    }

    private void setDiscord(TavernDiscordConfig discord) {
        this.discord = discord;
    }

    public TavernSpotifyConfig getSpotify() {
        return spotify;
    }

    private void setSpotify(TavernSpotifyConfig spotify) {
        this.spotify = spotify;
    }

    public TavernMongoConfig getMongo() {
        return mongo;
    }

    private void setMongo(TavernMongoConfig mongo) {
        this.mongo = mongo;
    }
}
