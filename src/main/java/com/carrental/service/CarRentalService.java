package com.carrental.service;

import com.carrental.enums.VehicleType;
import com.carrental.exceptions.CarRentalException;
import com.carrental.exceptions.ErrorCode;
import com.carrental.models.Booking;
import com.carrental.models.RentalOption;
import com.carrental.models.User;
import com.carrental.pricing.PriceCalculator;
import com.carrental.repository.BookingRepository;
import com.carrental.repository.FleetRepository;
import com.carrental.repository.UserRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Public API of the car rental service.
 *
 * Availability is computed, never stored: a type is available for a period when fewer than fleet.totalCount
 * active bookings of that type overlap it. The fleet count never changes when someone books.
 *
 * Check-then-insert must be atomic (two users must not both get the last car), so it runs under a lock.
 * One lock per vehicle type: a SEDAN booking never waits for a VAN booking.
 *
 * Reserve is idempotent: the client sends a key per "Book" click; a retry with the same key gets the same
 * booking instead of a second car.
 */
@Service
public class CarRentalService {
    // INFO for every change (reserve / modify / cancel); failures are logged once, by RestExceptionHandler
    private static final Logger log = LoggerFactory.getLogger(CarRentalService.class);

    private final UserRepository users;
    private final FleetRepository fleet;
    private final BookingRepository bookings;
    private final PriceCalculator priceCalculator;
    private final Clock clock;
    private final Map<VehicleType, ReentrantLock> locks = new EnumMap<>(VehicleType.class);
    private final AtomicLong bookingIds = new AtomicLong(1000);
    // Before: private final Map<String, Booking> bookingsByRequest  (stored only the booking, not what was asked)
    private final Map<String, IdempotentReservation> reservationsByKey = new ConcurrentHashMap<>();   // "userId:key"

    /** What the first request with a key asked for, and the booking it produced. */
    private record IdempotentReservation(String request, Booking booking) {
    }

    public CarRentalService(UserRepository users, FleetRepository fleet, BookingRepository bookings,
                            PriceCalculator priceCalculator, Clock clock) {
        this.users = users;
        this.fleet = fleet;
        this.bookings = bookings;
        this.priceCalculator = priceCalculator;
        this.clock = clock;
        for (VehicleType type : VehicleType.values()) {
            locks.put(type, new ReentrantLock());
        }
    }

    /**
     * computeIfAbsent runs the reservation at most once per key: a retry gets the stored booking, and a retry
     * arriving while the first call is still running waits for it. If the reservation fails nothing is stored,
     * so the client can try again with the same key.
     * The same key with a DIFFERENT request (other dates, type or mileage) is a client bug, not a retry: refused.
     * In a database: UNIQUE (user_id, idempotency_key) on the bookings table, plus a hash of the request.
     */
    public Booking reserve(String idempotencyKey, String userId, VehicleType vehicleType, LocalDate fromDate,
                           LocalDate toDate, int dailyMileage) {
        // Before: if (idempotencyKey == null || idempotencyKey.isBlank()) { throw ... "Idempotency key is required" }
        requirePresent(idempotencyKey, "Idempotency key");
        requirePresent(userId, "userId");
        requirePresent(vehicleType, "vehicleType");
        String request = vehicleType + "|" + fromDate + "|" + toDate + "|" + dailyMileage;
        boolean[] firstTime = {false};
        IdempotentReservation stored = reservationsByKey.computeIfAbsent(userId + ":" + idempotencyKey, key -> {
            firstTime[0] = true;
            return new IdempotentReservation(request, reserve(userId, vehicleType, fromDate, toDate, dailyMileage));
        });
        if (!stored.request().equals(request)) {
            throw new CarRentalException(ErrorCode.IDEMPOTENCY_KEY_REUSED, "Idempotency key " + idempotencyKey
                + " was already used for a different booking request; use a new key for a new booking");
        }
        if (!firstTime[0]) {
            log.info("Retry with idempotency key {} for user {}: returning existing booking {}", idempotencyKey, userId,
                stored.booking().getId());
        }
        return stored.booking();
    }

    private Booking reserve(String userId, VehicleType vehicleType, LocalDate fromDate, LocalDate toDate, int dailyMileage) {
        // validate and price outside the lock: no shared state involved
        User user = findUser(userId);
        validate(user, fromDate, toDate, dailyMileage);
        BigDecimal amount = priceCalculator.totalAmount(vehicleType, fromDate, toDate, dailyMileage, user);

        ReentrantLock lock = locks.get(vehicleType);
        lock.lock();
        try {
            if (!isAvailable(vehicleType, fromDate, toDate, null)) {
                throw new CarRentalException(ErrorCode.VEHICLE_UNAVAILABLE, "No " + vehicleType + " available from " + fromDate + " to " + toDate);
            }
            Booking booking = new Booking("BK-" + bookingIds.incrementAndGet(), userId, vehicleType, fromDate, toDate,
                dailyMileage, amount);
            bookings.save(booking);
            log.info("Reserved {}: user {}, {} {} to {}, {} miles/day, amount {}", booking.getId(), userId, vehicleType,
                fromDate, toDate, dailyMileage, amount);
            return booking;
        } finally {
            lock.unlock();
        }
    }

    /**
     * New type, dates or mileage for an existing booking: re-validated, re-priced at today's rates and
     * re-checked for availability. The booking itself doesn't count against its own new dates.
     * Changing type needs both types' locks, always taken in the same (enum) order so two opposite
     * modifications can't deadlock. Naturally idempotent: applying the same change twice gives the same result.
     */
    public Booking modify(String bookingId, VehicleType vehicleType, LocalDate fromDate, LocalDate toDate,
                          int dailyMileage) {
        requirePresent(vehicleType, "vehicleType");
        Booking booking = findBooking(bookingId);
        requireNotStarted(booking);
        User user = findUser(booking.getUserId());
        validate(user, fromDate, toDate, dailyMileage);
        BigDecimal amount = priceCalculator.totalAmount(vehicleType, fromDate, toDate, dailyMileage, user);

        List<ReentrantLock> lockOrder = locksInOrder(booking.getVehicleType(), vehicleType);
        lockOrder.forEach(ReentrantLock::lock);
        try {
            if (!booking.isActive()) {
                throw new CarRentalException(ErrorCode.BOOKING_CANCELLED, "Booking " + bookingId + " is cancelled");
            }
            if (!isAvailable(vehicleType, fromDate, toDate, bookingId)) {
                throw new CarRentalException(ErrorCode.VEHICLE_UNAVAILABLE, "No " + vehicleType + " available from " + fromDate + " to " + toDate);
            }
            String before = booking.getVehicleType() + " " + booking.getFromDate() + " to " + booking.getToDate()
                + ", amount " + booking.getTotalAmount();
            booking.modify(vehicleType, fromDate, toDate, dailyMileage, amount);
            log.info("Modified {}: {} {} to {}, {} miles/day, amount {} (was {})", bookingId, vehicleType, fromDate, toDate,
                dailyMileage, amount, before);
            return booking;
        } finally {
            lockOrder.reversed().forEach(ReentrantLock::unlock);
        }
    }

    /**
     * No lock needed: cancelling only frees a car, it can never cause an overbooking. Cancelling an
     * already-cancelled booking just returns it (safe to retry).
     */
    public Booking cancel(String bookingId) {
        Booking booking = findBooking(bookingId);
        if (booking.isActive()) {
            requireNotStarted(booking);   // a repeated cancel of a cancelled booking stays a no-op
            log.info("Cancelled {}: user {}, {} {} to {}", bookingId, booking.getUserId(), booking.getVehicleType(),
                booking.getFromDate(), booking.getToDate());
        } else {
            log.info("Cancel of {} ignored: already {}", bookingId, booking.getStatus());
        }
        booking.cancel();
        return booking;
    }

    /**
     * Every vehicle type available for the period, with its total price for this user, cheapest first.
     * Read without locks: it's a quote. Reserve re-checks availability under the lock.
     */
    public List<RentalOption> getOptions(String userId, LocalDate fromDate, LocalDate toDate, int dailyMileage) {
        requirePresent(userId, "userId");
        User user = findUser(userId);
        validate(user, fromDate, toDate, dailyMileage);
        List<RentalOption> options = new ArrayList<>();
        for (VehicleType type : VehicleType.values()) {
            if (isAvailable(type, fromDate, toDate, null)) {
                options.add(new RentalOption(type, priceCalculator.totalAmount(type, fromDate, toDate, dailyMileage, user)));
            }
        }
        options.sort(Comparator.comparing(RentalOption::totalAmount).thenComparing(RentalOption::vehicleType));
        log.debug("Options for user {} {} to {}: {}", userId, fromDate, toDate, options);
        return options;
    }

    public Booking getBooking(String bookingId) {
        return findBooking(bookingId);
    }

    /**
     * Reserve and modify call this holding the vehicle type's lock, so the answer can't go stale before it's used.
     * ignoreBookingId: the booking being modified must not block its own new dates.
     */
    private boolean isAvailable(VehicleType vehicleType, LocalDate fromDate, LocalDate toDate, String ignoreBookingId) {
        long overlapping = bookings.findActiveByVehicleType(vehicleType).stream()
            .filter(booking -> !booking.getId().equals(ignoreBookingId))
            .filter(booking -> booking.overlaps(fromDate, toDate))
            .count();
        return overlapping < fleet.totalCount(vehicleType);
    }

    private List<ReentrantLock> locksInOrder(VehicleType current, VehicleType requested) {
        if (current == requested) {
            return List.of(locks.get(current));
        }
        VehicleType first = current.ordinal() < requested.ordinal() ? current : requested;
        VehicleType second = first == current ? requested : current;
        return List.of(locks.get(first), locks.get(second));
    }

    private Booking findBooking(String bookingId) {
        requirePresent(bookingId, "bookingId");
        return bookings.findById(bookingId).orElseThrow(() -> new CarRentalException(ErrorCode.BOOKING_NOT_FOUND, "Unknown booking " + bookingId));
    }

    private User findUser(String userId) {
        return users.findById(userId).orElseThrow(() -> new CarRentalException(ErrorCode.USER_NOT_FOUND, "Unknown user " + userId));
    }

    private void validate(User user, LocalDate fromDate, LocalDate toDate, int dailyMileage) {
        requirePresent(fromDate, "fromDate");
        requirePresent(toDate, "toDate");
        // Before: if (fromDate == null || toDate == null || !toDate.isAfter(fromDate)) {
        if (!toDate.isAfter(fromDate)) {
            throw new CarRentalException(ErrorCode.INVALID_REQUEST, "Return date must be after pick-up date");
        }
        if (fromDate.isBefore(LocalDate.now(clock))) {
            throw new CarRentalException(ErrorCode.INVALID_REQUEST, "Pick-up date can't be in the past");
        }
        if (dailyMileage < 0) {
            throw new CarRentalException(ErrorCode.INVALID_REQUEST, "Daily mileage can't be negative");
        }
        if (!user.hasValidLicenseFor(fromDate, toDate)) {
            throw new CarRentalException(ErrorCode.LICENSE_NOT_VALID,
                "Licence must be valid from the pick-up date to the return date");
        }
    }

    /** Modify and cancel are only allowed before the pick-up date (A11). */
    private void requireNotStarted(Booking booking) {
        if (!LocalDate.now(clock).isBefore(booking.getFromDate())) {
            throw new CarRentalException(ErrorCode.BOOKING_ALREADY_STARTED,
                "Booking " + booking.getId() + " started on " + booking.getFromDate() + " and can no longer be changed");
        }
    }

    /** Missing input is the caller's mistake: 400 INVALID_REQUEST, not a NullPointerException / 500. */
    private static void requirePresent(Object value, String field) {
        if (value == null || (value instanceof String text && text.isBlank())) {
            throw new CarRentalException(ErrorCode.INVALID_REQUEST, field + " is required");
        }
    }
}
