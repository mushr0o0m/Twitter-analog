package lab.twitter.message;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Component
class UsersClient {
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(3);

    private final WebClient client;

    UsersClient(WebClient.Builder builder, @Value("${app.user-service-url}") String baseUrl) {
        this.client = builder.baseUrl(baseUrl).build();
    }

    Mono<Profile> current(Jwt jwt) {
        return client.get().uri("/users/me")
                .headers(headers -> headers.setBearerAuth(jwt.getTokenValue()))
                .retrieve().bodyToMono(Profile.class)
                .switchIfEmpty(Mono.error(unavailable()))
                .timeout(REQUEST_TIMEOUT)
                .onErrorMap(WebClientResponseException.Unauthorized.class,
                        error -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account is unavailable"))
                .onErrorMap(error -> !(error instanceof ResponseStatusException), error -> unavailable());
    }

    Mono<Profile> findAuthor(long id) {
        return client.get().uri("/users/{id}", id)
                .retrieve().bodyToMono(Profile.class)
                .switchIfEmpty(Mono.error(unavailable()))
                .timeout(REQUEST_TIMEOUT)
                .onErrorMap(WebClientResponseException.NotFound.class,
                        error -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Author not found"))
                .onErrorMap(error -> !(error instanceof ResponseStatusException), error -> unavailable());
    }

    Mono<Map<Long, MessageApi.Author>> authors(List<Long> ids, Jwt jwt) {
        if (ids.isEmpty()) {
            return Mono.just(Map.of());
        }

        String query = ids.stream().map(String::valueOf).collect(Collectors.joining(","));
        return client.get().uri(builder -> builder.path("/users").queryParam("ids", query).build())
                .headers(headers -> headers.setBearerAuth(jwt.getTokenValue()))
                .retrieve().bodyToMono(new ParameterizedTypeReference<List<Profile>>() {})
                .switchIfEmpty(Mono.error(unavailable()))
                .map(profiles -> profiles.stream().collect(Collectors.toMap(Profile::id, Profile::author)))
                .timeout(REQUEST_TIMEOUT)
                .onErrorMap(WebClientResponseException.Unauthorized.class,
                        error -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account is unavailable"))
                .onErrorMap(error -> !(error instanceof ResponseStatusException), error -> unavailable());
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "User Service is unavailable");
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Profile(long id, String firstname, String lastname, List<String> roles) {
        boolean hasRole(String role) {
            return roles.contains(role);
        }

        MessageApi.Author author() {
            return new MessageApi.Author(id, firstname, lastname);
        }
    }
}
