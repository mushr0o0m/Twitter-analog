package lab.twitter.user;

import io.r2dbc.spi.Readable;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Repository
class UserRepository {
    private static final String ACCOUNT_COLUMNS = """
            SELECT u.*,
                   ARRAY(SELECT role_name FROM user_roles WHERE user_id = u.id ORDER BY role_name) AS roles
            """;

    private final DatabaseClient db;

    UserRepository(DatabaseClient db) {
        this.db = db;
    }

    Mono<Long> create(String firstname, String lastname, String email, String phone, String hash, boolean bootstrap) {
        var query = db.sql("""
                WITH inserted AS (
                    INSERT INTO users (firstname, lastname, email, phone, password_hash, bootstrap_admin)
                    VALUES (:firstname, :lastname, :email, :phone, :hash, :bootstrap)
                    ON CONFLICT (bootstrap_admin) WHERE bootstrap_admin DO NOTHING
                    RETURNING id
                ), granted AS (
                    INSERT INTO user_roles (user_id, role_name)
                    SELECT inserted.id, roles.name FROM inserted CROSS JOIN roles
                    WHERE roles.name = 'guest' OR (:bootstrap AND roles.name = 'admin')
                )
                SELECT id FROM inserted
                """)
                .bind("firstname", firstname)
                .bind("lastname", lastname)
                .bind("email", email)
                .bind("hash", hash)
                .bind("bootstrap", bootstrap);
        query = phone == null ? query.bindNull("phone", String.class) : query.bind("phone", phone);
        return query.map(row -> row.get("id", Long.class)).one();
    }

    Mono<UserAccount> find(long id) {
        return db.sql(ACCOUNT_COLUMNS + "FROM users u WHERE u.id = :id")
                .bind("id", id).map(UserRepository::read).one();
    }

    Mono<UserAccount> findByEmail(String email) {
        return db.sql(ACCOUNT_COLUMNS + "FROM users u WHERE u.email = :email")
                .bind("email", email).map(UserRepository::read).one();
    }

    Flux<UserAccount> findByIds(List<Long> ids) {
        return db.sql(ACCOUNT_COLUMNS + "FROM users u WHERE u.id IN (:ids) ORDER BY u.id")
                .bind("ids", ids).map(UserRepository::read).all();
    }

    Flux<UserAccount> findPage(String role, long offset, int limit) {
        var query = db.sql(ACCOUNT_COLUMNS + """
                FROM users u
                WHERE (:role IS NULL OR EXISTS (
                    SELECT 1 FROM user_roles WHERE user_id = u.id AND role_name = :role
                ))
                ORDER BY u.id OFFSET :offset LIMIT :limit
                """)
                .bind("offset", offset)
                .bind("limit", limit);
        query = role == null ? query.bindNull("role", String.class) : query.bind("role", role);
        return query.map(UserRepository::read).all();
    }

    Mono<UserAccount> update(long id, String firstname, String lastname, String phone, String hash) {
        var query = db.sql("""
                WITH changed AS (
                    UPDATE users
                    SET firstname = COALESCE(:firstname, firstname),
                        lastname = COALESCE(:lastname, lastname),
                        phone = CASE WHEN :changePhone THEN NULLIF(:phone, '') ELSE phone END,
                        password_hash = COALESCE(:hash, password_hash)
                    WHERE id = :id
                    RETURNING *
                )
                """ + ACCOUNT_COLUMNS + "FROM changed u")
                .bind("id", id)
                .bind("changePhone", phone != null);
        query = firstname == null ? query.bindNull("firstname", String.class) : query.bind("firstname", firstname);
        query = lastname == null ? query.bindNull("lastname", String.class) : query.bind("lastname", lastname);
        query = phone == null ? query.bindNull("phone", String.class) : query.bind("phone", phone);
        query = hash == null ? query.bindNull("hash", String.class) : query.bind("hash", hash);
        return query.map(UserRepository::read).one();
    }

    Flux<String> roles() {
        return db.sql("SELECT name FROM roles ORDER BY name").map(row -> row.get("name", String.class)).all();
    }

    Mono<Void> grant(long userId, String role) {
        return db.sql("INSERT INTO user_roles (user_id, role_name) VALUES (:id, :role) ON CONFLICT DO NOTHING")
                .bind("id", userId).bind("role", role).fetch().rowsUpdated().then();
    }

    Mono<Void> revoke(long userId, String role) {
        return db.sql("DELETE FROM user_roles WHERE user_id = :id AND role_name = :role")
                .bind("id", userId).bind("role", role).fetch().rowsUpdated().then();
    }

    Mono<Long> delete(long userId) {
        return db.sql("DELETE FROM users WHERE id = :id")
                .bind("id", userId).fetch().rowsUpdated();
    }

    private static UserAccount read(Readable row) {
        return new UserAccount(
                row.get("id", Long.class),
                row.get("firstname", String.class),
                row.get("lastname", String.class),
                row.get("email", String.class),
                row.get("phone", String.class),
                row.get("password_hash", String.class),
                row.get("bootstrap_admin", Boolean.class),
                List.of(row.get("roles", String[].class)));
    }
}
