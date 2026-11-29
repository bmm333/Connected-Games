package com.connectedgames.tournament.application.port.in;

import java.util.List;
import java.util.Objects;

import com.connectedgames.tournament.domain.registration.Member;

public record NewRegistration(String displayName, List<Member> members) {

    public NewRegistration {
        Objects.requireNonNull(displayName, "displayName");
        members = members == null ? List.of() : List.copyOf(members);
    }
}
