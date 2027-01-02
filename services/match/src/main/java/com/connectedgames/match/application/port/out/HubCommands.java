package com.connectedgames.match.application.port.out;

public interface HubCommands {

    void send(SeatCommand command);
}
