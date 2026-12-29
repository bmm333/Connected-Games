package com.connectedgames.identity.application.port.in;

import java.util.List;
import java.util.Optional;

import com.connectedgames.identity.domain.user.User;
import com.connectedgames.identity.domain.user.UserId;

public interface BrowseUsersUseCase {

    List<User> listUsers(UserId requester, Optional<String> emailContains, int page, int size);

    User getUser(UserId requester, UserId userId);
}
