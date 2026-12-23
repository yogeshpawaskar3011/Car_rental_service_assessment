package com.carrental.controller.dto;

import com.carrental.enums.BookingStatus;
import com.carrental.enums.VehicleType;
import com.carrental.models.Booking;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * What the API returns for a booking. Kept separate from the Booking model so the model can change
 * (new internal fields, renamed fields) without breaking clients.
 */
public record BookingResponse(String bookingId, String userId, VehicleType vehicleType, LocalDate fromDate,
                              LocalDate toDate, int dailyMileage, BigDecimal totalAmount, BookingStatus status,
                              Instant createdAt, Instant updatedAt) {

    public static BookingResponse from(Booking booking) {
        return new BookingResponse(booking.getId(), booking.getUserId(), booking.getVehicleType(),
            booking.getFromDate(), booking.getToDate(), booking.getDailyMileage(), booking.getTotalAmount(),
            booking.getStatus(), booking.getCreatedAt(), booking.getUpdatedAt());
    }
}
