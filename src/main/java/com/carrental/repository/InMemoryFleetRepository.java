package com.carrental.repository;

import com.carrental.enums.VehicleType;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Repository;

@Repository
public class InMemoryFleetRepository implements FleetRepository {
    private final Map<VehicleType, Integer> fleet = new ConcurrentHashMap<>();

    public InMemoryFleetRepository() {
        save(VehicleType.SEDAN, 3);
        save(VehicleType.SUV, 2);
        save(VehicleType.VAN, 1);
        save(VehicleType.PICKUP_TRUCK, 1);
    }

    @Override
    public int totalCount(VehicleType vehicleType) {
        return fleet.getOrDefault(vehicleType, 0);
    }

    @Override
    public void save(VehicleType vehicleType, int totalCount) {
        fleet.put(vehicleType, totalCount);
    }
}
