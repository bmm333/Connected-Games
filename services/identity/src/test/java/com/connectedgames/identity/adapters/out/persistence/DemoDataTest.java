package com.connectedgames.identity.adapters.out.persistence;

import com.connectedgames.identity.TestcontainersConfiguration;
import com.connectedgames.identity.domain.user.Email;
import com.connectedgames.identity.domain.user.Role;
import com.connectedgames.identity.domain.user.RoleAssignment;
import com.connectedgames.identity.domain.user.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The demo users of the local profile load and map to the domain. */
@DataJpaTest
@ActiveProfiles("local")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, UserPersistenceAdapter.class})
class DemoDataTest {

    private static final UUID BAR_BELVEDERE = UUID.fromString("b0000000-0000-4000-8000-000000000001");
    private static final UUID SECOND_BAR = UUID.fromString("b0000000-0000-4000-8000-000000000003");
    private static final UUID GRUPPO_BELVEDERE = UUID.fromString("a0000000-0000-4000-8000-000000000001");

    @Autowired UserPersistenceAdapter users;
    @Autowired TestEntityManager em;
    @Autowired DataSource dataSource;

    @Test
    void theManagerOfBarBelvedereManagesBothBarsOfTheGroupAndIsAlsoAPlayer() {
        User manager = users.findByEmail(new Email("gestore@belvedere.example")).orElseThrow();

        assertThat(manager.roles()).containsExactly(RoleAssignment.of(Role.PLAYER),
                RoleAssignment.venueManager(BAR_BELVEDERE, GRUPPO_BELVEDERE),
                RoleAssignment.venueManager(SECOND_BAR, GRUPPO_BELVEDERE));
    }

    @Test
    void theManagerOfTheSecondBarManagesOnlyThatBar() {
        User manager = users.findByEmail(new Email("gestore@trastevere.example")).orElseThrow();

        assertThat(manager.roles()).containsExactly(RoleAssignment.of(Role.PLAYER),
                RoleAssignment.venueManager(SECOND_BAR, GRUPPO_BELVEDERE));
    }

    @Test
    void aDemoUserRemovedDoesNotComeBackWhenTheScriptRunsAgain() throws SQLException {
        Connection connection = DataSourceUtils.getConnection(dataSource);
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET search_path TO identity");
            statement.execute("DELETE FROM user_role WHERE user_id = 'e0000000-0000-4000-8000-000000000005'");
            statement.execute("DELETE FROM user_account WHERE id = 'e0000000-0000-4000-8000-000000000005'");
        }
        em.clear();

        ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/demo/R__demo_data.sql"));
        em.clear();

        assertThat(users.findByEmail(new Email("gestore@trastevere.example"))).isEmpty();
    }

    @Test
    void aRoleTheAdminRemovedDoesNotComeBackWhenTheScriptRunsAgain() throws SQLException {
        User manager = users.findByEmail(new Email("gestore@belvedere.example")).orElseThrow();
        users.save(manager.withRoles(List.of(RoleAssignment.of(Role.PLAYER))));
        em.flush();
        em.clear();

        Connection connection = DataSourceUtils.getConnection(dataSource);
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET search_path TO identity");
        }
        ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/demo/R__demo_data.sql"));
        em.clear();

        assertThat(users.findByEmail(new Email("gestore@belvedere.example")).orElseThrow().roles())
                .containsExactly(RoleAssignment.of(Role.PLAYER));
    }

    @Test
    void thereIsAGameAdmin() {
        assertThat(users.findByEmail(new Email("giochi@connectedgames.example")).orElseThrow().roles())
                .containsExactly(RoleAssignment.of(Role.GAME_ADMIN));
    }

    @Test
    void thereAreAPlayerAndAnAdmin() {
        assertThat(users.findByEmail(new Email("giulia@example.com")).orElseThrow().hasRole(Role.PLAYER)).isTrue();
        assertThat(users.findByEmail(new Email("admin@connectedgames.example")).orElseThrow()
                .hasRole(Role.PLATFORM_ADMIN)).isTrue();
    }
}
