package com.carrental.pricing;

import com.carrental.enums.RateKey;
import com.carrental.enums.VehicleType;
import com.carrental.repository.RateRepository;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/** $20/day, or $15/day for the whole booking when it is 10 days or longer. */
@Component
public class SedanPricing implements PricingStrategy {
    private final RateRepository rates;

    public SedanPricing(RateRepository rates) {
        this.rates = rates;
    }

    @Override
    public VehicleType vehicleType() {
        return VehicleType.SEDAN;
    }

    @Override
    public BigDecimal price(int days, int dailyMileage) {
        int longRentalMinDays = rates.getRate(VehicleType.SEDAN, RateKey.LONG_RENTAL_MIN_DAYS).intValue();
        RateKey dailyRate = days >= longRentalMinDays ? RateKey.LONG_RENTAL_DAILY_RATE : RateKey.DAILY_RATE;
        return rates.getRate(VehicleType.SEDAN, dailyRate).multiply(BigDecimal.valueOf(days));
    }
}
