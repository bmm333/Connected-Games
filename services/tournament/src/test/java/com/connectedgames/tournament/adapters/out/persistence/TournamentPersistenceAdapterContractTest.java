package com.connectedgames.tournament.adapters.out.persistence;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.connectedgames.tournament.TestcontainersConfiguration;
import com.connectedgames.tournament.application.TournamentRepositoryContract;
import com.connectedgames.tournament.application.port.out.TournamentRepository;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, TournamentPersistenceAdapter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TournamentPersistenceAdapterContractTest extends TournamentRepositoryContract {

    @Autowired
    private TournamentPersistenceAdapter adapter;
    @Autowired
    private JdbcTemplate jdbc;

    @Override
    public TournamentRepository newRepository() {
        jdbc.execute("truncate table tournament.tournament cascade");
        return adapter;
    }
}
