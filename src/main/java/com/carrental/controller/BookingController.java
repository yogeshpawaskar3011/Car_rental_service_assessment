package com.carrental.controller;

import com.carrental.controller.dto.BookingResponse;
import com.carrental.controller.dto.ModifyRequest;
import com.carrental.controller.dto.RentalOptionResponse;
import com.carrental.controller.dto.ReserveRequest;
import com.carrental.service.CarRentalService;
import java.time.LocalDate;
import java.util.List;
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
    private final CarRentalService service;

    public BookingController(CarRentalService service) {
        this.service = service;
    }

    // Before: request records were nested here and the Booking model was returned directly
    // public record ReserveRequest(...) {}   public record ModifyRequest(...) {}

    // Before: @GetMapping("/options")
    @GetMapping("/rental-options")
    public List<RentalOptionResponse> rentalOptions(@RequestParam String userId, @RequestParam LocalDate fromDate,
                                                    @RequestParam LocalDate toDate,
                                                    @RequestParam(defaultValue = "0") int dailyMileage) {
        return service.getOptions(userId, fromDate, toDate, dailyMileage).stream()
            .map(RentalOptionResponse::from)
            .toList();
    }

    @PostMapping("/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    public BookingResponse reserve(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                   @RequestBody ReserveRequest request) {
        return BookingResponse.from(service.reserve(idempotencyKey, request.userId(), request.vehicleType(),
            request.fromDate(), request.toDate(), request.dailyMileage()));
    }

    @GetMapping("/bookings/{bookingId}")
    public BookingResponse get(@PathVariable String bookingId) {
        return BookingResponse.from(service.getBooking(bookingId));
    }

    @PutMapping("/bookings/{bookingId}")
    public BookingResponse modify(@PathVariable String bookingId, @RequestBody ModifyRequest request) {
        return BookingResponse.from(service.modify(bookingId, request.vehicleType(), request.fromDate(),
            request.toDate(), request.dailyMileage()));
    }

    // Before: @PostMapping("/bookings/{bookingId}/cancel")  (an action in the URL)
    @DeleteMapping("/bookings/{bookingId}")
    public BookingResponse cancel(@PathVariable String bookingId) {
        return BookingResponse.from(service.cancel(bookingId));
    }
}
