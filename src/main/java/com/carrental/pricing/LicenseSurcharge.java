package com.carrental.pricing;

import com.carrental.enums.RateKey;
import com.carrental.enums.VehicleType;
import com.carrental.models.User;
import com.carrental.repository.RateRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.stereotype.Component;

/**
 * Drivers licensed for less than N years (on the pick-up date) pay X% of the total booking amount extra.
 * N and X come from the rates table (3 and 10 today), so changing them is a data update.
 * Applies to every vehicle type, so it lives here once and not in each strategy.
 */
@Component
public class LicenseSurcharge {
    private final RateRepository rates;

    public LicenseSurcharge(RateRepository rates) {
        this.rates = rates;
    }

    public BigDecimal apply(BigDecimal amount, VehicleType vehicleType, User driver, LocalDate pickUpDate) {
        int minYearsLicensed = rates.getRate(vehicleType, RateKey.SURCHARGE_MIN_YEARS_LICENSED).intValue();
        if (driver.yearsLicensedOn(pickUpDate) >= minYearsLicensed) {
            return amount;
        }
        BigDecimal percent = rates.getRate(vehicleType, RateKey.SURCHARGE_PERCENT);
        return amount.add(amount.multiply(percent).divide(BigDecimal.valueOf(100)));
    }
}
