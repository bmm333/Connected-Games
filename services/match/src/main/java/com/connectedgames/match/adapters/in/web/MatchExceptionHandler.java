package com.connectedgames.match.adapters.in.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.connectedgames.match.application.HubOfflineException;
import com.connectedgames.match.application.HubStateNotFoundException;
import com.connectedgames.match.application.InvalidRequestException;
import com.connectedgames.match.application.MatchNotFoundException;
import com.connectedgames.match.application.NotAManagerException;
import com.connectedgames.match.application.NotAPlayerException;
import com.connectedgames.match.application.SeatRequestNotFoundException;
import com.connectedgames.match.application.port.out.CommandNotSentException;

@RestControllerAdvice
class MatchExceptionHandler{

    private static final Logger log = LoggerFactory.getLogger(MatchExceptionHandler.class);

    @ExceptionHandler(MatchNotFoundException.class)
    ProblemDetail notFound(MatchNotFoundException e){
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND,e.getMessage());
    }

    @ExceptionHandler(SeatRequestNotFoundException.class)
    ProblemDetail seatRequestNotFound(SeatRequestNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(HubStateNotFoundException.class)
    ProblemDetail hubStateNotFound(HubStateNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(InvalidRequestException.class)
    ProblemDetail badRequest(InvalidRequestException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(NotAPlayerException.class)
    ProblemDetail notAPlayer(NotAPlayerException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
    }

    @ExceptionHandler(NotAManagerException.class)
    ProblemDetail notAManager(NotAManagerException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
    }

    @ExceptionHandler(HubOfflineException.class)
    ProblemDetail hubOffline(HubOfflineException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }

    @ExceptionHandler(CommandNotSentException.class)
    ProblemDetail commandNotSent(CommandNotSentException e) {
        log.warn("Seat command not sent to the hub", e);
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "The hub of the venue cannot be reached now, try again later");
    }
}
