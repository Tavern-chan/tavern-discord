package com.tavern.app;

import com.fasterxml.jackson.dataformat.javaprop.JavaPropsMapper;
import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.MongoCredential;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;
import com.tavern.app.config.TavernConfig;
import com.tavern.app.config.TavernDiscordConfig;
import com.tavern.app.config.TavernMongoConfig;
import com.tavern.app.lifecycle.LifecycleStatusFile;
import com.tavern.app.lifecycle.MongoLifecycleListener;
import com.tavern.app.lifecycle.ProcessLifecycle;
import com.tavern.audio.GuildLavaPlayer;
import com.tavern.audio.GuildLavaPlayerFactory;
import com.tavern.discord.layer.*;
import com.tavern.discord.listeners.dice.RollSlashCommandListener;
import com.tavern.discord.listeners.dice.roll.DiceFactory;
import com.tavern.discord.listeners.drink.*;
import com.tavern.discord.listeners.config.ConfigCommandListener;
import com.tavern.discord.listeners.drink.quest.CampaignConfigListener;
import com.tavern.discord.listeners.music.EmptyVoiceChannelListener;
import com.tavern.discord.listeners.music.MusicCommandListener;
import com.tavern.discord.listeners.song.SongCommandListener;
import com.tavern.domain.model.*;
import com.tavern.domain.model.audio.song.SavedSongAudioStore;
import com.tavern.domain.model.audio.song.SavedSongRepository;
import com.tavern.domain.model.audio.song.SavedSongService;
import com.tavern.domain.model.guild.GuildService;
import com.tavern.domain.model.guild.GuildServiceCache;
import com.tavern.domain.model.guild.config.GuildConfigRepository;
import com.tavern.domain.model.repository.GetOptions;
import com.tavern.repository.mongo.GridFsSavedSongAudioStore;
import com.tavern.repository.mongo.GuildConfigMongoRepository;
import com.tavern.repository.mongo.SavedSongMongoRepository;
import com.tavern.repository.mongo.codec.TavernCodecRegistry;
import com.tavern.utilities.StringUtils;
import joptsimple.*;
import org.bson.Document;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;
import org.springframework.context.support.GenericApplicationContext;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedList;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class App {
	private static final XLogger logger = XLoggerFactory.getXLogger(App.class);
	// Songs recorded at the same time, and how many more may wait for a free recorder
	private static final int SAVED_SONG_RECORDERS = 2;
	private static final int SAVED_SONG_RECORDING_QUEUE = 8;

	public static void main(String[] pArgs) {
		OptionParser parser = new OptionParser();
		OptionSpec<String> configSpec = parser.accepts("config", "Path to tavern-discord.properties file")
			.withRequiredArg()
			.defaultsTo("tavern-discord.properties");
		OptionSpec<?> helpSpec = parser.acceptsAll(Arrays.asList("help", "h", "?"), "Prints this help message").forHelp();

		OptionSet args = parser.parse(pArgs);
		if (args.has(helpSpec)) {
			try {
				parser.printHelpOn(System.out);
				System.exit(0);
			} catch (IOException ex) {
				throw new IllegalStateException("Failed to print help menu", ex);
			}
		}

		// Current lifecycle state as JSON, used by the docker compose health check
		LifecycleStatusFile.start(LifecycleStatusFile.DEFAULT_PATH, LifecycleStatusFile.DEFAULT_HEARTBEAT);
		ProcessLifecycle process = ProcessLifecycle.start(AppConstants.VERSION);
		try {
			start(process, configSpec, args, pArgs);
		} catch (RuntimeException ex) {
			process.startFailed(ex);
			System.exit(1);
		}
	}

	private static void start(ProcessLifecycle process, OptionSpec<String> configSpec, OptionSet args, String[] pArgs) {
		logger.info("Initializing Tavern v{}", AppConstants.VERSION);
        logger.debug("Running with arguments: {}", Arrays.toString(pArgs));

		TavernConfig config;
		try {
			logger.debug("Running in: {}", new File(".").getAbsoluteFile().getCanonicalFile());
			config = readTavernConfig(configSpec, args);
		} catch (IOException ex) {
			throw new IllegalStateException(String.format("Failed to read configuration file at '%s'", configSpec.value(args)), ex);
		}

        logger.info("Initializing application context");
		DiscordInterfaceImpl discordInterface = new DiscordInterfaceImpl();
        GenericApplicationContext applicationContext = process.closeOnShutdown("spring", new GenericApplicationContext());
        applicationContext.registerBean(TavernMetadata.class, () -> new TavernMetadata(AppConstants.VERSION));
        applicationContext.registerBean(TavernConfig.class, () -> config);
        applicationContext.registerBean(DiceFactory.class, DiceFactory::new);

		logger.info("Initializing MongoDB client");
		MongoClient mongoClient = createMongoClient(config.getMongo());
		MongoDatabase mongoDatabase = mongoClient.getDatabase(config.getMongo().getDatabase());
		try {
			mongoDatabase.runCommand(new Document("ping", 1));
		} catch (RuntimeException ex) {
			MongoLifecycleListener.lifecycle.error("connect_failed", "database", mongoDatabase.getName(), "error", ex.getMessage());
			mongoClient.close();
			throw ex;
		}
		logger.info("Connected to MongoDB database '{}'", mongoDatabase.getName());
		// MongoClient is AutoCloseable, so the context closes it on shutdown
		applicationContext.registerBean(MongoClient.class, () -> mongoClient);
		applicationContext.registerBean(MongoDatabase.class, () -> mongoDatabase);
		GuildConfigRepository guildConfigRepository = new GuildConfigMongoRepository(mongoDatabase);
        applicationContext.registerBean(GuildConfigRepository.class, () -> guildConfigRepository);

		SavedSongRepository savedSongRepository = new SavedSongMongoRepository(mongoDatabase);
		SavedSongAudioStore savedSongAudioStore = new GridFsSavedSongAudioStore(mongoDatabase);
		applicationContext.registerBean(SavedSongRepository.class, () -> savedSongRepository);
		applicationContext.registerBean(SavedSongAudioStore.class, () -> savedSongAudioStore);

		GuildLavaPlayerFactory lavaPlayerFactory = new GuildLavaPlayerFactory(discordInterface, savedSongRepository, savedSongAudioStore);
		// AutoCloseable, so the context shuts the player manager down
		applicationContext.registerBean(GuildLavaPlayerFactory.class, () -> lavaPlayerFactory);

		ExecutorService savedSongExecutor = createSavedSongExecutor();
		SavedSongService savedSongService = new SavedSongService(savedSongRepository, savedSongAudioStore, lavaPlayerFactory.createRecorder(), savedSongExecutor);
		applicationContext.registerBean(SavedSongService.class, () -> savedSongService);
		// Interrupt running recordings on shutdown instead of waiting for them, like ExecutorService.close() would
		applicationContext.registerBean("savedSongExecutor", ExecutorService.class, () -> savedSongExecutor,
			definition -> definition.setDestroyMethodName("shutdownNow"));

		GuildService guildService = new GuildService(discordInterface, guildConfigRepository, new GuildServiceCache<>((guildId, _1) -> lavaPlayerFactory.create(guildId)));
		applicationContext.registerBean(GuildService.class, () -> guildService);

        DrinkPointCache cache = new DrinkPointCache();
        applicationContext.registerBean(DrinkPointCache.class, () -> cache);

        logger.debug("Refreshing and starting application context");
        applicationContext.refresh();
        // Closed by the ProcessLifecycle shutdown hook instead of registerShutdownHook(), after the Discord client
        applicationContext.start();

		logger.info("Initializing Discord API");
		TavernDiscordClient discord = TavernDiscordClient.builder(discordInterface, readDiscordToken(config.getDiscord()))
			.commandPrefix(config.getDiscord().getCommandPrefix())
			.guildCommandPrefix(guildService::getCommandPrefix)
			.injectables(new Injectables() {
				@Override
				public <T> T get(Class<T> type) {
					return applicationContext.getBean(type);
				}
			})
			.listeners(Arrays.asList(
				RollSlashCommandListener.class,
				DrinkCommandListener.class,
				PopPopCommandListener.class,
				DrinkPointCommandListener.class,
				CampaignConfigListener.class,
				MusicCommandListener.class,
				SongCommandListener.class,
				ConfigCommandListener.class
			))
			// Stops the music and leaves the voice channel once all users left it
			.eventListener(new EmptyVoiceChannelListener(guildService))
			.build();
		process.closeOnShutdown("discord", discord);
		discord.initializeGuilds(
			guildConfigRepository,
			guildService.getInitializedGuilds()
		);

		try {
			if (!discord.awaitReady()) {
				logger.error("Failed to connect to discord. Exiting...");
				System.exit(1);
			}
		} catch (InterruptedException ex) {
			throw new IllegalStateException("Interrupted while connecting to Discord", ex);
		}

		logger.info("Tavern Initialized");
		process.started();
    }

	private static ExecutorService createSavedSongExecutor() {
		ThreadPoolExecutor executor = new ThreadPoolExecutor(
			SAVED_SONG_RECORDERS,
			SAVED_SONG_RECORDERS,
			1,
			TimeUnit.MINUTES,
			new ArrayBlockingQueue<>(SAVED_SONG_RECORDING_QUEUE),
			Thread.ofPlatform().name("saved-song-recorder-", 0).daemon(true).factory()
		);
		executor.allowCoreThreadTimeOut(true);
		return executor;
	}

	private static MongoClient createMongoClient(TavernMongoConfig mongoConfig) {
		if (mongoConfig == null || mongoConfig.getConnectionString() == null || mongoConfig.getConnectionString().isBlank()) {
			throw new IllegalStateException("Missing required configuration 'mongo.connectionString'");
		}
		if (mongoConfig.getDatabase() == null || mongoConfig.getDatabase().isBlank()) {
			throw new IllegalStateException("Missing required configuration 'mongo.database'");
		}

		MongoClientSettings.Builder settings = MongoClientSettings.builder()
			.applyConnectionString(new ConnectionString(mongoConfig.getConnectionString()))
			.applicationName("tavern")
			.applyToClusterSettings(cluster -> cluster.addClusterListener(new MongoLifecycleListener()))
			.codecRegistry(TavernCodecRegistry.create());
		if (!StringUtils.isNullOrBlank(mongoConfig.getUsername())) {
			// Keep the password out of the connection string; it is read from a separate file (e.g. a compose secret)
			settings.credential(MongoCredential.createCredential(
				mongoConfig.getUsername(),
				mongoConfig.getAuthDatabase(),
				readMongoPassword(mongoConfig.getPasswordFile())
			));
		}
		return MongoClients.create(settings.build());
	}

	private static String readDiscordToken(TavernDiscordConfig discordConfig) {
		if (discordConfig != null && !StringUtils.isNullOrBlank(discordConfig.getToken())) {
			throw new IllegalStateException("'discord.token' is no longer supported; move the token into a secret file and set 'discord.tokenFile' instead");
		}
		if (discordConfig == null || StringUtils.isNullOrBlank(discordConfig.getTokenFile())) {
			throw new IllegalStateException("Missing required configuration 'discord.tokenFile'");
		}
		return readSecretFile("Discord token", discordConfig.getTokenFile());
	}

	private static char[] readMongoPassword(String passwordFile) {
		if (StringUtils.isNullOrBlank(passwordFile)) {
			throw new IllegalStateException("Missing required configuration 'mongo.passwordFile' (required when 'mongo.username' is set)");
		}
		return readSecretFile("MongoDB password", passwordFile).toCharArray();
	}

	private static String readSecretFile(String description, String file) {
		try {
			// Strip the trailing newline most editors / `echo` add
			String secret = Files.readString(Path.of(file), StandardCharsets.UTF_8).strip();
			if (secret.isEmpty()) {
				throw new IllegalStateException(String.format("%s file '%s' is empty", description, file));
			}
			return secret;
		} catch (IOException ex) {
			throw new IllegalStateException(String.format("Failed to read %s file '%s'", description, file), ex);
		}
	}

	private static TavernConfig readTavernConfig(OptionSpec<String> configSpec, OptionSet args) throws IOException {
		logger.debug("Reading configuration file at {}", configSpec.value(args));

		JavaPropsMapper mapper = new JavaPropsMapper();
		try (Reader tavernPropertiesReader = new FileReader(configSpec.value(args), Constants.CHARSET)) {
			TavernConfig config = mapper.readValue(tavernPropertiesReader, TavernConfig.class);
			logger.info("Successfully loaded configuration: {}", config);
			return config;
		}
	}

}
