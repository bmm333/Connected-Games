package com.connectedgames.match.domain.hub;

import java.util.List;
import java.util.Objects;

import com.connectedgames.match.domain.TableId;

public record HubStatus(String version, List<TableId> tables, long pendingEvents, boolean localBroker) {

    public static final int MAX_VERSION_LENGTH = 64;
    public static final int MAX_TABLES = 64;

    public HubStatus {
        if (version == null) {
            throw new IllegalArgumentException("version is mandatory");
        }
        int length = version.codePointCount(0, version.length());
        if (length < 1 || length > MAX_VERSION_LENGTH) {
            throw new IllegalArgumentException("version must have 1 to " + MAX_VERSION_LENGTH + " characters");
        }
        if (tables == null || tables.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("tables is a list of table ids");
        }
        tables = List.copyOf(tables);
        if (tables.size() > MAX_TABLES) {
            throw new IllegalArgumentException("A hub has at most " + MAX_TABLES + " tables");
        }
        if (pendingEvents < 0) {
            throw new IllegalArgumentException("pendingEvents cannot be negative");
        }
    }
}
