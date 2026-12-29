package com.connectedgames.identity.adapters.in.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.connectedgames.identity.adapters.in.web.WebResponses.UserResponse;
import com.connectedgames.identity.application.port.in.BrowseUsersUseCase;
import com.connectedgames.identity.application.port.in.ReplaceRolesUseCase;
import com.connectedgames.identity.application.port.in.RequestedRole;
import com.connectedgames.identity.domain.session.SessionKind;
import com.connectedgames.identity.domain.user.Role;
import com.connectedgames.identity.domain.user.UserId;

import tools.jackson.databind.JsonNode;

@RestController
class UserAdminController {

    private final BrowseUsersUseCase browseUsers;
    private final ReplaceRolesUseCase replaceRoles;

    UserAdminController(BrowseUsersUseCase browseUsers, ReplaceRolesUseCase replaceRoles) {
        this.browseUsers = browseUsers;
        this.replaceRoles = replaceRoles;
    }

    @GetMapping("/users")
    List<UserResponse> listUsers(@AuthenticationPrincipal Jwt token, @RequestParam Optional<String> email,
                                 @RequestParam(defaultValue = "0") int page,
                                 @RequestParam(defaultValue = "50") int size) {
        return browseUsers.listUsers(requester(token), email, page, size).stream().map(UserResponse::from).toList();
    }

    @GetMapping("/users/{userId}")
    UserResponse getUser(@AuthenticationPrincipal Jwt token, @PathVariable UUID userId) {
        return UserResponse.from(browseUsers.getUser(requester(token), new UserId(userId)));
    }

    @PutMapping("/users/{userId}/roles")
    UserResponse replaceRoles(@AuthenticationPrincipal Jwt token, @PathVariable UUID userId,
                              @RequestBody JsonNode body) {
        return UserResponse.from(replaceRoles.replaceRoles(requester(token), new UserId(userId), roles(body)));
    }

    private static UserId requester(Jwt token) {
        if (AccessTokens.kind(token) != SessionKind.USER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a platform administrator can do this");
        }
        return new UserId(AccessTokens.subject(token));
    }

    private static List<RequestedRole> roles(JsonNode body) {
        if (body == null || !body.isObject() || body.get("roles") == null || !body.get("roles").isArray()) {
            throw new IllegalArgumentException("roles must be a list");
        }
        List<RequestedRole> requested = new ArrayList<>();
        for (JsonNode role : body.get("roles")) {
            if (!role.isObject()) {
                throw new IllegalArgumentException("Every role must be an object");
            }
            requested.add(new RequestedRole(role(text(role, "role")), uuid(role, "venueId"), uuid(role, "organizationId")));
        }
        return requested;
    }

    private static Role role(String value) {
        if (value == null) {
            throw new IllegalArgumentException("role is mandatory");
        }
        try {
            return Role.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("role must be one of PLAYER, VENUE_MANAGER, GAME_ADMIN, PLATFORM_ADMIN");
        }
    }

    private static UUID uuid(JsonNode node, String field) {
        String value = text(node, field);
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(field + " must be a uuid");
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isString()) {
            throw new IllegalArgumentException(field + " must be a string");
        }
        return value.asString();
    }
}
