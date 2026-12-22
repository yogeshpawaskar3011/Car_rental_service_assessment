package com.carrental.pricing;

import com.carrental.enums.VehicleType;
import com.carrental.exceptions.CarRentalException;
import com.carrental.exceptions.ErrorCode;
import com.carrental.models.User;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Total booking amount = vehicle type's price (its strategy, including any cleaning fee)
 *                        + licence surcharge on that total, rounded to cents.
 * Rental days = return date - pick-up date (1 Mar -> 3 Mar = 2 days; the return date isn't charged).
 */
@Component
public class PriceCalculator {
    private final Map<VehicleType, PricingStrategy> strategies = new EnumMap<>(VehicleType.class);
    private final LicenseSurcharge licenseSurcharge;

    public PriceCalculator(List<PricingStrategy> strategies, LicenseSurcharge licenseSurcharge) {
        strategies.forEach(strategy -> this.strategies.put(strategy.vehicleType(), strategy));
        this.licenseSurcharge = licenseSurcharge;
    }

    public BigDecimal totalAmount(VehicleType vehicleType, LocalDate fromDate, LocalDate toDate, int dailyMileage,
                                  User driver) {
        PricingStrategy strategy = strategies.get(vehicleType);
        if (strategy == null) {
            throw new CarRentalException(ErrorCode.PRICING_NOT_CONFIGURED, "No pricing for " + vehicleType);
        }
        int days = (int) ChronoUnit.DAYS.between(fromDate, toDate);
        BigDecimal amount = strategy.price(days, dailyMileage);
        return licenseSurcharge.apply(amount, vehicleType, driver, fromDate)
            .setScale(2, RoundingMode.HALF_UP);   // round to cents once, at the end
    }
}
