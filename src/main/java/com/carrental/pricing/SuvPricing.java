package com.carrental.pricing;

import com.carrental.enums.RateKey;
import com.carrental.enums.VehicleType;
import com.carrental.repository.RateRepository;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/** $15/day plus $0.50 for every mile (daily mileage x days). */
@Component
public class SuvPricing implements PricingStrategy {
    private final RateRepository rates;

    public SuvPricing(RateRepository rates) {
        this.rates = rates;
    }

    @Override
    public VehicleType vehicleType() {
        return VehicleType.SUV;
    }

    @Override
    public BigDecimal price(int days, int dailyMileage) {
        BigDecimal rental = rates.getRate(VehicleType.SUV, RateKey.DAILY_RATE).multiply(BigDecimal.valueOf(days));
        BigDecimal mileage = rates.getRate(VehicleType.SUV, RateKey.PER_MILE_RATE).multiply(BigDecimal.valueOf((long) dailyMileage * days));
        return rental.add(mileage);
    }
}
