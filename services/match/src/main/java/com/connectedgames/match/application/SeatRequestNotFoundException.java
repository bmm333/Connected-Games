package com.connectedgames.match.application;

public class SeatRequestNotFoundException extends RuntimeException {

    public SeatRequestNotFoundException() {
        super("Seat request not found");
    }
}
