package com.carrental.pricing;

import com.carrental.enums.RateKey;
import com.carrental.enums.VehicleType;
import com.carrental.repository.RateRepository;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/** $30/day. */
@Component
public class PickupTruckPricing implements PricingStrategy {
    private final RateRepository rates;

    public PickupTruckPricing(RateRepository rates) {
        this.rates = rates;
    }

    @Override
    public VehicleType vehicleType() {
        return VehicleType.PICKUP_TRUCK;
    }

    @Override
    public BigDecimal price(int days, int dailyMileage) {
        return rates.getRate(VehicleType.PICKUP_TRUCK, RateKey.DAILY_RATE).multiply(BigDecimal.valueOf(days));
    }
}
