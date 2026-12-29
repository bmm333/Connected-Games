package com.connectedgames.identity.application;

import com.connectedgames.identity.application.port.in.RequestedRole;
import com.connectedgames.identity.application.port.out.CatalogUnavailableException;
import com.connectedgames.identity.domain.user.Role;
import com.connectedgames.identity.domain.user.RoleAssignment;
import com.connectedgames.identity.domain.user.User;
import com.connectedgames.identity.domain.user.UserId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.connectedgames.identity.application.IdentityFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserAdministrationServicesTest {

    private static final UUID BELVEDERE = UUID.randomUUID();
    private static final UUID GROUP = UUID.randomUUID();

    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private final FakeVenueDirectory venues = new FakeVenueDirectory();
    private final BrowseUsersService browse = new BrowseUsersService(users);
    private final ReplaceRolesService replace = new ReplaceRolesService(users, venues);

    private final User admin = user("admin@example.com", "secret123", List.of(RoleAssignment.of(Role.PLATFORM_ADMIN)));
    private final User manager = user("gestore@example.com", "secret123", List.of(RoleAssignment.of(Role.PLAYER),
            RoleAssignment.venueManager(BELVEDERE, GROUP)));
    private final User player = user("giulia@example.com", "secret123", List.of(RoleAssignment.of(Role.PLAYER)));

    @BeforeEach
    void setUp() {
        users.save(admin);
        users.save(manager);
        users.save(player);
        venues.add(BELVEDERE, GROUP);
    }

    private static RequestedRole role(Role role) {
        return new RequestedRole(role, null, null);
    }

    @Test
    void thePlatformAdminListsTheUsersByEmail() {
        assertThat(browse.listUsers(admin.id(), Optional.empty(), 0, 50)).extracting(User::email)
                .extracting(email -> email.value()).containsExactly("admin@example.com", "gestore@example.com",
                        "giulia@example.com");
        assertThat(browse.listUsers(admin.id(), Optional.of(" GIULIA "), 0, 50)).containsExactly(player);
        assertThat(browse.listUsers(admin.id(), Optional.empty(), 1, 2)).containsExactly(player);
        assertThat(browse.getUser(admin.id(), manager.id())).isEqualTo(manager);
    }

    @Test
    void onlyAPlatformAdminReadsTheUsers() {
        assertThatThrownBy(() -> browse.listUsers(manager.id(), Optional.empty(), 0, 50))
                .isInstanceOf(NotPlatformAdminException.class);
        assertThatThrownBy(() -> browse.getUser(player.id(), player.id())).isInstanceOf(NotPlatformAdminException.class);
        assertThatThrownBy(() -> browse.listUsers(new UserId(UUID.randomUUID()), Optional.empty(), 0, 50))
                .isInstanceOf(NotPlatformAdminException.class);
    }

    @Test
    void aPageOutOfRangeIsABadRequestAndAnUnknownUserIsNotFound() {
        assertThatIllegalArgumentException().isThrownBy(() -> browse.listUsers(admin.id(), Optional.empty(), -1, 50));
        assertThatIllegalArgumentException().isThrownBy(() -> browse.listUsers(admin.id(), Optional.empty(), 0, 101));
        assertThatIllegalArgumentException().isThrownBy(() -> browse.listUsers(admin.id(), Optional.empty(), 10_001, 100));
        assertThatThrownBy(() -> browse.getUser(admin.id(), new UserId(UUID.randomUUID())))
                .isInstanceOf(UserNotFoundException.class);
    }

    @Test
    void thePlatformAdminMakesAPlayerTheGameAdmin() {
        User changed = replace.replaceRoles(admin.id(), player.id(), List.of(role(Role.PLAYER), role(Role.GAME_ADMIN)));

        assertThat(changed.roles()).containsExactly(RoleAssignment.of(Role.PLAYER), RoleAssignment.of(Role.GAME_ADMIN));
        assertThat(users.findById(player.id())).contains(changed);
    }

    @Test
    void theOrganizationOfAVenueManagerComesFromCatalog() {
        User changed = replace.replaceRoles(admin.id(), player.id(),
                List.of(role(Role.PLAYER), new RequestedRole(Role.VENUE_MANAGER, BELVEDERE, null)));

        assertThat(changed.roles()).contains(RoleAssignment.venueManager(BELVEDERE, GROUP));
        assertThat(replace.replaceRoles(admin.id(), player.id(),
                List.of(new RequestedRole(Role.VENUE_MANAGER, BELVEDERE, GROUP))).roles())
                .containsExactly(RoleAssignment.venueManager(BELVEDERE, GROUP));
    }

    @Test
    void aVenueThatCatalogDoesNotKnowOrOfAnotherOrganizationIsABadRequest() {
        assertThatIllegalArgumentException().isThrownBy(() -> replace.replaceRoles(admin.id(), player.id(),
                List.of(new RequestedRole(Role.VENUE_MANAGER, UUID.randomUUID(), null))));
        assertThatIllegalArgumentException().isThrownBy(() -> replace.replaceRoles(admin.id(), player.id(),
                List.of(new RequestedRole(Role.VENUE_MANAGER, BELVEDERE, UUID.randomUUID()))));
        assertThatIllegalArgumentException().isThrownBy(() -> replace.replaceRoles(admin.id(), player.id(),
                List.of(new RequestedRole(Role.VENUE_MANAGER, null, null))));
        assertThat(users.findById(player.id())).contains(player);
    }

    @Test
    void rolesThatBreakTheRulesAreABadRequest() {
        assertThatIllegalArgumentException().isThrownBy(() -> replace.replaceRoles(admin.id(), player.id(), List.of()));
        assertThatIllegalArgumentException().isThrownBy(() -> replace.replaceRoles(admin.id(), player.id(),
                List.of(role(Role.PLAYER), role(Role.PLAYER))));
        assertThatIllegalArgumentException().isThrownBy(() -> replace.replaceRoles(admin.id(), player.id(),
                List.of(new RequestedRole(Role.GAME_ADMIN, BELVEDERE, null))));
    }

    @Test
    void anAdminCannotRemoveItsOwnAdminRole() {
        assertThatThrownBy(() -> replace.replaceRoles(admin.id(), admin.id(), List.of(role(Role.PLAYER))))
                .isInstanceOf(OwnAdminRoleException.class);
        assertThat(replace.replaceRoles(admin.id(), admin.id(),
                List.of(role(Role.PLATFORM_ADMIN), role(Role.GAME_ADMIN))).hasRole(Role.GAME_ADMIN)).isTrue();
    }

    @Test
    void onlyAPlatformAdminChangesRolesAndOnlyOfAUserThatExists() {
        assertThatThrownBy(() -> replace.replaceRoles(manager.id(), player.id(), List.of(role(Role.GAME_ADMIN))))
                .isInstanceOf(NotPlatformAdminException.class);
        assertThatThrownBy(() -> replace.replaceRoles(admin.id(), new UserId(UUID.randomUUID()), List.of(role(Role.PLAYER))))
                .isInstanceOf(UserNotFoundException.class);
    }

    @Test
    void whenCatalogDoesNotAnswerNoRoleChanges() {
        venues.goDown();

        assertThatThrownBy(() -> replace.replaceRoles(admin.id(), player.id(),
                List.of(new RequestedRole(Role.VENUE_MANAGER, BELVEDERE, null))))
                .isInstanceOf(CatalogUnavailableException.class);
        assertThat(users.findById(player.id())).contains(player);
    }
}
