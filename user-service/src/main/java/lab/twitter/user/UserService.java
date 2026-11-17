package lab.twitter.user;

import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Service
class UserService {
    private static final Duration TOKEN_LIFETIME = Duration.ofHours(1);
    private static final Set<String> ROLES = Set.of("guest", "subscriber", "producer", "admin");

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final JwtEncoder tokens;

    UserService(UserRepository users, PasswordEncoder passwords, JwtEncoder tokens) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
    }

    Mono<UserApi.Auth> register(UserApi.Register request) {
        return create(request, false)
                .flatMap(this::find)
                .map(this::issueToken)
                .onErrorMap(DuplicateKeyException.class, error -> duplicateAccount());
    }

    Mono<UserApi.Auth> login(UserApi.Login request) {
        validatePasswordBytes(request.password());
        return users.findByEmail(normalizeEmail(request.email()))
                .flatMap(account -> Mono.fromCallable(() -> passwords.matches(request.password(), account.passwordHash()))
                        .subscribeOn(Schedulers.boundedElastic())
                        .filter(Boolean::booleanValue)
                        .map(valid -> issueToken(account)))
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password")));
    }

    Mono<UserAccount> current(Jwt jwt) {
        long id;
        try {
            id = Long.parseLong(jwt.getSubject());
        } catch (NumberFormatException exception) {
            return Mono.error(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid token subject"));
        }
        return users.find(id)
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account is unavailable")));
    }

    Mono<UserAccount> find(long id) {
        return users.find(id).switchIfEmpty(Mono.error(UserService::userNotFound));
    }

    Mono<UserApi.Account> update(Jwt jwt, UserApi.Update request) {
        if (request.firstname() == null && request.lastname() == null
                && request.phone() == null && request.password() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide at least one profile field");
        }

        Mono<Optional<String>> hash = request.password() == null
                ? Mono.just(Optional.empty())
                : hash(request.password()).map(Optional::of);
        return current(jwt)
                .flatMap(account -> hash.flatMap(value -> users.update(account.id(),
                        strip(request.firstname()), strip(request.lastname()), request.phone(), value.orElse(null))))
                .switchIfEmpty(Mono.error(UserService::userNotFound))
                .map(UserAccount::account)
                .onErrorMap(DuplicateKeyException.class, error -> duplicateAccount());
    }

    Mono<List<UserApi.Profile>> profiles(Jwt jwt, List<Long> ids) {
        return current(jwt).thenMany(users.findByIds(ids)).map(UserAccount::profile).collectList();
    }

    Mono<UserApi.UserPage> list(Jwt jwt, String role, int page, int limit) {
        if (role != null) {
            validateRole(role);
        }
        long offset = (long) (page - 1) * limit;
        return requireAdmin(jwt).thenMany(users.findPage(role, offset, limit + 1))
                .map(UserAccount::profile)
                .collectList()
                .map(items -> new UserApi.UserPage(items.stream().limit(limit).toList(), page, limit,
                        items.size() > limit));
    }

    Mono<List<String>> roles(Jwt jwt) {
        return requireAdmin(jwt).thenMany(users.roles()).collectList();
    }

    Mono<Void> grant(Jwt jwt, long id, String role) {
        validateRole(role);
        return requireAdmin(jwt).then(find(id)).flatMap(user -> users.grant(user.id(), role));
    }

    Mono<Void> revoke(Jwt jwt, long id, String role) {
        validateRole(role);
        return requireAdmin(jwt).then(find(id)).flatMap(user -> {
            if (role.equals("guest") || (role.equals("admin") && user.bootstrapAdmin())) {
                return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT, "This role cannot be removed"));
            }
            return users.revoke(user.id(), role);
        });
    }

    Mono<Void> delete(Jwt jwt, long id) {
        return requireAdmin(jwt).then(find(id)).flatMap(user -> {
            if (user.bootstrapAdmin()) {
                return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT, "The bootstrap admin cannot be deleted"));
            }
            return users.delete(user.id()).flatMap(count -> count == 0 ? Mono.error(userNotFound()) : Mono.empty());
        });
    }

    @Bean
    ApplicationRunner bootstrapAdmin(Validator validator,
                                     @Value("${app.admin-email}") String email,
                                     @Value("${app.admin-password}") String password) {
        return args -> {
            var account = new UserApi.Register("Lab", "Admin", email, null, password);
            if (!validator.validate(account).isEmpty()) {
                throw new IllegalStateException("Check ADMIN_EMAIL and ADMIN_PASSWORD");
            }
            create(account, true).block();
        };
    }

    private Mono<Long> create(UserApi.Register request, boolean bootstrap) {
        return hash(request.password()).flatMap(value -> users.create(
                request.firstname().strip(), request.lastname().strip(), normalizeEmail(request.email()),
                request.phone(), value, bootstrap));
    }

    private Mono<String> hash(String password) {
        validatePasswordBytes(password);
        return Mono.fromCallable(() -> passwords.encode(password)).subscribeOn(Schedulers.boundedElastic());
    }

    private Mono<UserAccount> requireAdmin(Jwt jwt) {
        return current(jwt).flatMap(user -> user.roles().contains("admin") ? Mono.just(user)
                : Mono.error(new ResponseStatusException(HttpStatus.FORBIDDEN, "The admin role is required")));
    }

    private UserApi.Auth issueToken(UserAccount account) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(SecurityConfig.ISSUER)
                .subject(Long.toString(account.id()))
                .issuedAt(now)
                .expiresAt(now.plus(TOKEN_LIFETIME))
                .build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = tokens.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new UserApi.Auth(token, "Bearer", TOKEN_LIFETIME.toSeconds(), account.account());
    }

    private static void validateRole(String role) {
        if (!ROLES.contains(role)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown role");
        }
    }

    private static void validatePasswordBytes(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password exceeds 72 UTF-8 bytes");
        }
    }

    private static String normalizeEmail(String email) {
        return email.toLowerCase(Locale.ROOT);
    }

    private static String strip(String value) {
        return value == null ? null : value.strip();
    }

    private static ResponseStatusException duplicateAccount() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Email or phone already registered");
    }

    private static ResponseStatusException userNotFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
    }
}
