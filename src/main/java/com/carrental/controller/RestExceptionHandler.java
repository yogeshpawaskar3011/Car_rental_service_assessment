package com.carrental.controller;

import com.carrental.exceptions.CarRentalException;
import com.carrental.exceptions.ErrorCode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Every error has the same shape: HTTP status from the error code, plus "code" (stable, for client logic)
 * and "detail" (human-readable). 4xx = the client's request is wrong, 5xx = our problem.
 */
@RestControllerAdvice
public class RestExceptionHandler {

    // Before: every CarRentalException became a 409 Conflict without a code
    @ExceptionHandler(CarRentalException.class)
    public ProblemDetail rentalFailed(CarRentalException error) {
        return problem(error.getCode(), error.getMessage());
    }

    // malformed requests caught by Spring before our code runs: missing header / parameter, bad JSON, bad enum or date
    @ExceptionHandler({MissingRequestHeaderException.class, MissingServletRequestParameterException.class,
                       HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ProblemDetail badRequest(Exception error) {
        return problem(ErrorCode.INVALID_REQUEST, error.getMessage());
    }

    private static ProblemDetail problem(ErrorCode code, String message) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
            HttpStatus.valueOf(code.httpStatus()), message);
        problem.setProperty("code", code.name());
        return problem;
    }
}
