package com.connectedgames.tournament.adapters.in.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.connectedgames.tournament.application.TournamentNotFoundException;
import com.connectedgames.tournament.domain.bracket.UnknownTournamentMatchException;

@RestControllerAdvice
class TournamentExceptionHandler {

    @ExceptionHandler({TournamentNotFoundException.class, UnknownTournamentMatchException.class})
    ProblemDetail notFound(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail badRequest(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }
}
