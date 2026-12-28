package com.connectedgames.catalog.adapters.in.web;

import com.connectedgames.catalog.application.ConflictException;
import com.connectedgames.catalog.application.ForbiddenException;
import com.connectedgames.catalog.application.InvalidRequestException;
import com.connectedgames.catalog.application.NotFoundException;
import com.connectedgames.catalog.application.port.out.MatchUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps application exceptions to RFC 9457 problem details. */
@RestControllerAdvice
class CatalogExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(CatalogExceptionHandler.class);

    @ExceptionHandler(NotFoundException.class)
    ProblemDetail notFound(NotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(ForbiddenException.class)
    ProblemDetail forbidden(ForbiddenException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
    }

    @ExceptionHandler(InvalidRequestException.class)
    ProblemDetail badRequest(InvalidRequestException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(ConflictException.class)
    ProblemDetail conflict(ConflictException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(MatchUnavailableException.class)
    ProblemDetail matchUnavailable(MatchUnavailableException e) {
        log.warn("Match does not answer", e);
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "The match service does not answer, try again later");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail clash(DataIntegrityViolationException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "The write clashes with the current catalog");
    }

    @ExceptionHandler(IllegalStateException.class)
    ProblemDetail inconsistentData(IllegalStateException e) {
        log.error("Inconsistent catalog data", e);
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Inconsistent catalog data");
    }
}
