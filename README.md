# tavern-discord
Tavern bot's discord integration

# Build
`./gradlew build`

## Docker
One time build with `docker build -t tavern-discord:dev .`

or watch with `docker compose up --watch`

## Updating Locks

`./gradlew resolveAndLockAll --write-locks`

# Set up
Fill out tavern-discord.properties file

# Run
`./gradlew run --args="--config /path/to/tavern-discord.properties"`

Use `tavern-discord.properties.template` to create `tavern-discord.properties`

