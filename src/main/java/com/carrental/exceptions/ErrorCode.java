package com.carrental.exceptions;

/**
 * Stable, machine-readable error codes: clients branch on the code, the message is for humans and may change.
 * The HTTP status lives with the code so it is decided in one place.
 */
public enum ErrorCode {
    INVALID_REQUEST(400),          // missing field, bad dates, negative mileage, missing idempotency key, bad JSON
    LICENSE_NOT_VALID(400),        // licence not valid for the whole rental (issued after pick-up or expires before return)
    USER_NOT_FOUND(404),
    BOOKING_NOT_FOUND(404),
    ENDPOINT_NOT_FOUND(404),       // unknown URL
    METHOD_NOT_ALLOWED(405),       // e.g. PATCH on /bookings/{id}
    VEHICLE_UNAVAILABLE(409),      // every car of the type is booked for those dates
    BOOKING_CANCELLED(409),        // can't modify a cancelled booking
    BOOKING_ALREADY_STARTED(409),  // can't modify or cancel once the pick-up date has arrived
    IDEMPOTENCY_KEY_REUSED(422),   // same Idempotency-Key sent with a different request body
    PRICING_NOT_CONFIGURED(500),   // a rate is missing: our problem, not the client's
    INTERNAL_ERROR(500);           // anything unexpected (a bug); details go to the log, not to the client

    private final int httpStatus;

    ErrorCode(int httpStatus) {
        this.httpStatus = httpStatus;
    }

    public int httpStatus() {
        return httpStatus;
    }
}
