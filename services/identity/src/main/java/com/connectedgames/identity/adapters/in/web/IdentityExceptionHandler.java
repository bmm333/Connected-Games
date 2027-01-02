package com.connectedgames.identity.adapters.in.web;

import com.connectedgames.identity.application.DeviceNotFoundException;
import com.connectedgames.identity.application.EmailAlreadyRegisteredException;
import com.connectedgames.identity.application.InvalidCredentialsException;
import com.connectedgames.identity.application.InvalidPairingCodeException;
import com.connectedgames.identity.application.InvalidRefreshTokenException;
import com.connectedgames.identity.application.NotPlatformAdminException;
import com.connectedgames.identity.application.NotVenueManagerException;
import com.connectedgames.identity.application.OwnAdminRoleException;
import com.connectedgames.identity.application.UserNotFoundException;
import com.connectedgames.identity.application.port.out.CatalogUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps application exceptions to RFC 9457 problem details, with the status codes of the contract */
@RestControllerAdvice
class IdentityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(IdentityExceptionHandler.class);

    @ExceptionHandler({InvalidCredentialsException.class, InvalidRefreshTokenException.class})
    ProblemDetail unauthorized(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, e.getMessage());
    }

    @ExceptionHandler({EmailAlreadyRegisteredException.class, OwnAdminRoleException.class})
    ProblemDetail conflict(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler({UserNotFoundException.class, DeviceNotFoundException.class})
    ProblemDetail notFound(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(CatalogUnavailableException.class)
    ProblemDetail catalogUnavailable(CatalogUnavailableException e) {
        log.warn("Catalog does not answer", e);
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "The catalog does not answer, try again later");
    }

    @ExceptionHandler(InvalidPairingCodeException.class)
    ProblemDetail pairingCodeNotFound(InvalidPairingCodeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler({NotVenueManagerException.class, NotPlatformAdminException.class})
    ProblemDetail forbidden(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
    }

    /** The domain refused a value (email format, nickname length...) */
    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail badRequest(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    ProblemDetail inconsistentData(IllegalStateException e) {
        log.error("Inconsistent identity data", e);
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Inconsistent identity data");
    }
}
