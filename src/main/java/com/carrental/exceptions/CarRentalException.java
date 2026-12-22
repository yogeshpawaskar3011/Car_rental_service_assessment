package com.carrental.exceptions;

public class CarRentalException extends RuntimeException {
    private final ErrorCode code;

    public CarRentalException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode getCode() {
        return code;
    }
}
