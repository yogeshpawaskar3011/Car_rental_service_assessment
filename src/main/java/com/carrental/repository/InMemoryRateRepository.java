package com.carrental.repository;

import com.carrental.enums.RateKey;
import com.carrental.enums.VehicleType;
import com.carrental.exceptions.CarRentalException;
import com.carrental.exceptions.ErrorCode;
import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Repository;

/**
 * Rates table: (vehicle_type, rate_key, value), where vehicle_type ALL means "every type".
 * Changing a price is a data update, not a code change.
 */
@Repository
public class InMemoryRateRepository implements RateRepository {
    private static final String ALL_TYPES = "ALL";
    private final Map<String, BigDecimal> rates = new ConcurrentHashMap<>();

    public InMemoryRateRepository() {
        saveRate(VehicleType.SEDAN, RateKey.DAILY_RATE, new BigDecimal("20"));
        saveRate(VehicleType.SEDAN, RateKey.LONG_RENTAL_DAILY_RATE, new BigDecimal("15"));
        saveRate(VehicleType.SEDAN, RateKey.LONG_RENTAL_MIN_DAYS, new BigDecimal("10"));
        saveRate(VehicleType.VAN, RateKey.DAILY_RATE, new BigDecimal("22"));
        saveRate(VehicleType.VAN, RateKey.CLEANING_FEE_PERCENT, new BigDecimal("10"));
        saveRate(VehicleType.SUV, RateKey.DAILY_RATE, new BigDecimal("15"));
        saveRate(VehicleType.SUV, RateKey.PER_MILE_RATE, new BigDecimal("0.50"));
        saveRate(VehicleType.PICKUP_TRUCK, RateKey.DAILY_RATE, new BigDecimal("30"));
        saveGlobalRate(RateKey.SURCHARGE_MIN_YEARS_LICENSED, new BigDecimal("3"));
        saveGlobalRate(RateKey.SURCHARGE_PERCENT, new BigDecimal("10"));
    }

    @Override
    public BigDecimal getRate(VehicleType vehicleType, RateKey key) {
        BigDecimal value = rates.getOrDefault(vehicleType + ":" + key, rates.get(ALL_TYPES + ":" + key));
        if (value == null) {
            throw new CarRentalException(ErrorCode.PRICING_NOT_CONFIGURED, "No " + key + " configured for " + vehicleType);
        }
        return value;
    }

    @Override
    public void saveRate(VehicleType vehicleType, RateKey key, BigDecimal value) {
        rates.put(vehicleType + ":" + key, value);
    }

    @Override
    public void saveGlobalRate(RateKey key, BigDecimal value) {
        rates.put(ALL_TYPES + ":" + key, value);
    }
}
