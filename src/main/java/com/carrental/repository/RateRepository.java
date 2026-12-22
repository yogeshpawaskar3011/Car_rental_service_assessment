package com.carrental.repository;

import com.carrental.enums.RateKey;
import com.carrental.enums.VehicleType;
import java.math.BigDecimal;

public interface RateRepository {
    /** The vehicle type's own value if it has one, otherwise the global value. */
    BigDecimal getRate(VehicleType vehicleType, RateKey key);

    void saveRate(VehicleType vehicleType, RateKey key, BigDecimal value);

    /** A value for all vehicle types (e.g. the licence surcharge). */
    void saveGlobalRate(RateKey key, BigDecimal value);
}
