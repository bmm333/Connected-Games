package com.connectedgames.tournament.application;

public class TournamentNotFoundException extends RuntimeException {

    public TournamentNotFoundException() {
        super("Tournament not found");
    }
}
