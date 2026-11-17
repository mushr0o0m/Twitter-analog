package lab.twitter.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lab.twitter.message.MessageApplication;
import lab.twitter.user.UserApplication;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.reactive.context.ReactiveWebServerApplicationContext;
import org.springframework.util.function.ThrowingConsumer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class TwitterApiTest {
    private static final String PASSWORD = "Password123";
    private static final String ADMIN_EMAIL = "admin@example.test";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @Container
    private static final PostgreSQLContainer<?> USERS_DB = new PostgreSQLContainer<>("postgres:16");

    @Container
    private static final PostgreSQLContainer<?> MESSAGES_DB = new PostgreSQLContainer<>("postgres:16");

    private static ReactiveWebServerApplicationContext usersApp;
    private static ReactiveWebServerApplicationContext messagesApp;
    private static Api users;
    private static Api messages;

    @BeforeAll
    static void startServices() throws Exception {
        usersApp = start(UserApplication::main, USERS_DB,
                "--app.admin-email=" + ADMIN_EMAIL, "--app.admin-password=" + PASSWORD);
        users = new Api(baseUrl(usersApp));
        messagesApp = start(MessageApplication::main, MESSAGES_DB,
                "--app.user-service-url=" + users.baseUrl());
        messages = new Api(baseUrl(messagesApp));
        users.get("/actuator/health/readiness", 200, null);
        messages.get("/actuator/health/readiness", 200, null);
    }

    @AfterAll
    static void stopServices() {
        try {
            if (messagesApp != null) {
                messagesApp.close();
            }
        } finally {
            if (usersApp != null) {
                usersApp.close();
            }
        }
    }

    @Test
    void registersLogsInAndUpdatesPrivateProfile() throws Exception {
        Account user = register("Reader");
        Account another = register("Another");
        users.send("POST", "/auth/register", 409, null,
                registration("Duplicate", user.email().toUpperCase(Locale.ROOT)));
        users.send("POST", "/auth/login", 401, null, loginBody(user.email(), "Wrong123"));
        var login = users.send("POST", "/auth/login", 200, null,
                loginBody(user.email().toUpperCase(Locale.ROOT), PASSWORD));
        assertThat(login.path("user").path("id").asLong()).isEqualTo(user.id());
        assertThat(login.path("tokenType").asText()).isEqualTo("Bearer");
        assertThat(login.path("expiresIn").asInt()).isEqualTo(3600);

        users.get("/users/me", 401, null);
        users.get("/users/me", 401, "invalid");
        users.get("/users", 403, user.token());
        users.get("/users?ids=0", 400, user.token());
        var profile = users.get("/users/" + user.id(), 200, null);
        assertThat(profile.properties()).extracting(Map.Entry::getKey)
                .containsExactlyInAnyOrder("id", "firstname", "lastname", "roles");

        users.send("PATCH", "/users/me", 400, user.token(), Map.of());
        var updated = users.send("PATCH", "/users/me", 200, user.token(),
                Map.of("firstname", "Обновлённое имя", "phone", "+79001234567"));
        assertThat(updated.path("firstname").asText()).isEqualTo("Обновлённое имя");
        assertThat(updated.path("phone").asText()).isEqualTo("+79001234567");
        assertThat(users.send("PATCH", "/users/me", 200, user.token(), Map.of("phone", ""))
                .path("phone").isNull()).isTrue();
        assertThat(users.get("/users/" + user.id() + "/roles", 200, another.token()))
                .containsExactly(JSON.getNodeFactory().textNode("guest"));
        assertThat(ids(users.get("/users?ids=" + user.id() + "," + another.id(), 200, another.token())))
                .containsExactly(user.id(), another.id());
    }

    @Test
    void checksCurrentRolesAndMessageOwnership() throws Exception {
        Account admin = admin();
        Account author = register("Author");
        Account reader = register("Reader");

        assertThat(users.get("/roles", 200, admin.token())).contains(JSON.getNodeFactory().textNode("admin"));
        users.send("DELETE", rolePath(admin, "admin"), 409, admin.token(), null);
        messages.send("POST", "/messages", 403, author.token(), Map.of("text", "Guest post"));
        users.send("PUT", rolePath(author, "producer"), 403, author.token(), null);
        grantProducer(admin, author);
        var producers = users.get("/users?role=producer", 200, admin.token());
        assertThat(ids(producers.path("items"))).contains(author.id());

        messages.send("POST", "/messages", 400, author.token(), Map.of("text", " "));
        messages.send("POST", "/messages", 400, author.token(), Map.of("text", "Hello", "authorId", reader.id()));
        long message = post(author, "Первое");
        String path = "/messages/" + message;
        messages.send("PATCH", path, 403, reader.token(), Map.of("text", "Чужая правка"));
        var edited = messages.send("PATCH", path, 200, author.token(), Map.of("text", "Обновлено"));
        assertThat(edited.path("text").asText()).isEqualTo("Обновлено");
        assertThat(edited.path("authorId").asLong()).isEqualTo(author.id());
        assertThat(messages.get(path, 200, null)).isEqualTo(edited);
        messages.send("DELETE", path, 403, reader.token(), null);

        users.send("DELETE", rolePath(author, "producer"), 204, admin.token(), null);
        messages.send("POST", "/messages", 403, author.token(), Map.of("text", "Role revoked"));
        users.send("DELETE", "/users/" + author.id(), 204, admin.token(), null);
        users.get("/users/" + author.id(), 404, null);
        users.get("/users/me", 401, author.token());
        messages.get("/messages/feed", 401, author.token());
        assertThat(messages.get(path, 200, null)).isEqualTo(edited);
        messages.send("DELETE", path, 204, admin.token(), null);
        messages.get(path, 404, null);
    }

    @Test
    void followsAuthorsAndPaginatesBothTimelines() throws Exception {
        Account admin = admin();
        Account author = register("Первый автор");
        Account another = register("Второй автор");
        Account reader = register("Reader");
        String feedPath = "/messages/feed";
        String subscription = "/subscriptions/" + author.id();
        messages.get(feedPath, 401, null);
        messages.get("/messages?limit=101", 400, null);
        messages.send("PUT", subscription, 409, reader.token(), null);
        messages.send("PUT", "/subscriptions/" + reader.id(), 400, reader.token(), null);
        messages.send("PUT", "/subscriptions/" + Long.MAX_VALUE, 404, reader.token(), null);
        grantProducer(admin, author);
        grantProducer(admin, another);
        long first = post(author, "Первое");
        long other = post(another, "Другой автор");
        long latest = post(author, "Второе");

        assertThat(ids(messages.get(feedPath, 200, reader.token()).path("items"))).isEmpty();
        messages.send("PUT", subscription, 204, reader.token(), null);
        messages.send("PUT", subscription, 204, reader.token(), null);
        assertThat(longValues(messages.get("/subscriptions/my", 200, reader.token()))).containsExactly(author.id());
        assertThat(longValues(messages.get("/subscribers/my", 200, author.token()))).containsExactly(reader.id());

        String timeline = "/messages?author_id=" + author.id() + "&limit=1";
        assertPage(messages.get(timeline, 200, null), latest, latest);
        assertPage(messages.get(timeline + "&before_id=" + latest, 200, null), first, null);
        var page = messages.get(feedPath + "?limit=1", 200, reader.token());
        assertPage(page, latest, latest);
        assertThat(page.path("items").get(0).path("author").path("firstname").asText())
                .isEqualTo("Первый автор");
        assertPage(messages.get(feedPath + "?limit=1&before_id=" + latest, 200, reader.token()), first, null);

        String otherSubscription = "/subscriptions/" + another.id();
        messages.send("PUT", otherSubscription, 204, reader.token(), null);
        JsonNode items = messages.get(feedPath, 200, reader.token()).path("items");
        assertThat(ids(items)).containsExactly(latest, other, first);
        assertThat(StreamSupport.stream(items.spliterator(), false).map(item -> item.path("author").path("id").asLong()))
                .containsExactly(author.id(), another.id(), author.id());
        messages.send("DELETE", otherSubscription, 204, reader.token(), null);
        messages.send("DELETE", "/messages/" + other, 204, another.token(), null);

        users.send("DELETE", "/users/" + author.id(), 204, admin.token(), null);
        var history = messages.get(feedPath, 200, reader.token()).path("items");
        assertThat(ids(history)).containsExactly(latest, first);
        assertThat(history).allSatisfy(item -> {
            assertThat(item.has("author")).isFalse();
            assertThat(item.path("authorId").asLong()).isEqualTo(author.id());
        });
        messages.send("DELETE", subscription, 204, reader.token(), null);
        assertThat(ids(messages.get(feedPath, 200, reader.token()).path("items"))).isEmpty();
    }

    private static ReactiveWebServerApplicationContext start(ThrowingConsumer<String[]> main,
                                                              PostgreSQLContainer<?> db, String... extraArgs) {
        var arguments = new ArrayList<>(List.of(
                "--server.port=0",
                "--server.address=127.0.0.1",
                "--DB_HOST=" + db.getHost(),
                "--DB_PORT=" + db.getFirstMappedPort(),
                "--DB_NAME=" + db.getDatabaseName(),
                "--DB_USER=" + db.getUsername(),
                "--DB_PASSWORD=" + db.getPassword(),
                "--app.jwt-secret=local-integration-test-signing-key",
                "--spring.main.banner-mode=off"));
        arguments.addAll(List.of(extraArgs));
        var application = SpringApplication.from(main).run(arguments.toArray(String[]::new));
        return (ReactiveWebServerApplicationContext) application.getApplicationContext();
    }

    private static String baseUrl(ReactiveWebServerApplicationContext app) {
        return "http://127.0.0.1:" + app.getWebServer().getPort();
    }

    private static Account register(String name) throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        var auth = users.send("POST", "/auth/register", 201, null, registration(name, email));
        assertThat(auth.path("user").path("roles")).containsExactly(JSON.getNodeFactory().textNode("guest"));
        return account(email, auth);
    }

    private static Account admin() throws Exception {
        return account(ADMIN_EMAIL, users.send("POST", "/auth/login", 200, null, loginBody(ADMIN_EMAIL, PASSWORD)));
    }

    private static Account account(String email, JsonNode auth) {
        return new Account(auth.path("user").path("id").asLong(), email, auth.path("token").asText());
    }

    private static Map<String, String> registration(String name, String email) {
        return Map.of("firstname", name, "lastname", "Test", "email", email, "password", PASSWORD);
    }

    private static Map<String, String> loginBody(String email, String password) {
        return Map.of("email", email, "password", password);
    }

    private static String rolePath(Account account, String role) {
        return "/users/" + account.id() + "/roles/" + role;
    }

    private static void grantProducer(Account admin, Account author) throws Exception {
        users.send("PUT", rolePath(author, "producer"), 204, admin.token(), null);
    }

    private static long post(Account author, String text) throws Exception {
        return messages.send("POST", "/messages", 201, author.token(), Map.of("text", text)).path("id").asLong();
    }

    private static void assertPage(JsonNode page, long id, Long next) {
        assertThat(ids(page.path("items"))).containsExactly(id);
        if (next == null) {
            assertThat(page.path("next").isNull()).isTrue();
        } else {
            assertThat(page.path("next").asLong()).isEqualTo(next);
        }
    }

    private static List<Long> ids(JsonNode items) {
        return StreamSupport.stream(items.spliterator(), false).map(item -> item.path("id").asLong()).toList();
    }

    private static List<Long> longValues(JsonNode items) {
        return StreamSupport.stream(items.spliterator(), false).map(JsonNode::asLong).toList();
    }

    private record Account(long id, String email, String token) {}

    private record Api(String baseUrl) {
        JsonNode get(String path, int status, String token) throws IOException, InterruptedException {
            return send("GET", path, status, token, null);
        }

        JsonNode send(String method, String path, int status, String token, Map<String, ?> body)
                throws IOException, InterruptedException {
            var builder = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(10));
            if (token != null) {
                builder.header("Authorization", "Bearer " + token);
            }
            if (body != null) {
                builder.header("Content-Type", "application/json");
            }
            var publisher = body == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body));
            var response = HTTP.send(builder.method(method, publisher).build(), HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).as("%s %s", method, path).isEqualTo(status);
            return response.body().isEmpty() ? JSON.nullNode() : JSON.readTree(response.body());
        }
    }
}
