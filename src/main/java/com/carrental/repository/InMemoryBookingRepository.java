package com.carrental.repository;

import com.carrental.enums.VehicleType;
import com.carrental.models.Booking;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Repository;

@Repository
public class InMemoryBookingRepository implements BookingRepository {
    private final Map<String, Booking> bookings = new ConcurrentHashMap<>();

    @Override
    public void save(Booking booking) {
        bookings.put(booking.getId(), booking);
    }

    @Override
    public Optional<Booking> findById(String bookingId) {
        return Optional.ofNullable(bookings.get(bookingId));
    }

    @Override
    public List<Booking> findActiveByVehicleType(VehicleType vehicleType) {
        return bookings.values().stream()
            .filter(b -> b.isActive() && b.getVehicleType() == vehicleType)
            .toList();
    }
}
