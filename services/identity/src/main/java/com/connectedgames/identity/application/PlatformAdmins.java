package com.connectedgames.identity.application;

import com.connectedgames.identity.application.port.out.UserRepository;
import com.connectedgames.identity.domain.user.Role;
import com.connectedgames.identity.domain.user.User;
import com.connectedgames.identity.domain.user.UserId;

final class PlatformAdmins {

    private PlatformAdmins() {
    }

    static User require(UserRepository users, UserId requester) {
        User user = users.findById(requester).orElseThrow(NotPlatformAdminException::new);
        if (!user.hasRole(Role.PLATFORM_ADMIN)) {
            throw new NotPlatformAdminException();
        }
        return user;
    }
}
