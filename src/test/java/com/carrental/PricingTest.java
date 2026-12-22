package com.carrental;

import com.carrental.enums.RateKey;
import com.carrental.enums.VehicleType;
import com.carrental.exceptions.CarRentalException;
import com.carrental.models.Booking;
import com.carrental.models.User;
import com.carrental.pricing.LicenseSurcharge;
import com.carrental.pricing.PickupTruckPricing;
import com.carrental.pricing.PriceCalculator;
import com.carrental.pricing.SedanPricing;
import com.carrental.pricing.SuvPricing;
import com.carrental.pricing.VanPricing;
import com.carrental.repository.InMemoryRateRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PricingTest {
    private static final LocalDate PICK_UP = LocalDate.of(2027, 3, 1);

    private final InMemoryRateRepository rates = new InMemoryRateRepository();
    private final PriceCalculator calculator = new PriceCalculator(
        List.of(new SedanPricing(rates), new VanPricing(rates), new SuvPricing(rates), new PickupTruckPricing(rates)),
        new LicenseSurcharge(rates));
    private final User experienced = driverLicensedOn(LocalDate.of(2015, 1, 1));

    @Test
    void sedanIsCheaperPerDayFromTenDays() {
        assertEquals(new BigDecimal("180.00"), price(VehicleType.SEDAN, 9, 0, experienced));    // 9 x 20
        assertEquals(new BigDecimal("150.00"), price(VehicleType.SEDAN, 10, 0, experienced));   // 10 x 15
    }

    @Test
    void vanAddsTenPercentCleaningFee() {
        assertEquals(new BigDecimal("121.00"), price(VehicleType.VAN, 5, 0, experienced));      // 110 + 11
    }

    @Test
    void suvChargesPerMile() {
        assertEquals(new BigDecimal("260.00"), price(VehicleType.SUV, 4, 100, experienced));    // 60 + 400 x 0.5
    }

    @Test
    void pickupTruckIsDailyRateOnly() {
        assertEquals(new BigDecimal("90.00"), price(VehicleType.PICKUP_TRUCK, 3, 500, experienced));
    }

    @Test
    void newDriversPayTenPercentOnTheWholeAmountIncludingCleaningFee() {
        User newDriver = driverLicensedOn(PICK_UP.minusYears(2));
        assertEquals(new BigDecimal("133.10"), price(VehicleType.VAN, 5, 0, newDriver));        // 121 + 12.10
        assertEquals(new BigDecimal("286.00"), price(VehicleType.SUV, 4, 100, newDriver));      // 260 + 26
    }

    @Test
    void exactlyThreeYearsOnPickUpDayHasNoSurcharge() {
        assertEquals(new BigDecimal("90.00"), price(VehicleType.PICKUP_TRUCK, 3, 0, driverLicensedOn(PICK_UP.minusYears(3))));
        assertEquals(new BigDecimal("99.00"),
            price(VehicleType.PICKUP_TRUCK, 3, 0, driverLicensedOn(PICK_UP.minusYears(3).plusDays(1))));
    }

    @Test
    void ratesComeFromTheRepository() {
        rates.saveRate(VehicleType.PICKUP_TRUCK, RateKey.DAILY_RATE, new BigDecimal("35"));
        assertEquals(new BigDecimal("105.00"), price(VehicleType.PICKUP_TRUCK, 3, 0, experienced));
    }

    @Test
    void surchargeValuesComeFromTheRepositoryAndATypeCanOverrideThem() {
        User twoYears = driverLicensedOn(PICK_UP.minusYears(2));
        rates.saveGlobalRate(RateKey.SURCHARGE_PERCENT, new BigDecimal("20"));
        assertEquals(new BigDecimal("108.00"), price(VehicleType.PICKUP_TRUCK, 3, 0, twoYears));   // 90 + 20%
        rates.saveGlobalRate(RateKey.SURCHARGE_MIN_YEARS_LICENSED, new BigDecimal("2"));
        assertEquals(new BigDecimal("90.00"), price(VehicleType.PICKUP_TRUCK, 3, 0, twoYears));    // 2 years is enough now
        rates.saveRate(VehicleType.SUV, RateKey.SURCHARGE_MIN_YEARS_LICENSED, new BigDecimal("5"));
        assertEquals(new BigDecimal("312.00"), price(VehicleType.SUV, 4, 100, twoYears));         // SUV only: 260 + 20%
    }

    @Test
    void returnDateIsNotChargedAndBookingsTouchingAtTheBoundaryDontOverlap() {
        assertEquals(new BigDecimal("60.00"), price(VehicleType.PICKUP_TRUCK, 2, 0, experienced));   // 1 -> 3 Mar = 2 days
        Booking firstWeek = new Booking("B1", "u1", VehicleType.VAN, PICK_UP, PICK_UP.plusDays(7), 0, BigDecimal.ZERO);
        assertTrue(firstWeek.overlaps(PICK_UP.plusDays(6), PICK_UP.plusDays(9)));
        assertFalse(firstWeek.overlaps(PICK_UP.plusDays(7), PICK_UP.plusDays(9)));  // returned, then picked up
    }

    private BigDecimal price(VehicleType type, int days, int dailyMileage, User driver) {
        return calculator.totalAmount(type, PICK_UP, PICK_UP.plusDays(days), dailyMileage, driver);
    }

    private static User driverLicensedOn(LocalDate issued) {
        return new User("u1", "Test", "t@mail.com", "Pune", LocalDate.of(1990, 1, 1), "DL-1", issued, issued.plusYears(20));
    }
}
