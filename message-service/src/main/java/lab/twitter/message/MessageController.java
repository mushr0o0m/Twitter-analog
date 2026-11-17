package lab.twitter.message;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
class MessageController {
    private final MessageService messages;
    private final SubscriptionService subscriptions;

    MessageController(MessageService messages, SubscriptionService subscriptions) {
        this.messages = messages;
        this.subscriptions = subscriptions;
    }

    @PostMapping("/messages")
    @ResponseStatus(HttpStatus.CREATED)
    Mono<MessageApi.Entry> post(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody MessageApi.Write request) {
        return messages.post(jwt, request.text());
    }

    @GetMapping("/messages/{id}")
    Mono<MessageApi.Entry> get(@PathVariable @Positive long id) {
        return messages.get(id);
    }

    @PatchMapping("/messages/{id}")
    Mono<MessageApi.Entry> edit(@AuthenticationPrincipal Jwt jwt, @PathVariable @Positive long id,
                                @Valid @RequestBody MessageApi.Write request) {
        return messages.edit(jwt, id, request.text());
    }

    @DeleteMapping("/messages/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    Mono<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable @Positive long id) {
        return messages.delete(jwt, id);
    }

    @GetMapping("/messages")
    Mono<MessageApi.Page> timeline(@RequestParam(name = "author_id", required = false) @Positive Long authorId,
                                   @RequestParam(name = "before_id", required = false) @Positive Long beforeId,
                                   @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return messages.timeline(authorId, beforeId, limit);
    }

    @GetMapping("/messages/feed")
    Mono<MessageApi.Page> feed(@AuthenticationPrincipal Jwt jwt,
                               @RequestParam(name = "before_id", required = false) @Positive Long beforeId,
                               @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return messages.feed(jwt, beforeId, limit);
    }

    @PutMapping("/subscriptions/{authorId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    Mono<Void> subscribe(@AuthenticationPrincipal Jwt jwt, @PathVariable @Positive long authorId) {
        return subscriptions.subscribe(jwt, authorId);
    }

    @DeleteMapping("/subscriptions/{authorId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    Mono<Void> unsubscribe(@AuthenticationPrincipal Jwt jwt, @PathVariable @Positive long authorId) {
        return subscriptions.unsubscribe(jwt, authorId);
    }

    @GetMapping("/subscriptions/my")
    Mono<List<Long>> authors(@AuthenticationPrincipal Jwt jwt) {
        return subscriptions.authors(jwt);
    }

    @GetMapping("/subscribers/my")
    Mono<List<Long>> subscribers(@AuthenticationPrincipal Jwt jwt) {
        return subscriptions.subscribers(jwt);
    }
}
