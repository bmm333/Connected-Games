package com.connectedgames.identity.application;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import com.connectedgames.identity.application.port.in.ReplaceRolesUseCase;
import com.connectedgames.identity.application.port.in.RequestedRole;
import com.connectedgames.identity.application.port.out.UserRepository;
import com.connectedgames.identity.application.port.out.VenueDirectory;
import com.connectedgames.identity.domain.user.Role;
import com.connectedgames.identity.domain.user.RoleAssignment;
import com.connectedgames.identity.domain.user.User;
import com.connectedgames.identity.domain.user.UserId;

public final class ReplaceRolesService implements ReplaceRolesUseCase {

    public static final int MAX_ROLES = 20;

    private final UserRepository users;
    private final VenueDirectory venues;

    public ReplaceRolesService(UserRepository users, VenueDirectory venues) {
        this.users = users;
        this.venues = venues;
    }

    @Override
    public User replaceRoles(UserId requester, UserId userId, List<RequestedRole> requested) {
        PlatformAdmins.require(users, requester);
        if (users.findById(userId).isEmpty()) {
            throw new UserNotFoundException("User " + userId.value() + " does not exist");
        }
        if (requested.isEmpty() || requested.size() > MAX_ROLES) {
            throw new IllegalArgumentException("A user has between 1 and " + MAX_ROLES + " roles");
        }
        List<RoleAssignment> roles = requested.stream().map(this::assignment).toList();
        if (new HashSet<>(roles).size() != roles.size()) {
            throw new IllegalArgumentException("The same role is given twice");
        }
        User user = lockedTarget(requester, userId);
        if (requester.equals(userId) && roles.stream().noneMatch(role -> role.role() == Role.PLATFORM_ADMIN)) {
            throw new OwnAdminRoleException();
        }
        User changed = user.withRoles(roles);
        users.save(changed);
        return changed;
    }

    private User lockedTarget(UserId requester, UserId userId) {
        List<UserId> inOrder = Stream.of(requester, userId).distinct()
                .sorted(Comparator.comparing(UserId::value)).toList();
        Map<UserId, User> locked = new HashMap<>();
        for (UserId id : inOrder) {
            users.findByIdForUpdate(id).ifPresent(user -> locked.put(id, user));
        }
        User admin = locked.get(requester);
        if (admin == null || !admin.hasRole(Role.PLATFORM_ADMIN)) {
            throw new NotPlatformAdminException();
        }
        User user = locked.get(userId);
        if (user == null) {
            throw new UserNotFoundException("User " + userId.value() + " does not exist");
        }
        return user;
    }

    private RoleAssignment assignment(RequestedRole requested) {
        if (requested.role() != Role.VENUE_MANAGER) {
            return new RoleAssignment(requested.role(), requested.venueId(), requested.organizationId());
        }
        if (requested.venueId() == null) {
            throw new IllegalArgumentException("A venue manager needs a venue");
        }
        UUID organization = venues.organizationOf(requested.venueId())
                .orElseThrow(() -> new IllegalArgumentException("Venue " + requested.venueId() + " does not exist"));
        if (requested.organizationId() != null && !requested.organizationId().equals(organization)) {
            throw new IllegalArgumentException("Venue " + requested.venueId() + " belongs to another organization");
        }
        return RoleAssignment.venueManager(requested.venueId(), organization);
    }
}
