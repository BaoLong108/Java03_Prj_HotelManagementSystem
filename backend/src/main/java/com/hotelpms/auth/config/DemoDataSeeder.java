package com.hotelpms.auth.config;

import com.hotelpms.auth.entity.CustomerProfile;
import com.hotelpms.auth.entity.DemoAccountEmails;
import com.hotelpms.auth.entity.RoleCode;
import com.hotelpms.auth.entity.User;
import com.hotelpms.auth.repository.CustomerProfileRepository;
import com.hotelpms.auth.repository.RoleRepository;
import com.hotelpms.auth.repository.UserRepository;
import com.hotelpms.auth.validation.PasswordValidator;
import com.hotelpms.room.entity.Hotel;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@org.springframework.core.annotation.Order(0)
@Profile("dev & !prod & !production & !staging")
@ConditionalOnProperty(name = "app.demo-seed.enabled", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {
    static final String DEFAULT_DEMO_PASSWORD = "123456";

    private final UserRepository users;
    private final RoleRepository roles;
    private final CustomerProfileRepository profiles;
    private final PasswordEncoder passwords;
    private final String demoPassword;

    public DemoDataSeeder(UserRepository users, RoleRepository roles, CustomerProfileRepository profiles,
            PasswordEncoder passwords, @Value("${app.demo-seed.password}") String demoPassword) {
        this.users = users;
        this.roles = roles;
        this.profiles = profiles;
        this.passwords = passwords;
        this.demoPassword = demoPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!DEFAULT_DEMO_PASSWORD.equals(demoPassword) && !new PasswordValidator().isValid(demoPassword, null)) {
            throw new IllegalArgumentException("DEMO_SEED_PASSWORD must satisfy the registration password policy");
        }
        seed(DemoAccountEmails.CUSTOMER, "Demo Customer", RoleCode.CUSTOMER);
        for (Hotel hotel : Hotel.values()) {
            seed(DemoAccountEmails.staff(hotel), hotel == Hotel.SH ? "Demo Staff" : "Demo Staff " + hotel, RoleCode.STAFF, hotel);
        }
        seed(DemoAccountEmails.ADMIN, "Demo Admin", RoleCode.ADMIN);
        seed(DemoAccountEmails.CSKH, "Demo CSKH", RoleCode.CSKH);
    }

    private void seed(String email, String name, RoleCode code) {
        seed(email, name, code, null);
    }

    private void seed(String email, String name, RoleCode code, Hotel hotel) {
        if (users.existsByEmailIgnoreCase(email)) return;
        var role = roles.findByCode(code).orElseThrow();
        User user = new User(email, passwords.encode(demoPassword), name, Set.of(role));
        if (hotel != null) user.assignHotel(hotel);
        users.saveAndFlush(user);
        if (code == RoleCode.CUSTOMER) profiles.save(new CustomerProfile(user, null));
    }
}
