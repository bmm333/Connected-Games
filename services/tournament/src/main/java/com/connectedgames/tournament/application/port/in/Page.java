package com.connectedgames.tournament.application.port.in;

import java.util.List;

public record Page(int limit, int offset) {

    public Page {
        if (limit < 1) {
            throw new IllegalArgumentException("limit starts from 1");
        }
        if (offset < 0) {
            throw new IllegalArgumentException("offset starts from 0");
        }
    }

    public <T> List<T> slice(List<T> items) {
        if (offset >= items.size()) {
            return List.of();
        }
        int end = (int) Math.min((long) items.size(), (long) offset + limit);
        return List.copyOf(items.subList(offset, end));
    }
}
