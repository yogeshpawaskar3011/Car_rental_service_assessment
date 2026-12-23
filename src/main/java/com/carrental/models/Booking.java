package com.carrental.models;

import com.carrental.enums.BookingStatus;
import com.carrental.enums.VehicleType;
import com.carrental.exceptions.CarRentalException;
import com.carrental.exceptions.ErrorCode;
import com.fasterxml.jackson.annotation.JsonIgnore;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A reservation of a vehicle type (not a specific car) from fromDate to toDate. Daily mileage is kept so a
 * modification can be re-priced, and the amount is kept so the customer pays what they were quoted, even if
 * rates change.
 */
public class Booking extends BaseModel {
    private final String id;
    private final String userId;
    private VehicleType vehicleType;
    private LocalDate fromDate;     // pick-up date
    private LocalDate toDate;       // return date (not charged)
    private int dailyMileage;
    private BigDecimal totalAmount;
    private BookingStatus status = BookingStatus.RESERVED;

    public Booking(String id, String userId, VehicleType vehicleType, LocalDate fromDate, LocalDate toDate,
                   int dailyMileage, BigDecimal totalAmount) {
        this.id = id;
        this.userId = userId;
        this.vehicleType = vehicleType;
        this.fromDate = fromDate;
        this.toDate = toDate;
        this.dailyMileage = dailyMileage;
        this.totalAmount = totalAmount;
    }

    // synchronized: modify and cancel can arrive at the same time for the same booking
    public synchronized void modify(VehicleType vehicleType, LocalDate fromDate, LocalDate toDate, int dailyMileage,
                                    BigDecimal totalAmount) {
        requireReserved();
        this.vehicleType = vehicleType;
        this.fromDate = fromDate;
        this.toDate = toDate;
        this.dailyMileage = dailyMileage;
        this.totalAmount = totalAmount;
        touch();
    }

    /** Half-open ranges [fromDate, toDate): a car returned on the 6th can be picked up again on the 6th. */
    public synchronized boolean overlaps(LocalDate from, LocalDate to) {
        return fromDate.isBefore(to) && from.isBefore(toDate);
    }

    /** Cancelling twice is fine (a retried request): the second call changes nothing, not even updatedAt. */
    public synchronized void cancel() {
        if (status != BookingStatus.CANCELLED) {
            status = BookingStatus.CANCELLED;
            touch();
        }
    }

    @JsonIgnore   // derived from status; keep it out of the API response
    public synchronized boolean isActive() {
        return status == BookingStatus.RESERVED;
    }

    private void requireReserved() {
        if (status != BookingStatus.RESERVED) {
            throw new CarRentalException(ErrorCode.BOOKING_CANCELLED, "Booking " + id + " is " + status);
        }
    }

    public String getId() { return id; }
    public String getUserId() { return userId; }
    public synchronized VehicleType getVehicleType() { return vehicleType; }
    public synchronized LocalDate getFromDate() { return fromDate; }
    public synchronized LocalDate getToDate() { return toDate; }
    public synchronized int getDailyMileage() { return dailyMileage; }
    public synchronized BigDecimal getTotalAmount() { return totalAmount; }
    public synchronized BookingStatus getStatus() { return status; }

    @Override
    public synchronized String toString() {
        return id + " " + vehicleType + " " + fromDate + " to " + toDate
            + " $" + totalAmount + " " + status;
    }
}
