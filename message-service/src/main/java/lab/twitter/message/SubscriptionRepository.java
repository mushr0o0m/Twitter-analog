package lab.twitter.message;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class SubscriptionRepository {
    private final DatabaseClient db;

    SubscriptionRepository(DatabaseClient db) {
        this.db = db;
    }

    Mono<Void> subscribe(long subscriber, long author) {
        return db.sql("""
                INSERT INTO subscriptions (subscriber_id, author_id)
                VALUES (:subscriber, :author) ON CONFLICT DO NOTHING
                """).bind("subscriber", subscriber).bind("author", author).fetch().rowsUpdated().then();
    }

    Mono<Void> unsubscribe(long subscriber, long author) {
        return db.sql("DELETE FROM subscriptions WHERE subscriber_id = :subscriber AND author_id = :author")
                .bind("subscriber", subscriber).bind("author", author).fetch().rowsUpdated().then();
    }

    Flux<Long> authors(long subscriber) {
        return db.sql("SELECT author_id FROM subscriptions WHERE subscriber_id = :subscriber ORDER BY author_id")
                .bind("subscriber", subscriber).map(row -> row.get("author_id", Long.class)).all();
    }

    Flux<Long> subscribers(long author) {
        return db.sql("SELECT subscriber_id FROM subscriptions WHERE author_id = :author ORDER BY subscriber_id")
                .bind("author", author).map(row -> row.get("subscriber_id", Long.class)).all();
    }
}
