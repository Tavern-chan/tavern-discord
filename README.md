# tavern-discord
Tavern bot's discord integration

# Build
`./gradlew build`

## Docker
One time build with `docker build -t tavern-discord:dev .`

or watch with `docker compose up --watch`

Compose also starts a MongoDB container (host `mongo`, only reachable from the compose network).
The Discord token and the MongoDB credentials are compose secrets in the git-ignored `secrets/` folder. Create them once:

```bash
mkdir -p secrets && chmod 700 secrets
# Paste the bot token from the Discord developer portal; `read -s` keeps it out of the shell history
read -rs DISCORD_TOKEN && printf '%s' "$DISCORD_TOKEN" > secrets/discord_token && unset DISCORD_TOKEN
printf 'root' > secrets/mongo_root_username
openssl rand -base64 32 | tr -d '\n' > secrets/mongo_root_password
openssl rand -base64 32 | tr -d '\n' > secrets/mongo_tavern_password
chmod 644 secrets/*
```

The `700` folder keeps other host users out, while the `644` files stay readable by the non-root users inside the
containers (compose mounts each file directly, so the folder permissions don't apply there).

On first start (empty `mongo-data` volume), `docker/mongo/init/create-tavern-user.js` creates the `tavern` user with
`readWrite` on the `tavern` database only. Tavern connects as that user (`mongo.username` / `mongo.passwordFile`
in `tavern-discord.properties`), never as root. Init scripts don't run on an existing volume; either recreate it with
`docker compose down -v` (deletes the data) or create the user once by hand:

```bash
docker compose exec mongo sh -c 'mongosh -u "$(cat /run/secrets/mongo_root_username)" -p "$(cat /run/secrets/mongo_root_password)" --authenticationDatabase admin tavern /docker-entrypoint-initdb.d/create-tavern-user.js'
```

## Updating Locks

`./gradlew resolveAndLockAll --write-locks`

# Set up
Fill out tavern-discord.properties file. The Discord token is not set there; `discord.tokenFile` points at a file
containing only the token (`/run/secrets/discord_token` with compose, e.g. `secrets/discord_token` when running on the host)

# Run
`./gradlew run --args="--config /path/to/tavern-discord.properties"`

Use `tavern-discord.properties.template` to create `tavern-discord.properties`

