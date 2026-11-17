package lab.twitter.message;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
class SubscriptionService {
    private final SubscriptionRepository subscriptions;
    private final UsersClient users;

    SubscriptionService(SubscriptionRepository subscriptions, UsersClient users) {
        this.subscriptions = subscriptions;
        this.users = users;
    }

    Mono<Void> subscribe(Jwt jwt, long authorId) {
        return users.current(jwt).flatMap(subscriber -> {
            if (subscriber.id() == authorId) {
                return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot follow yourself"));
            }

            return users.findAuthor(authorId).flatMap(author -> {
                if (!author.hasRole("producer")) {
                    return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT, "The target is not a producer"));
                }
                return subscriptions.subscribe(subscriber.id(), author.id());
            });
        });
    }

    Mono<Void> unsubscribe(Jwt jwt, long author) {
        return users.current(jwt).flatMap(subscriber -> subscriptions.unsubscribe(subscriber.id(), author));
    }

    Mono<List<Long>> authors(Jwt jwt) {
        return users.current(jwt).flatMap(subscriber -> subscriptions.authors(subscriber.id()).collectList());
    }

    Mono<List<Long>> subscribers(Jwt jwt) {
        return users.current(jwt).flatMap(author -> subscriptions.subscribers(author.id()).collectList());
    }
}
