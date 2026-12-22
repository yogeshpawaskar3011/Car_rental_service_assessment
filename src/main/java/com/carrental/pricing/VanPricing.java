package com.carrental.pricing;

import com.carrental.enums.RateKey;
import com.carrental.enums.VehicleType;
import com.carrental.repository.RateRepository;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/** $22/day plus a cleaning fee of 10% of that amount. */
@Component
public class VanPricing implements PricingStrategy {
    private final RateRepository rates;

    public VanPricing(RateRepository rates) {
        this.rates = rates;
    }

    @Override
    public VehicleType vehicleType() {
        return VehicleType.VAN;
    }

    @Override
    public BigDecimal price(int days, int dailyMileage) {
        BigDecimal rental = rates.getRate(VehicleType.VAN, RateKey.DAILY_RATE).multiply(BigDecimal.valueOf(days));
        BigDecimal cleaningFeePercent = rates.getRate(VehicleType.VAN, RateKey.CLEANING_FEE_PERCENT);
        BigDecimal cleaningFee = rental.multiply(cleaningFeePercent).divide(BigDecimal.valueOf(100));
        return rental.add(cleaningFee);
    }
}
