package com.carrental.repository;

import com.carrental.enums.VehicleType;
import com.carrental.models.Booking;
import java.util.List;
import java.util.Optional;

public interface BookingRepository {
    void save(Booking booking);

    Optional<Booking> findById(String bookingId);

    List<Booking> findActiveByVehicleType(VehicleType vehicleType);

    /** All bookings, newest first. */
    List<Booking> findAll();
}
