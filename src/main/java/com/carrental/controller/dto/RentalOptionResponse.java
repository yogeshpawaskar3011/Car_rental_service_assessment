package com.carrental.controller.dto;

import com.carrental.enums.VehicleType;
import com.carrental.models.RentalOption;
import java.math.BigDecimal;

public record RentalOptionResponse(VehicleType vehicleType, BigDecimal totalAmount) {

    public static RentalOptionResponse from(RentalOption option) {
        return new RentalOptionResponse(option.vehicleType(), option.totalAmount());
    }
}
