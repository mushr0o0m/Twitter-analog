package lab.twitter.user;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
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
class UserController {
    private final UserService users;

    UserController(UserService users) {
        this.users = users;
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    Mono<UserApi.Auth> register(@Valid @RequestBody UserApi.Register request) {
        return users.register(request);
    }

    @PostMapping("/auth/login")
    Mono<UserApi.Auth> login(@Valid @RequestBody UserApi.Login request) {
        return users.login(request);
    }

    @GetMapping("/users/me")
    Mono<UserApi.Account> me(@AuthenticationPrincipal Jwt jwt) {
        return users.current(jwt).map(UserAccount::account);
    }

    @PatchMapping("/users/me")
    Mono<UserApi.Account> update(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody UserApi.Update request) {
        return users.update(jwt, request);
    }

    @GetMapping("/users/{id}")
    Mono<UserApi.Profile> profile(@PathVariable @Positive long id) {
        return users.find(id).map(UserAccount::profile);
    }

    @GetMapping(value = "/users", params = "ids")
    Mono<List<UserApi.Profile>> profiles(@AuthenticationPrincipal Jwt jwt,
                                         @RequestParam @Size(min = 1, max = 100) List<@Positive Long> ids) {
        return users.profiles(jwt, ids);
    }

    @GetMapping(value = "/users", params = "!ids")
    Mono<UserApi.UserPage> list(@AuthenticationPrincipal Jwt jwt,
                                @RequestParam(required = false) String role,
                                @RequestParam(defaultValue = "1") @Min(1) int page,
                                @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return users.list(jwt, role, page, limit);
    }

    @GetMapping("/users/{id}/roles")
    Mono<List<String>> userRoles(@AuthenticationPrincipal Jwt jwt, @PathVariable @Positive long id) {
        return users.current(jwt).then(users.find(id)).map(UserAccount::roles);
    }

    @GetMapping("/roles")
    Mono<List<String>> roles(@AuthenticationPrincipal Jwt jwt) {
        return users.roles(jwt);
    }

    @PutMapping("/users/{id}/roles/{role}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    Mono<Void> grant(@AuthenticationPrincipal Jwt jwt, @PathVariable @Positive long id, @PathVariable String role) {
        return users.grant(jwt, id, role);
    }

    @DeleteMapping("/users/{id}/roles/{role}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    Mono<Void> revoke(@AuthenticationPrincipal Jwt jwt, @PathVariable @Positive long id, @PathVariable String role) {
        return users.revoke(jwt, id, role);
    }

    @DeleteMapping("/users/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    Mono<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable @Positive long id) {
        return users.delete(jwt, id);
    }
}
