package com.carrental.models;

import com.carrental.enums.VehicleType;
import java.math.BigDecimal;

/** One line of "Get options": a vehicle type that is available and what it would cost. */
public record RentalOption(VehicleType vehicleType, BigDecimal totalAmount) {
}
