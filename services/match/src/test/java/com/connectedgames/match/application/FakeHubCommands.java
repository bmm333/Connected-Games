package com.connectedgames.match.application;

import java.util.ArrayList;
import java.util.List;

import com.connectedgames.match.application.port.out.CommandNotSentException;
import com.connectedgames.match.application.port.out.HubCommands;
import com.connectedgames.match.application.port.out.SeatCommand;

class FakeHubCommands implements HubCommands {

    final List<SeatCommand> sent = new ArrayList<>();
    final List<Boolean> requestSavedWhenSent = new ArrayList<>();
    private final InMemorySeatRequestRepository requests;
    boolean broken;

    FakeHubCommands(InMemorySeatRequestRepository requests) {
        this.requests = requests;
    }

    @Override
    public void send(SeatCommand command) {
        if (broken) {
            throw new CommandNotSentException("broker down", null);
        }
        requestSavedWhenSent.add(requests.findById(command.commandId()).isPresent());
        sent.add(command);
    }
}
