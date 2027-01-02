package com.connectedgames.identity.application.port.in;

import java.util.List;

import com.connectedgames.identity.domain.user.User;
import com.connectedgames.identity.domain.user.UserId;

public interface ReplaceRolesUseCase {

    User replaceRoles(UserId requester, UserId userId, List<RequestedRole> roles);
}
