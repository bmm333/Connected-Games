package com.connectedgames.tournament.application.port.in;

import com.connectedgames.tournament.domain.RegistrationId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.registration.Registration;

public interface ManageRegistrationsUseCase {

    Registration register(Caller caller, TournamentId id, NewRegistration request);

    Created<Registration> register(Caller caller, TournamentId id, NewRegistration request,
                                   Idempotency idempotency);

    Registration seed(Caller caller, TournamentId id, RegistrationId registrationId, Integer seed);

    void withdraw(Caller caller, TournamentId id, RegistrationId registrationId);
}
