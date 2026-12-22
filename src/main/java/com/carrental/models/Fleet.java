package com.carrental.models;

import com.carrental.enums.VehicleType;

/** How many cars of a type the location owns. Availability = totalCount - overlapping reservations. */
public record Fleet(VehicleType vehicleType, int totalCount) {
}
