package lab.twitter.message;

import io.r2dbc.spi.Readable;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.OffsetDateTime;

@Repository
class MessageRepository {
    private final DatabaseClient db;

    MessageRepository(DatabaseClient db) {
        this.db = db;
    }

    Mono<Message> create(long authorId, String text) {
        return db.sql("INSERT INTO messages (author_id, text) VALUES (:author, :text) RETURNING *")
                .bind("author", authorId).bind("text", text)
                .map(MessageRepository::read).one();
    }

    Mono<Message> find(long id) {
        return db.sql("SELECT * FROM messages WHERE id = :id")
                .bind("id", id).map(MessageRepository::read).one();
    }

    Mono<Message> update(long id, String text) {
        return db.sql("UPDATE messages SET text = :text, updated_at = now() WHERE id = :id RETURNING *")
                .bind("id", id).bind("text", text).map(MessageRepository::read).one();
    }

    Mono<Long> delete(long id) {
        return db.sql("DELETE FROM messages WHERE id = :id")
                .bind("id", id).fetch().rowsUpdated();
    }

    Flux<Message> timeline(Long author, Long before, int limit) {
        var query = db.sql("""
                SELECT * FROM messages
                WHERE (:author IS NULL OR author_id = :author)
                  AND (:before IS NULL OR id < :before)
                ORDER BY id DESC LIMIT :limit
                """).bind("limit", limit);
        query = author == null ? query.bindNull("author", Long.class) : query.bind("author", author);
        query = before == null ? query.bindNull("before", Long.class) : query.bind("before", before);
        return query.map(MessageRepository::read).all();
    }

    Flux<Message> feed(long subscriber, Long before, int limit) {
        var query = db.sql("""
                SELECT m.* FROM messages m
                JOIN subscriptions s ON s.author_id = m.author_id AND s.subscriber_id = :subscriber
                WHERE (:before IS NULL OR m.id < :before)
                ORDER BY m.id DESC LIMIT :limit
                """).bind("subscriber", subscriber).bind("limit", limit);
        query = before == null ? query.bindNull("before", Long.class) : query.bind("before", before);
        return query.map(MessageRepository::read).all();
    }

    private static Message read(Readable row) {
        return new Message(row.get("id", Long.class), row.get("author_id", Long.class),
                row.get("text", String.class), row.get("created_at", OffsetDateTime.class),
                row.get("updated_at", OffsetDateTime.class));
    }
}
