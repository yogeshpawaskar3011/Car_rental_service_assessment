package com.carrental;

import com.carrental.enums.RateKey;
import com.carrental.enums.VehicleType;
import com.carrental.exceptions.CarRentalException;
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
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

// Plain Java, no Spring: every API of CarRentalService, wired by hand (what Spring does in CarRentalApplication).
// Fleet: SEDAN 3, SUV 2, VAN 1, PICKUP_TRUCK 1. Users: ravi (licensed 2015), priya (licensed 2025: +10% surcharge).
public class CarRentalDemo {
    private static final LocalDate MAR_1 = LocalDate.of(2027, 3, 1);
    private static CarRentalService service;
    private static InMemoryRateRepository rates;

    public static void main(String[] args) throws InterruptedException {
        // ---- setup: repositories -> pricing -> service ----
        rates = new InMemoryRateRepository();
        PriceCalculator calculator = new PriceCalculator(
            List.of(new SedanPricing(rates), new VanPricing(rates), new SuvPricing(rates), new PickupTruckPricing(rates)),
            new LicenseSurcharge(rates));
        InMemoryUserRepository users = new InMemoryUserRepository();
        users.save(new User("ravi", "Ravi", "ravi@mail.com", "Pune", LocalDate.of(1990, 5, 1),
            "DL-RAVI", LocalDate.of(2015, 6, 1), LocalDate.of(2035, 6, 1)));
        users.save(new User("priya", "Priya", "priya@mail.com", "Mumbai", LocalDate.of(2000, 3, 9),
            "DL-PRIYA", LocalDate.of(2025, 1, 15), LocalDate.of(2045, 1, 15)));
        service = new CarRentalService(users, new InMemoryFleetRepository(), new InMemoryBookingRepository(),
            calculator, Clock.systemDefaultZone());

        System.out.println("========== 1. GET OPTIONS: 1-6 Mar, 100 miles/day, cheapest first ==========");
        printOptions("ravi ", service.getOptions("ravi", MAR_1, MAR_1.plusDays(5), 100));
        printOptions("priya", service.getOptions("priya", MAR_1, MAR_1.plusDays(5), 100));
        System.out.println("  (priya pays 10% more: licensed less than 3 years)");

        System.out.println("\n========== 2. RESERVE (idempotent) ==========");
        Booking van = service.reserve("click-1", "priya", VehicleType.VAN, MAR_1, MAR_1.plusDays(5), 100);
        System.out.println("  priya reserves the only VAN       -> " + van);
        Booking retry = service.reserve("click-1", "priya", VehicleType.VAN, MAR_1, MAR_1.plusDays(5), 100);
        System.out.println("  same request, same key (a retry)  -> " + retry.getId() + (retry == van ? " (same booking, no duplicate)" : " (NEW?!)"));
        attempt("same key, different dates        ", () -> service.reserve("click-1", "priya", VehicleType.VAN, MAR_1.plusDays(1), MAR_1.plusDays(5), 100));
        attempt("ravi wants the VAN on 3-4 Mar    ", () -> service.reserve(key(), "ravi", VehicleType.VAN, MAR_1.plusDays(2), MAR_1.plusDays(3), 0));
        Booking afterReturn = service.reserve(key(), "ravi", VehicleType.VAN, MAR_1.plusDays(5), MAR_1.plusDays(7), 0);
        System.out.println("  ravi takes it from its return day -> " + afterReturn + "  (6 Mar: no overlap)");

        System.out.println("\n========== 3. GET BOOKING ==========");
        System.out.println("  " + van.getId() + " -> " + service.getBooking(van.getId()));
        attempt("unknown booking BK-404           ", () -> service.getBooking("BK-404"));

        System.out.println("\n========== 4. MODIFY ==========");
        service.modify(van.getId(), VehicleType.VAN, MAR_1.plusDays(1), MAR_1.plusDays(5), 100);
        System.out.println("  shift dates to 2-6 Mar (same van) -> " + van + "  (doesn't block itself)");
        service.modify(van.getId(), VehicleType.SEDAN, MAR_1, MAR_1.plusDays(12), 0);
        System.out.println("  change to SEDAN for 12 days        -> " + van + "  (12 x $15 long-rental + 10%)");
        Booking freedVan = service.reserve(key(), "ravi", VehicleType.VAN, MAR_1.plusDays(1), MAR_1.plusDays(3), 0);
        System.out.println("  the VAN is free again on 2-4 Mar  -> " + freedVan);
        attempt("priya back to the VAN on 2-4 Mar ", () -> service.modify(van.getId(), VehicleType.VAN, MAR_1.plusDays(1), MAR_1.plusDays(3), 0));
        System.out.println("  booking unchanged after refusal   -> " + service.getBooking(van.getId()));

        System.out.println("\n========== 5. RATE CHANGE: existing bookings keep their price ==========");
        rates.saveRate(VehicleType.SEDAN, RateKey.LONG_RENTAL_DAILY_RATE, new BigDecimal("18"));
        System.out.println("  long-rental SEDAN rate $15 -> $18; stored booking still " + service.getBooking(van.getId()).getTotalAmount());
        service.modify(van.getId(), VehicleType.SEDAN, MAR_1, MAR_1.plusDays(12), 0);
        System.out.println("  after a modify it is re-priced    -> " + van.getTotalAmount() + "  (12 x $18 + 10%)");
        rates.saveRate(VehicleType.SEDAN, RateKey.LONG_RENTAL_DAILY_RATE, new BigDecimal("15"));

        System.out.println("\n========== 6. CANCEL ==========");
        service.cancel(van.getId());
        System.out.println("  cancel                            -> " + van);
        service.cancel(van.getId());
        System.out.println("  cancel again (a retry)            -> " + van.getStatus() + "  (no error)");
        attempt("modify the cancelled booking     ", () -> service.modify(van.getId(), VehicleType.SEDAN, MAR_1, MAR_1.plusDays(4), 0));
        attempt("cancel unknown booking BK-404    ", () -> service.cancel("BK-404"));

        System.out.println("\n========== 7. CANCEL FREES A CAR: 2 SUVs on 10-15 Mar ==========");
        LocalDate mar10 = MAR_1.plusDays(9);
        Booking suv1 = service.reserve(key(), "ravi", VehicleType.SUV, mar10, mar10.plusDays(5), 0);
        Booking suv2 = service.reserve(key(), "priya", VehicleType.SUV, mar10, mar10.plusDays(5), 0);
        System.out.println("  both SUVs booked                  -> " + suv1.getId() + ", " + suv2.getId());
        attempt("a third SUV on 12-14 Mar         ", () -> service.reserve(key(), "priya", VehicleType.SUV, mar10.plusDays(2), mar10.plusDays(4), 0));
        service.cancel(suv1.getId());
        System.out.println("  cancel " + suv1.getId() + "                    -> " + suv1.getStatus());
        Booking suv3 = service.reserve(key(), "priya", VehicleType.SUV, mar10.plusDays(2), mar10.plusDays(4), 0);
        System.out.println("  same request again                -> " + suv3 + "  (the cancelled car is free)");
        attempt("one more SUV on 12-14 Mar        ", () -> service.reserve(key(), "ravi", VehicleType.SUV, mar10.plusDays(2), mar10.plusDays(4), 0));

        System.out.println("\n========== 8. VALIDATION ==========");
        attempt("return date before pick-up       ", () -> service.reserve(key(), "ravi", VehicleType.SUV, MAR_1.plusDays(4), MAR_1, 0));
        attempt("pick-up date in the past         ", () -> service.reserve(key(), "ravi", VehicleType.SUV, LocalDate.of(2020, 1, 1), LocalDate.of(2020, 1, 3), 0));
        attempt("negative mileage                 ", () -> service.reserve(key(), "ravi", VehicleType.SUV, MAR_1, MAR_1.plusDays(2), -5));
        attempt("unknown user                     ", () -> service.getOptions("nobody", MAR_1, MAR_1.plusDays(2), 0));

        System.out.println("\n========== 9. CONCURRENCY: 20 users race for 3 sedans on 1-4 May ==========");
        AtomicInteger won = new AtomicInteger();
        AtomicInteger soldOut = new AtomicInteger();
        CountDownLatch ready = new CountDownLatch(20);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(20)) {
            for (int i = 0; i < 20; i++) {
                String user = i % 2 == 0 ? "ravi" : "priya";
                pool.submit(() -> {
                    ready.countDown();     // at the starting line
                    start.await();         // wait for the gun
                    try {
                        service.reserve(key(), user, VehicleType.SEDAN, MAR_1.plusMonths(2), MAR_1.plusMonths(2).plusDays(3), 0);
                        won.incrementAndGet();
                    } catch (CarRentalException e) {
                        soldOut.incrementAndGet();
                    }
                    return null;
                });
            }
            ready.await();                 // all 20 are waiting
            start.countDown();             // go
        }
        System.out.println("  reserved: " + won + ", refused (VEHICLE_UNAVAILABLE): " + soldOut + "  (fleet has 3 sedans)");
    }

    private static void printOptions(String user, List<RentalOption> options) {
        StringBuilder line = new StringBuilder("  " + user + " ->");
        options.forEach(o -> line.append("  ").append(o.vehicleType()).append(" $").append(o.totalAmount()));
        System.out.println(line);
    }

    private static void attempt(String label, Runnable action) {
        try {
            action.run();
            System.out.println("  " + label + " -> OK");
        } catch (CarRentalException e) {
            System.out.println("  " + label + " -> refused " + e.getCode() + ": " + e.getMessage());
        }
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }
}
