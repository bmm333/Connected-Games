package com.connectedgames.match.infrastructure;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;
import java.util.UUID;

import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import com.connectedgames.match.adapters.out.persistence.PostgresMatchChangeNotifier;
import com.connectedgames.match.application.port.out.LiveScreens;
import com.connectedgames.match.domain.MatchId;
import com.connectedgames.match.domain.TableId;

@Component
class MatchChangeListener implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(MatchChangeListener.class);
    private static final int WAIT_MS = 10_000;
    private static final int CHECK_SECONDS = 5;
    private static final long RETRY_MS = 1_000;

    private final JdbcConnectionDetails database;
    private final LiveScreens screens;
    private volatile Thread thread;
    private volatile Connection connection;

    MatchChangeListener(JdbcConnectionDetails database, LiveScreens screens) {
        this.database = database;
        this.screens = screens;
    }

    @Override
    public void start() {
        Thread listening = Thread.ofPlatform().name("match-changes").daemon().unstarted(this::run);
        thread = listening;
        listening.start();
    }

    @Override
    public void stop() {
        Thread listening = thread;
        thread = null;
        listening.interrupt();
        Connection open = connection;
        if (open != null) {
            try {
                open.abort(Runnable::run);
            } catch (SQLException e) {
                log.debug("Connection of the changes already closed", e);
            }
        }
    }

    @Override
    public boolean isRunning() {
        return thread != null;
    }

    private boolean stillListening() {
        return thread == Thread.currentThread();
    }

    private void run() {
        while (stillListening()) {
            try (Connection opened = open()) {
                connection = opened;
                listen(opened);
            } catch (SQLException e) {
                if (stillListening()) {
                    log.warn("Match changes are not arriving, trying again: {}", e.getMessage());
                    pause();
                }
            }
        }
    }

    private Connection open() throws SQLException {
        Properties properties = new Properties();
        properties.setProperty("user", database.getUsername());
        properties.setProperty("password", database.getPassword());
        properties.setProperty("ApplicationName", "match-changes");
        return DriverManager.getConnection(database.getJdbcUrl(), properties);
    }

    private void listen(Connection opened) throws SQLException {
        try (Statement statement = opened.createStatement()) {
            statement.execute("LISTEN " + PostgresMatchChangeNotifier.CHANNEL);
        }
        screens.refresh();
        PGConnection postgres = opened.unwrap(PGConnection.class);
        while (stillListening()) {
            PGNotification[] changes = postgres.getNotifications(WAIT_MS);
            if (changes != null && changes.length > 0) {
                for (PGNotification change : changes) {
                    show(change.getParameter());
                }
            } else if (!opened.isValid(CHECK_SECONDS)) {
                throw new SQLException("the connection is lost");
            }
        }
    }

    private void show(String change) {
        try {
            String[] ids = change.split(" ");
            screens.show(new TableId(UUID.fromString(ids[0])), new MatchId(UUID.fromString(ids[1])));
        } catch (RuntimeException e) {
            log.warn("Match change not readable: {}", change);
        }
    }

    private void pause() {
        try {
            Thread.sleep(RETRY_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
