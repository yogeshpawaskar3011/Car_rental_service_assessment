package com.carrental.controller.dto;

import com.carrental.enums.VehicleType;
import java.time.LocalDate;

/** Full replacement of the booking's changeable fields (PUT semantics). */
public record ModifyRequest(VehicleType vehicleType, LocalDate fromDate, LocalDate toDate, Integer dailyMileage) {
}
