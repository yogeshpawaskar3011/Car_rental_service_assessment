package com.carrental.pricing;

import com.carrental.enums.VehicleType;
import java.math.BigDecimal;

/**
 * Price of a rental for one vehicle type, before driver surcharges.
 * Each type has its own rule; adding a vehicle type means adding one class.
 */
public interface PricingStrategy {

    VehicleType vehicleType();

    // Before: BigDecimal price(Trip trip);
    BigDecimal price(int days, int dailyMileage);
}
