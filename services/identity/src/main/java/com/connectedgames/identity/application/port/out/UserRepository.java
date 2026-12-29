package com.connectedgames.identity.application.port.out;

import com.connectedgames.identity.domain.user.Email;
import com.connectedgames.identity.domain.user.User;
import com.connectedgames.identity.domain.user.UserId;

import java.util.List;
import java.util.Optional;

public interface UserRepository {
    Optional<User> findByEmail(Email email);
    Optional<User> findById(UserId id);
    Optional<User> findByIdForUpdate(UserId id);
    List<User> findAll(Optional<String> emailContains, int page, int size);
    void save(User user);
}
