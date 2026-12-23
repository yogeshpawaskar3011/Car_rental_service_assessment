package com.carrental;

import com.carrental.enums.BookingStatus;
import com.carrental.enums.RateKey;
import com.carrental.enums.VehicleType;
import com.carrental.exceptions.CarRentalException;
import com.carrental.exceptions.ErrorCode;
import com.carrental.models.Booking;
import com.carrental.models.RentalOption;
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
import java.time.Instant;

import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Fleet: SEDAN 3, SUV 2, VAN 1, PICKUP_TRUCK 1. Today is 1 Feb 2027. */
class ModifyCancelOptionsTest {
    private static final LocalDate MARCH_1 = LocalDate.of(2027, 3, 1);

    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private final InMemoryRateRepository rates = new InMemoryRateRepository();
    private final CarRentalService service;

    ModifyCancelOptionsTest() {
        PriceCalculator calculator = new PriceCalculator(
            List.of(new SedanPricing(rates), new VanPricing(rates), new SuvPricing(rates), new PickupTruckPricing(rates)),
            new LicenseSurcharge(rates));
        Clock today = Clock.fixed(LocalDate.of(2027, 2, 1).atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        service = new CarRentalService(users, new InMemoryFleetRepository(), new InMemoryBookingRepository(), calculator, today);
        users.save(user("ravi", LocalDate.of(2015, 1, 1)));
        users.save(user("priya", MARCH_1.minusYears(2)));   // licensed 2 years: 10% surcharge
    }

    // ---------------- modify ----------------

    @Test
    void modifyChangesDatesAndRePrices() {
        Booking booking = reserve("ravi", VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(5));       // 5 x 20 = 100
        service.modify(booking.getId(), VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(12), 0);    // 12 x 15 = 180
        assertEquals(new BigDecimal("180.00"), booking.getTotalAmount());
        assertEquals(MARCH_1.plusDays(12), booking.getToDate());
    }

    @Test
    void bookingDoesNotBlockItsOwnNewDates() {
        Booking booking = reserve("ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5));         // the only van
        service.modify(booking.getId(), VehicleType.VAN, MARCH_1.plusDays(2), MARCH_1.plusDays(8), 0);
        assertEquals(MARCH_1.plusDays(2), booking.getFromDate());
    }

    @Test
    void modifyToUnavailableTypeIsRefusedAndBookingIsUnchanged() {
        reserve("priya", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5));                         // van taken
        Booking booking = reserve("ravi", VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(5));
        assertThrows(CarRentalException.class,
            () -> service.modify(booking.getId(), VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5), 0));
        assertEquals(VehicleType.SEDAN, booking.getVehicleType());
        assertEquals(new BigDecimal("100.00"), booking.getTotalAmount());
    }

    @Test
    void modifyToAnotherTypeFreesTheOldOne() {
        Booking booking = reserve("ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5));
        service.modify(booking.getId(), VehicleType.SUV, MARCH_1, MARCH_1.plusDays(5), 50);       // 75 + 125
        assertEquals(new BigDecimal("200.00"), booking.getTotalAmount());
        reserve("priya", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5));                         // van free again
    }

    @Test
    void cancelledBookingCannotBeModified() {
        Booking booking = reserve("ravi", VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(5));
        service.cancel(booking.getId());
        assertThrows(CarRentalException.class,
            () -> service.modify(booking.getId(), VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(6), 0));
    }

    @Test
    void rateChangeLeavesExistingBookingsAloneButModifyUsesTheNewRate() {
        Booking booking = reserve("ravi", VehicleType.PICKUP_TRUCK, MARCH_1, MARCH_1.plusDays(5));   // 5 x 30
        rates.saveRate(VehicleType.PICKUP_TRUCK, RateKey.DAILY_RATE, new BigDecimal("40"));
        assertEquals(new BigDecimal("150.00"), booking.getTotalAmount());                           // still the quoted price
        assertEquals(new BigDecimal("150.00"), service.getBooking(booking.getId()).getTotalAmount());
        service.modify(booking.getId(), VehicleType.PICKUP_TRUCK, MARCH_1, MARCH_1.plusDays(5), 0);
        assertEquals(new BigDecimal("200.00"), booking.getTotalAmount());                           // re-priced: 5 x 40
    }

    // ---------------- cancel ----------------

    @Test
    void cancelFreesTheCarAndIsSafeToRetry() {
        Booking booking = reserve("ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5));
        assertThrows(CarRentalException.class, () -> reserve("priya", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5)));
        service.cancel(booking.getId());
        service.cancel(booking.getId());                                                         // retry: no error
        assertEquals(BookingStatus.CANCELLED, booking.getStatus());
        reserve("priya", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5));
        assertThrows(CarRentalException.class, () -> service.cancel("BK-404"));
    }

    @Test
    void cancellingOneBookingMakesThoseDatesBookableAgain() {
        // fleet has 2 SUVs: book both for 1-6 Mar
        Booking first = reserve("ravi", VehicleType.SUV, MARCH_1, MARCH_1.plusDays(5));
        reserve("priya", VehicleType.SUV, MARCH_1, MARCH_1.plusDays(5));

        // a third SUV on overlapping dates is refused
        CarRentalException soldOut = assertThrows(CarRentalException.class,
            () -> reserve("priya", VehicleType.SUV, MARCH_1.plusDays(2), MARCH_1.plusDays(4)));
        assertEquals(ErrorCode.VEHICLE_UNAVAILABLE, soldOut.getCode());

        // cancel one of the two: its car no longer counts
        service.cancel(first.getId());

        // the same request now succeeds
        Booking third = reserve("priya", VehicleType.SUV, MARCH_1.plusDays(2), MARCH_1.plusDays(4));
        assertEquals(BookingStatus.RESERVED, third.getStatus());

        // and the SUVs are full again for those dates
        assertThrows(CarRentalException.class, () -> reserve("ravi", VehicleType.SUV, MARCH_1.plusDays(2), MARCH_1.plusDays(4)));
    }

    @Test
    void cannotCancelOrModifyOnceThePickUpDateHasArrived() {
        LocalDate today = LocalDate.of(2027, 2, 1);                            // the test clock's date
        Booking booking = reserve("ravi", VehicleType.SEDAN, today, today.plusDays(3));   // pick-up today
        CarRentalException cancel = assertThrows(CarRentalException.class, () -> service.cancel(booking.getId()));
        assertEquals(ErrorCode.BOOKING_ALREADY_STARTED, cancel.getCode());
        CarRentalException modify = assertThrows(CarRentalException.class,
            () -> service.modify(booking.getId(), VehicleType.SEDAN, today.plusDays(1), today.plusDays(4), 0));
        assertEquals(ErrorCode.BOOKING_ALREADY_STARTED, modify.getCode());
        assertEquals(BookingStatus.RESERVED, booking.getStatus());
    }

    @Test
    void auditTimestampsTrackCreationAndRealChanges() throws InterruptedException {
        Booking booking = reserve("ravi", VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(5));
        Instant created = booking.getCreatedAt();
        assertNotNull(created);
        assertEquals(created, booking.getUpdatedAt());

        Thread.sleep(5);
        service.modify(booking.getId(), VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(6), 0);
        assertEquals(created, booking.getCreatedAt());                        // never changes
        assertTrue(booking.getUpdatedAt().isAfter(created));

        Thread.sleep(5);
        service.cancel(booking.getId());
        Instant cancelledAt = booking.getUpdatedAt();
        Thread.sleep(5);
        service.cancel(booking.getId());                                      // repeat: nothing changed
        assertEquals(cancelledAt, booking.getUpdatedAt());
    }

    @Test
    void listsAllBookingsNewestFirstWithOptionalUserFilter() throws InterruptedException {
        Booking first = reserve("ravi", VehicleType.SEDAN, MARCH_1, MARCH_1.plusDays(2));
        Thread.sleep(2);
        Booking second = reserve("priya", VehicleType.SUV, MARCH_1, MARCH_1.plusDays(2));
        Thread.sleep(2);
        Booking third = reserve("ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(2));
        service.cancel(first.getId());

        assertEquals(List.of(third, second, first), service.getBookings(null));
        assertEquals(List.of(third, first), service.getBookings("ravi"));
        assertEquals(BookingStatus.CANCELLED, service.getBookings("ravi").get(1).getStatus());   // current status
    }

    // ---------------- get options ----------------

    @Test
    void optionsAreSortedByPriceAndIncludeEveryRule() {
        // 5 days, 100 miles/day, experienced driver
        List<RentalOption> options = service.getOptions("ravi", MARCH_1, MARCH_1.plusDays(5), 100);
        assertEquals(List.of(
            new RentalOption(VehicleType.SEDAN, new BigDecimal("100.00")),          // 5 x 20
            new RentalOption(VehicleType.VAN, new BigDecimal("121.00")),            // 110 + 10% cleaning
            new RentalOption(VehicleType.PICKUP_TRUCK, new BigDecimal("150.00")),   // 5 x 30
            new RentalOption(VehicleType.SUV, new BigDecimal("325.00"))),           // 75 + 500 x 0.5
            options);
    }

    @Test
    void optionsApplyTheSurchargeAndTheLongRentalRate() {
        List<RentalOption> options = service.getOptions("priya", MARCH_1, MARCH_1.plusDays(10), 0);
        assertEquals(new RentalOption(VehicleType.SEDAN, new BigDecimal("165.00")), options.getFirst());   // 10 x 15 + 10%
    }

    @Test
    void optionsLeaveOutFullyBookedTypes() {
        reserve("ravi", VehicleType.VAN, MARCH_1, MARCH_1.plusDays(5));
        reserve("ravi", VehicleType.PICKUP_TRUCK, MARCH_1, MARCH_1.plusDays(5));
        List<VehicleType> types = service.getOptions("priya", MARCH_1.plusDays(2), MARCH_1.plusDays(4), 0)
            .stream().map(RentalOption::vehicleType).toList();
        assertEquals(List.of(VehicleType.SUV, VehicleType.SEDAN), types);   // 2 days, 0 miles: SUV $33 < SEDAN $44
        assertEquals(4, service.getOptions("priya", MARCH_1.plusDays(5), MARCH_1.plusDays(7), 0).size());  // after return
    }

    private Booking reserve(String userId, VehicleType type, LocalDate from, LocalDate to) {
        return service.reserve(UUID.randomUUID().toString(), userId, type, from, to, 0);
    }

    private static User user(String id, LocalDate licenseIssued) {
        return new User(id, id, id + "@mail.com", "Pune", LocalDate.of(1990, 1, 1), "DL-" + id, licenseIssued,
            licenseIssued.plusYears(20));
    }
}
