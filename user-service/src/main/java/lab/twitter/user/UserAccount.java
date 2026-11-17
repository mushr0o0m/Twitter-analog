package lab.twitter.user;

import java.util.List;

record UserAccount(
        long id,
        String firstname,
        String lastname,
        String email,
        String phone,
        String passwordHash,
        boolean bootstrapAdmin,
        List<String> roles) {

    UserApi.Profile profile() {
        return new UserApi.Profile(id, firstname, lastname, roles);
    }

    UserApi.Account account() {
        return new UserApi.Account(id, firstname, lastname, email, phone, roles);
    }
}
