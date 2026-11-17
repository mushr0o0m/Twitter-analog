package lab.twitter.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

final class UserApi {
    private static final String PHONE = "\\+?[0-9]{10,15}";
    private static final String NON_BLANK = "(?sU).*\\S.*";

    private UserApi() {}

    record Register(
            @NotBlank @Size(max = 100) String firstname,
            @NotBlank @Size(max = 100) String lastname,
            @NotBlank @Email @Size(max = 254) String email,
            @Pattern(regexp = PHONE) String phone,
            @NotBlank @Size(min = 8, max = 72) String password) {}

    record Login(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 8, max = 72) String password) {}

    record Update(
            @Size(max = 100) @Pattern(regexp = NON_BLANK) String firstname,
            @Size(max = 100) @Pattern(regexp = NON_BLANK) String lastname,
            @Pattern(regexp = PHONE + "|") String phone,
            @Size(min = 8, max = 72) @Pattern(regexp = NON_BLANK) String password) {}

    record Profile(long id, String firstname, String lastname, List<String> roles) {}

    record Account(long id, String firstname, String lastname, String email, String phone, List<String> roles) {}

    record Auth(String token, String tokenType, long expiresIn, Account user) {}

    record UserPage(List<Profile> items, int page, int limit, boolean hasNext) {}
}
