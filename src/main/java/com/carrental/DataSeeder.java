package com.carrental;

import com.carrental.models.User;
import com.carrental.repository.UserRepository;
import java.time.LocalDate;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

/** Two users to try the API with: ravi (licensed 2015) and priya (licensed 2025, pays the surcharge). */
@Component
public class DataSeeder implements CommandLineRunner {
    private final UserRepository users;

    public DataSeeder(UserRepository users) {
        this.users = users;
    }

    @Override
    public void run(String... args) {
        users.save(new User("ravi", "Ravi", "ravi@mail.com", "Pune", LocalDate.of(1990, 5, 1),
            "DL-RAVI", LocalDate.of(2015, 6, 1), LocalDate.of(2035, 6, 1)));
        users.save(new User("priya", "Priya", "priya@mail.com", "Mumbai", LocalDate.of(2000, 3, 9),
            "DL-PRIYA", LocalDate.of(2025, 1, 15), LocalDate.of(2045, 1, 15)));
    }
}
