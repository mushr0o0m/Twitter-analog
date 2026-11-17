package lab.twitter.message;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

@Service
class MessageService {
    private final MessageRepository messages;
    private final UsersClient users;

    MessageService(MessageRepository messages, UsersClient users) {
        this.messages = messages;
        this.users = users;
    }

    Mono<MessageApi.Entry> post(Jwt jwt, String text) {
        return users.current(jwt).flatMap(user -> {
            if (!user.hasRole("producer")) {
                return Mono.error(forbidden("The producer role is required"));
            }
            return messages.create(user.id(), text.strip()).map(message -> message.toEntry(null));
        });
    }

    Mono<MessageApi.Entry> get(long id) {
        return find(id).map(message -> message.toEntry(null));
    }

    Mono<MessageApi.Entry> edit(Jwt jwt, long id, String text) {
        return users.current(jwt).flatMap(user -> find(id).flatMap(message -> {
            if (message.authorId() != user.id()) {
                return Mono.error(forbidden("Only the author can edit a message"));
            }
            return messages.update(id, text.strip()).switchIfEmpty(Mono.error(MessageService::notFound))
                    .map(updated -> updated.toEntry(null));
        }));
    }

    Mono<Void> delete(Jwt jwt, long id) {
        return users.current(jwt).flatMap(user -> find(id).flatMap(message -> {
            if (message.authorId() != user.id() && !user.hasRole("admin")) {
                return Mono.error(forbidden("Only the author or an admin can delete a message"));
            }
            return messages.delete(id).flatMap(count -> count == 0 ? Mono.error(notFound()) : Mono.empty());
        }));
    }

    Mono<MessageApi.Page> timeline(Long author, Long before, int limit) {
        return messages.timeline(author, before, limit + 1).collectList().map(items -> page(items, Map.of(), limit));
    }

    Mono<MessageApi.Page> feed(Jwt jwt, Long before, int limit) {
        return users.current(jwt)
                .flatMap(user -> messages.feed(user.id(), before, limit + 1).collectList())
                .flatMap(items -> {
                    var authorIds = items.stream().limit(limit).map(Message::authorId).distinct().toList();
                    return users.authors(authorIds, jwt).map(authors -> page(items, authors, limit));
                });
    }

    private Mono<Message> find(long id) {
        return messages.find(id).switchIfEmpty(Mono.error(MessageService::notFound));
    }

    private static MessageApi.Page page(List<Message> found, Map<Long, MessageApi.Author> authors, int limit) {
        Long next = found.size() > limit ? found.get(limit - 1).id() : null;
        var entries = found.stream().limit(limit).map(message -> message.toEntry(authors.get(message.authorId()))).toList();
        return new MessageApi.Page(entries, next, limit);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Message not found");
    }

    private static ResponseStatusException forbidden(String reason) {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, reason);
    }
}
