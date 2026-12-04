package com.versestudio.support;

import com.mongodb.client.MongoClients;
import java.util.UUID;
import org.testcontainers.mongodb.MongoDBContainer;

/**
 * One MongoDB for every integration test in the JVM, so test classes with the
 * same configuration share a cached Spring context and database.
 *
 * <p>Starts MongoDB with Testcontainers (needs Docker), or, when
 * {@code VERSE_TEST_MONGODB_URI} is set (e.g. {@code mongodb://localhost:27017}),
 * uses that server with a throwaway database that is dropped when the JVM exits.
 */
public final class TestMongo {

    private static final String EXTERNAL_URI = System.getenv("VERSE_TEST_MONGODB_URI");
    private static final String DATABASE = "verse_studio_it_" + UUID.randomUUID().toString().replace("-", "");

    private static String serverUri;

    private TestMongo() {
    }

    /** Connection string including the test database. */
    public static synchronized String uri() {
        if (serverUri == null) {
            serverUri = start();
        }
        return serverUri + "/" + DATABASE;
    }

    private static String start() {
        if (EXTERNAL_URI != null && !EXTERNAL_URI.isBlank()) {
            String external = EXTERNAL_URI.replaceAll("/+$", "");
            Runtime.getRuntime().addShutdownHook(new Thread(TestMongo::dropExternalDatabase));
            return external;
        }
        MongoDBContainer container = new MongoDBContainer("mongo:8.0");
        container.start(); // stopped by Testcontainers' reaper when the JVM exits
        return container.getConnectionString();
    }

    private static void dropExternalDatabase() {
        try (var client = MongoClients.create(EXTERNAL_URI)) {
            client.getDatabase(DATABASE).drop();
        }
    }
}
