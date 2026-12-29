package com.connectedgames.identity.application;

import java.util.List;
import java.util.Optional;

import com.connectedgames.identity.application.port.in.BrowseUsersUseCase;
import com.connectedgames.identity.application.port.out.UserRepository;
import com.connectedgames.identity.domain.user.User;
import com.connectedgames.identity.domain.user.UserId;

public final class BrowseUsersService implements BrowseUsersUseCase {

    public static final int MAX_PAGE_SIZE = 100;
    public static final int MAX_PAGE = 10_000;

    private final UserRepository users;

    public BrowseUsersService(UserRepository users) {
        this.users = users;
    }

    @Override
    public List<User> listUsers(UserId requester, Optional<String> emailContains, int page, int size) {
        PlatformAdmins.require(users, requester);
        if (page < 0 || page > MAX_PAGE || size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("page must be between 0 and " + MAX_PAGE + " and size between 1 and "
                    + MAX_PAGE_SIZE);
        }
        return users.findAll(emailContains.map(String::strip).filter(text -> !text.isEmpty()), page, size);
    }

    @Override
    public User getUser(UserId requester, UserId userId) {
        PlatformAdmins.require(users, requester);
        return users.findById(userId)
                .orElseThrow(() -> new UserNotFoundException("User " + userId.value() + " does not exist"));
    }
}
