package com.carrental.exceptions;

public class CarRentalException extends RuntimeException {
    private final ErrorCode code;

    // Before: public CarRentalException(String message) { super(message); }  (no code, every error became a 409)
    public CarRentalException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode getCode() {
        return code;
    }
}
