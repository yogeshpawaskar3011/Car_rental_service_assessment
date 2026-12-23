package com.carrental.controller;

import com.carrental.controller.dto.BookingResponse;
import com.carrental.controller.dto.ModifyRequest;
import com.carrental.controller.dto.RentalOptionResponse;
import com.carrental.controller.dto.ReserveRequest;
import com.carrental.exceptions.CarRentalException;
import com.carrental.exceptions.ErrorCode;
import com.carrental.service.CarRentalService;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Thin REST layer: request DTO -> service call -> response DTO. Errors are mapped in RestExceptionHandler.
 *
 *   GET    /api/carrental/v1/rental-options      priced options for dates and mileage, cheapest first
 *   POST   /api/carrental/v1/bookings            reserve (Idempotency-Key header)
 *   GET    /api/carrental/v1/bookings/{id}       booking details
 *   PUT    /api/carrental/v1/bookings/{id}       modify (replaces type, dates, mileage)
 *   DELETE /api/carrental/v1/bookings/{id}       cancel (kept with status CANCELLED; safe to repeat)
 */
@RestController
@RequestMapping("/api/carrental/v1")   // version in the path: a breaking change ships as /v2, old clients keep /v1
public class BookingController {
    // INFO: one line when a request arrives (what was asked) and one when it completes (what came back).
    // Business details are logged by CarRentalService, failures by RestExceptionHandler.
    private static final Logger log = LoggerFactory.getLogger(BookingController.class);

    private final CarRentalService service;

    public BookingController(CarRentalService service) {
        this.service = service;
    }

    // public record ReserveRequest(...) {}   public record ModifyRequest(...) {}

    @GetMapping("/rental-options")
    public List<RentalOptionResponse> rentalOptions(@RequestParam String userId, @RequestParam LocalDate fromDate,
                                                    @RequestParam LocalDate toDate,
                                                    @RequestParam int dailyMileage) {
        log.info("GET rental-options: user {}, {} to {}, {} miles/day", userId, fromDate, toDate, dailyMileage);
        List<RentalOptionResponse> options = service.getOptions(userId, fromDate, toDate, dailyMileage).stream()
            .map(RentalOptionResponse::from)
            .toList();
        log.info("GET rental-options: returned {} option(s){}", options.size(),
            options.isEmpty() ? "" : ", cheapest " + options.getFirst().vehicleType() + " " + options.getFirst().totalAmount());
        return options;
    }

    @PostMapping("/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    public BookingResponse reserve(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                   @RequestBody ReserveRequest request) {
        log.info("POST bookings: key {}, user {}, {} {} to {}, {} miles/day", idempotencyKey, request.userId(),
            request.vehicleType(), request.fromDate(), request.toDate(), request.dailyMileage());
        BookingResponse booking = BookingResponse.from(service.reserve(idempotencyKey, request.userId(),
            request.vehicleType(), request.fromDate(), request.toDate(), requireMileage(request.dailyMileage())));
        log.info("POST bookings: {} {} amount {}", booking.bookingId(), booking.status(), booking.totalAmount());
        return booking;
    }

    // GET /api/carrental/v1/bookings  or  /bookings?userId=ravi   (newest first)
    @GetMapping("/bookings")
    public List<BookingResponse> list(@RequestParam(required = false) String userId) {
        List<BookingResponse> result = service.getBookings(userId).stream().map(BookingResponse::from).toList();
        log.debug("GET bookings{}: {} booking(s)", userId == null ? "" : "?userId=" + userId, result.size());   // debug: the UI polls it
        return result;
    }

    @GetMapping("/bookings/{bookingId}")
    public BookingResponse get(@PathVariable String bookingId) {
        log.info("GET bookings/{}", bookingId);
        BookingResponse booking = BookingResponse.from(service.getBooking(bookingId));
        log.info("GET bookings/{}: {} {} to {}, {}", bookingId, booking.vehicleType(), booking.fromDate(), booking.toDate(),
            booking.status());
        return booking;
    }

    @PutMapping("/bookings/{bookingId}")
    public BookingResponse modify(@PathVariable String bookingId, @RequestBody ModifyRequest request) {
        log.info("PUT bookings/{}: {} {} to {}, {} miles/day", bookingId, request.vehicleType(), request.fromDate(),
            request.toDate(), request.dailyMileage());
        BookingResponse booking = BookingResponse.from(service.modify(bookingId, request.vehicleType(),
            request.fromDate(), request.toDate(), requireMileage(request.dailyMileage())));
        log.info("PUT bookings/{}: amount {}, {}", bookingId, booking.totalAmount(), booking.status());
        return booking;
    }

    @DeleteMapping("/bookings/{bookingId}")
    public BookingResponse cancel(@PathVariable String bookingId) {
        log.info("DELETE bookings/{}", bookingId);
        BookingResponse booking = BookingResponse.from(service.cancel(bookingId));
        log.info("DELETE bookings/{}: {}", bookingId, booking.status());
        return booking;
    }

    /** Mileage drives the SUV price, so it must be sent (0 is valid; missing is not). */
    private static int requireMileage(Integer dailyMileage) {
        if (dailyMileage == null) {
            throw new CarRentalException(ErrorCode.INVALID_REQUEST, "dailyMileage is required");
        }
        return dailyMileage;
    }
}
