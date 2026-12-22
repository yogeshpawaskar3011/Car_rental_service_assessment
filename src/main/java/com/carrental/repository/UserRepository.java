package com.carrental.repository;

import com.carrental.models.User;
import java.util.Optional;

public interface UserRepository {
    void save(User user);

    Optional<User> findById(String userId);
}
