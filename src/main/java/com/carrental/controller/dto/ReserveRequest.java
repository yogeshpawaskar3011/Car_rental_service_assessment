package com.carrental.controller.dto;

import com.carrental.enums.VehicleType;
import java.time.LocalDate;

/** userId is in the body for this exercise; in production it comes from the caller's JWT. */
public record ReserveRequest(String userId, VehicleType vehicleType, LocalDate fromDate, LocalDate toDate,
                             int dailyMileage) {
}
