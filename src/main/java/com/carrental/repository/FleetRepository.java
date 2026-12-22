package com.carrental.repository;

import com.carrental.enums.VehicleType;

public interface FleetRepository {
    /** How many cars of this type we own (0 if none). */
    int totalCount(VehicleType vehicleType);

    void save(VehicleType vehicleType, int totalCount);
}
