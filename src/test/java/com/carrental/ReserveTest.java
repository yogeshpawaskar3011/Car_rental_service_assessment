package com.carrental;

import com.carrental.enums.VehicleType;
import com.carrental.exceptions.CarRentalException;
import com.carrental.exceptions.ErrorCode;
import com.carrental.models.Booking;
import com.carrental.models.User;
import com.carrental.pricing.LicenseSurcharge;
import com.carrental.pricing.PickupTruckPricing;
import com.carrental.pricing.PriceCalculator;
import com.carrental.pricing.SedanPricing;
import com.carrental.pricing.SuvPricing;
import com.carrental.pricing.VanPricing;
import com.carrental.repository.InMemoryBookingRepository;
import com.carrental.repository.InMemoryFleetRepository;
import com.carrental.repository.InMemoryRateRepository;
import com.carrental.repository.InMemoryUserRepository;
import com.carrental.service.CarRentalService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Fleet: SEDAN 3, SUV 2, VAN 1, PICKUP_TRUCK 1. Today is 1 Feb 2027. */
class ReserveTest {
    private static final LocalDate MARCH_1 = LocalDate.of(2027, 3, 1);

    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private final CarRentalService service;

    ReserveTest() {
        InMemoryRateRepository rates = new InMemoryRateRepository();
        PriceCalculator calculator = new PriceCalculator(
            List.of(new SedanPricing(rates), new VanPricing(rates), new SuvPricing(rates), new PickupTruckPricing(rates)),
            new LicenseSurcharge(rates));
        Clock today = Clock.fixed(LocalDate.of(2027, 2, 1).atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        service = new CarRentalService(users, new InMemoryFleetRepository(), new InMemoryBookingRepository(), calculator, today);
        users.save(user("ravi", LocalDate.of(2015, 1, 1), LocalDate.of(2035, 1, 1)));
        users.save(user("priya", LocalDate.of(2015, 1, 1), LocalDate.of(2035, 1, 1)));
    }

    @Test
    void reservesAndPricesTheBooking() {
        Booking booking = service.reserve(key(), "ravi", VehicleType.SUV, MARCH_1, MARCH_1.plusDays(4), 100);
        assertEquals(new BigDecimal("260.00"), booking.getTotalAmount());   // 60 + 400 miles x 0.5
        assertEquals("ravi", booking.getUserId());
    }

    @Test
    void refusesWhenAllCarsOfTheTypeAreBookedForOverlappingDates() {
        service.reserve(key(), "ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5), 0);   // the only van
        assertThrows(CarRentalException.class,
            () -> service.reserve(key(), "ravi", VehicleType.VAN, MARCH_1.plusDays(3), MARCH_1.plusDays(8), 0));
    }

    @Test
    void sameCarCanBeBookedForOtherDates() {
        service.reserve(key(), "ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5), 0);
        service.reserve(key(), "ravi", VehicleType.VAN, MARCH_1.plusDays(5), MARCH_1.plusDays(7), 0);   // returned on the 6th, picked up again
        service.reserve(key(), "ravi", VehicleType.VAN, MARCH_1.plusMonths(1), MARCH_1.plusMonths(1).plusDays(2), 0);
    }

    @Test
    void otherTypesAreNotAffected() {
        service.reserve(key(), "ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5), 0);
        service.reserve(key(), "ravi", VehicleType.PICKUP_TRUCK, MARCH_1, MARCH_1.plusDays(5), 0);
    }

    @Test
    void validatesUserLicenceAndDates() {
        users.save(user("expiring", LocalDate.of(2015, 1, 1), MARCH_1.plusDays(2)));
        assertThrows(CarRentalException.class, () -> service.reserve(key(), "nobody", VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(2), 0));
        assertThrows(CarRentalException.class, () -> service.reserve(key(), "expiring", VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(3), 0));
        assertThrows(CarRentalException.class,
            () -> service.reserve(key(), "ravi", VehicleType.SEDAN, LocalDate.of(2027, 1, 20), LocalDate.of(2027, 1, 22), 0));
        assertThrows(CarRentalException.class, () -> service.reserve(key(), "ravi", VehicleType.SEDAN, MARCH_1, MARCH_1, 0));
        assertThrows(CarRentalException.class, () -> service.reserve(key(), "ravi", VehicleType.SUV, MARCH_1, MARCH_1.plusDays(2), -5));
    }

    @Test
    void twentyUsersRaceForThreeSedansAndExactlyThreeWin() throws InterruptedException {
        AtomicInteger reserved = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(20)) {
            for (int i = 0; i < 20; i++) {
                pool.submit(() -> {
                    start.await();
                    try {
                        service.reserve(key(), "ravi", VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(3), 0);
                        reserved.incrementAndGet();
                    } catch (CarRentalException soldOut) {
                        // expected for 17 of them
                    }
                    return null;
                });
            }
            start.countDown();
        }
        assertEquals(3, reserved.get());
    }

    @Test
    void retryWithTheSameKeyReturnsTheSameBookingAndHoldsOneCar() {
        Booking first = service.reserve("click-1", "ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5), 0);
        Booking retry = service.reserve("click-1", "ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5), 0);
        assertSame(first, retry);
        // the only van is held once, so a NEW request for those dates is refused
        assertThrows(CarRentalException.class, () -> service.reserve("click-2", "ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5), 0));
    }

    @Test
    void doubleClickFromManyThreadsCreatesOneBooking() throws InterruptedException {
        Set<String> bookingIds = ConcurrentHashMap.newKeySet();
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(10)) {
            for (int i = 0; i < 10; i++) {
                pool.submit(() -> {
                    start.await();
                    bookingIds.add(service.reserve("same-click", "ravi", VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(3), 0).getId());
                    return null;
                });
            }
            start.countDown();
        }
        assertEquals(1, bookingIds.size());
    }

    @Test
    void failedReservationCanBeRetriedWithTheSameKey() {
        service.reserve(key(), "ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5), 0);
        assertThrows(CarRentalException.class, () -> service.reserve("k-9", "ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5), 0));
        service.reserve("k-9", "ravi", VehicleType.VAN, MARCH_1.plusDays(5), MARCH_1.plusDays(7), 0);   // same key, now succeeds
    }

    @Test
    void sameKeyWithADifferentRequestIsRefused() {
        Booking first = service.reserve("click-1", "ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5), 100);
        assertEquals(ErrorCode.IDEMPOTENCY_KEY_REUSED,
            codeOf(() -> service.reserve("click-1", "ravi", VehicleType.VAN, MARCH_1.plusDays(1), MARCH_1.plusDays(5), 100)));
        assertEquals(ErrorCode.IDEMPOTENCY_KEY_REUSED,
            codeOf(() -> service.reserve("click-1", "ravi", VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(5), 100)));
        assertSame(first, service.reserve("click-1", "ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5), 100));   // true retry
        service.reserve("click-1", "priya", VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(2), 0);   // keys are per user
    }

    @Test
    void failuresCarryAnErrorCode() {
        users.save(user("expiring", LocalDate.of(2015, 1, 1), MARCH_1.plusDays(2)));
        assertEquals(ErrorCode.USER_NOT_FOUND, codeOf(() -> service.reserve(key(), "nobody", VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(2), 0)));
        assertEquals(ErrorCode.INVALID_REQUEST, codeOf(() -> service.reserve(key(), "ravi", VehicleType.SEDAN, MARCH_1, MARCH_1, 0)));
        assertEquals(ErrorCode.LICENSE_NOT_VALID, codeOf(() -> service.reserve(key(), "expiring", VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(3), 0)));
        service.reserve(key(), "ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5), 0);
        assertEquals(ErrorCode.VEHICLE_UNAVAILABLE, codeOf(() -> service.reserve(key(), "ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5), 0)));
        assertEquals(ErrorCode.BOOKING_NOT_FOUND, codeOf(() -> service.cancel("BK-404")));
    }

    @Test
    void missingRequiredFieldsAreBadRequestsNotServerErrors() {
        assertEquals(ErrorCode.INVALID_REQUEST, codeOf(() -> service.reserve(key(), null, VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(2), 0)));
        assertEquals(ErrorCode.INVALID_REQUEST, codeOf(() -> service.reserve(key(), "ravi", null, MARCH_1, MARCH_1.plusDays(2), 0)));
        assertEquals(ErrorCode.INVALID_REQUEST, codeOf(() -> service.reserve(key(), "ravi", VehicleType.SEDAN, null, MARCH_1.plusDays(2), 0)));
        assertEquals(ErrorCode.INVALID_REQUEST, codeOf(() -> service.reserve(key(), "ravi", VehicleType.SEDAN, MARCH_1, null, 0)));
        assertEquals(ErrorCode.INVALID_REQUEST, codeOf(() -> service.reserve(" ", "ravi", VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(2), 0)));
        assertEquals(ErrorCode.INVALID_REQUEST, codeOf(() -> service.getOptions(null, MARCH_1, MARCH_1.plusDays(2), 0)));
        Booking booking = service.reserve(key(), "ravi", VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(2), 0);
        assertEquals(ErrorCode.INVALID_REQUEST, codeOf(() -> service.modify(booking.getId(), null, MARCH_1, MARCH_1.plusDays(3), 0)));
        assertEquals(ErrorCode.INVALID_REQUEST, codeOf(() -> service.cancel(null)));
    }

    @Test
    void licenceMustBeValidForTheWholeRental() {
        users.save(user("newdriver", MARCH_1.plusDays(2), LocalDate.of(2040, 1, 1)));   // licence issued mid-rental
        assertEquals(ErrorCode.LICENSE_NOT_VALID,
            codeOf(() -> service.reserve(key(), "newdriver", VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(5), 0)));
        service.reserve(key(), "newdriver", VehicleType.SEDAN, MARCH_1.plusDays(2), MARCH_1.plusDays(5), 0);   // from the issue date: ok
    }

    private static ErrorCode codeOf(Runnable action) {
        return assertThrows(CarRentalException.class, action::run).getCode();
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }

    private static User user(String id, LocalDate licenseIssued, LocalDate licenseExpiry) {
        return new User(id, id, id + "@mail.com", "Pune", LocalDate.of(1990, 1, 1), "DL-" + id, licenseIssued, licenseExpiry);
    }
}
