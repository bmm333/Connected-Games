package com.connectedgames.gateway;

import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;

@RestControllerAdvice
class ProxyExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ProxyExceptionHandler.class);

    @ExceptionHandler(ResourceAccessException.class)
    ProblemDetail serviceFailed(ResourceAccessException failure) {
        log.warn("A service did not answer: {}", failure.getMessage());
        Throwable cause = failure.getCause();
        if (cause instanceof ConnectException || cause instanceof HttpConnectTimeoutException) {
            return problem(HttpStatus.SERVICE_UNAVAILABLE, "The service is not available, try again later");
        }
        if (cause instanceof HttpTimeoutException) {
            return problem(HttpStatus.GATEWAY_TIMEOUT, "The service did not answer in time");
        }
        return problem(HttpStatus.BAD_GATEWAY, "The service did not give a valid answer");
    }

    private static ProblemDetail problem(HttpStatus status, String detail) {
        return ProblemDetail.forStatusAndDetail(status, detail);
    }
}
