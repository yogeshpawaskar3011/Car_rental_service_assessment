package com.carrental.controller;

import com.carrental.exceptions.CarRentalException;
import com.carrental.exceptions.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * The one place where errors become HTTP responses. Every error has the same shape: HTTP status from the error
 * code, plus "code" (stable, for client logic) and "detail" (human-readable).
 * Logging: 4xx = the client's mistake -> WARN, one line, no stack trace; 5xx = ours -> ERROR with the stack trace.
 */
@RestControllerAdvice
public class RestExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(RestExceptionHandler.class);

    // Before: every CarRentalException became a 409 Conflict without a code
    @ExceptionHandler(CarRentalException.class)
    public ProblemDetail rentalFailed(CarRentalException error, HttpServletRequest request) {
        if (error.getCode().httpStatus() >= 500) {
            log.error("{} {} failed: {}", request.getMethod(), request.getRequestURI(), error.getCode(), error);
        } else {
            log.warn("{} {} refused: {} {}", request.getMethod(), request.getRequestURI(), error.getCode(), error.getMessage());
        }
        return problem(error.getCode(), error.getMessage());
    }

    // malformed requests caught by Spring before our code runs: missing header / parameter, bad enum or date in the URL
    @ExceptionHandler({MissingRequestHeaderException.class, MissingServletRequestParameterException.class,
                       MethodArgumentTypeMismatchException.class})
    public ProblemDetail badRequest(Exception error, HttpServletRequest request) {
        log.warn("{} {} refused: {} {}", request.getMethod(), request.getRequestURI(), ErrorCode.INVALID_REQUEST, error.getMessage());
        return problem(ErrorCode.INVALID_REQUEST, error.getMessage());
    }

    // body missing, not JSON, wrong field type, unknown vehicle type: a plain message instead of Jackson internals
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail unreadableBody(HttpMessageNotReadableException error, HttpServletRequest request) {
        log.warn("{} {} refused: unreadable body: {}", request.getMethod(), request.getRequestURI(), error.getMessage());
        return problem(ErrorCode.INVALID_REQUEST,
            "Request body is missing or malformed (check JSON syntax, field types, dates as yyyy-MM-dd and vehicleType)");
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ProblemDetail unknownEndpoint(NoResourceFoundException error, HttpServletRequest request) {
        log.warn("{} {} refused: unknown endpoint", request.getMethod(), request.getRequestURI());
        return problem(ErrorCode.ENDPOINT_NOT_FOUND, "No endpoint " + request.getMethod() + " " + request.getRequestURI());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ProblemDetail wrongMethod(HttpRequestMethodNotSupportedException error, HttpServletRequest request) {
        log.warn("{} {} refused: method not allowed", request.getMethod(), request.getRequestURI());
        return problem(ErrorCode.METHOD_NOT_ALLOWED, error.getMessage());
    }

    /**
     * Last resort. Spring's own errors (e.g. unsupported media type) keep their 4xx status; anything else is a bug:
     * full details in the log, a generic message to the client (no stack traces or internals leaked).
     */
    @ExceptionHandler(Exception.class)
    public ProblemDetail unexpected(Exception error, HttpServletRequest request) {
        if (error instanceof ErrorResponse springError && springError.getStatusCode().is4xxClientError()) {
            log.warn("{} {} refused: {}", request.getMethod(), request.getRequestURI(), error.getMessage());
            ProblemDetail problem = springError.getBody();
            problem.setProperty("code", ErrorCode.INVALID_REQUEST.name());
            return problem;
        }
        log.error("{} {} failed unexpectedly", request.getMethod(), request.getRequestURI(), error);
        return problem(ErrorCode.INTERNAL_ERROR, "Something went wrong on our side. Please try again later.");
    }

    private static ProblemDetail problem(ErrorCode code, String message) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.valueOf(code.httpStatus()), message);
        problem.setProperty("code", code.name());
        return problem;
    }
}
