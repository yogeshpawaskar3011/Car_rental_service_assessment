# Car Rental Service: Design Document

Reserve, modify and cancel a car of a given category, and get priced options for every available category.
Java 21, Spring Boot, in-memory repositories behind interfaces.

---

## 1. Requirements

**Functional**
1. Public interface with 4 operations: **reserve**, **modify**, **cancel**, **get options**.
2. Categories: SEDAN, SUV, VAN, PICKUP_TRUCK.
3. Pricing:

   | Category | Rule |
   |---|---|
   | SEDAN | $20/day if booked for less than 10 days, otherwise $15/day |
   | VAN | $22/day + cleaning fee of 10% of the booking amount |
   | SUV | $15/day + $0.50/mile (approximate daily mileage is an input) |
   | PICKUP_TRUCK | $30/day |
   | Any category | +10% of the total booking amount if the driver has been licensed for less than 3 years |
4. Get options returns every **available** category with its **total amount**, **sorted ascending**, based on duration,
   daily mileage and the user's licence.

**Non-functional**
- Object-oriented, easy to extend (new category, new pricing rule, new rate value).
- Thread-safe: two users must never get the same last car.
- A retried reserve request must not create a second booking.

---

## 2. Assumptions (agreed while clarifying)

| # | Assumption |
|---|---|
| A1 | **Booking is by category, not a specific car.** The actual car is assigned at pick-up (out of scope). |
| A2 | **Single location.** No one-way rentals. |
| A3 | **Limited fleet per category** (seeded: SEDAN 3, SUV 2, VAN 1, PICKUP_TRUCK 1). A category is available if fewer cars than that are booked for overlapping dates. |
| A4 | **Payment is out of scope.** The booking stores the quoted total amount. |
| A5 | **Rental days = return date − pick-up date.** 1 Mar → 3 Mar is 2 days; minimum 1 day; the return date is not charged. |
| A6 | A car returned on a date can be picked up by someone else **on the same date** (periods touching at the boundary don't overlap). |
| A7 | **Licence age is measured on the pick-up date.** Exactly 3 years on that date = no surcharge. |
| A8 | The surcharge is 10% of the **total** booking amount, so it applies **after** the VAN cleaning fee. |
| A9 | The licence must be valid for the **whole rental**: issued on or before the pick-up date and not expiring before the return date. The pick-up date can't be in the past. |
| A10 | **Modify re-prices at current rates.** The stored amount of an untouched booking never changes. |
| A11 | **Cancel and modify are allowed only before the pick-up date** (409 `BOOKING_ALREADY_STARTED` from that day on); no cancellation fee (none was specified). Repeating a cancel of an already-cancelled booking stays a no-op. |
| A12 | The user id comes from the caller (in production: the authenticated token, not the request body). |
| A13 | **A user has exactly one licence (1:1)**, and the user who books is the driver. Licence number, issue date and expiry are stored on `User`; there is no separate `License` entity. If additional drivers, several licences per person or licence verification were needed, `License` would become its own entity linked to a `Driver`. |
| A14 | **Security is out of scope for the exercise; the caller is trusted.** The `userId` is passed in the request. In production: the user comes from a validated **JWT** (never the body), every endpoint requires authentication, **authorization** checks that a caller only views / modifies / cancels **their own** bookings (403 otherwise), and **rate limiting** at the API gateway returns 429 Too Many Requests. |
| A15 | **Notifications are out of scope** (no booking confirmation, modification or cancellation emails / SMS). If needed: an `Observer` (e.g. `BookingListener.onReserved / onModified / onCancelled`) called by the service after each change and outside the locks, or events on a queue (Kafka) consumed by a notification service. |
| A16 | **Add-ons with a booking are out of scope** (extra equipment such as child seats or GPS, insurance, additional drivers). A booking is one vehicle type for one period. If needed: an `AddOn` entity (type, daily price) with a Booking 1 : N AddOn link, priced on top of the vehicle's strategy price before the licence surcharge. |

---

## 3. Key design decisions

| Decision | Why | Alternative rejected |
|---|---|---|
| **No `Vehicle` entity** | Bookings are by category (A1); a per-car entity would be unused | `Vehicle` with status: only needed when cars are assigned at pick-up |
| **Availability is computed, never stored** | `available = fleet count − overlapping active bookings`. Dates matter: a March booking must not block April. Cancel is just a status change | Decrementing a counter on the fleet: ignores dates, and cancel/modify must remember to undo it |
| **One `PricingStrategy` per category** | Each category has its own rule; a new category is a new class (Open/Closed) | One `calculate()` with `if/switch` on category |
| **Licence surcharge applied once, in `PriceCalculator`** | It applies to every category; writing it in 4 strategies would duplicate it | Surcharge inside each strategy |
| **Rates as rows (category, `RateKey`, value)** | A price change is a data update; a new kind of rate is a new key, not a new column per category | One column per rate (`base_price`, `cleaning_fee`, ...) can't express SEDAN's tier and grows with every rule |
| **Global rate rows with per-category override** | Surcharge values (3 years, 10%) apply to all; one category can still get its own | Surcharge values hard-coded in a class |
| **`BigDecimal` for money, rounded once at the end** | Exact decimal arithmetic; no rounding drift between steps | `double` |
| **Lock per category** | Check + insert must be atomic; SEDAN and VAN bookings never conflict, so they shouldn't wait for each other | One global lock / `synchronized reserve()`: correct but serialises everything |
| **Idempotency key on reserve** | Client retries / double clicks must not book two cars. Keys are **per user** (`userId:key`); the same key with a **different request** is refused (422); a retry returns the booking's **current** state (e.g. CANCELLED if cancelled since) | Rely on the client not retrying; replaying the original response (Stripe style) |
| **Relationships by id, not object references** | Mirrors the database (foreign keys); no two-sided object graph to keep in sync or lock, no JSON / `toString` cycles | `User.bookings` list + `Booking.user` reference |
| **Dates and mileage as plain fields on `Booking`** | Closest to the problem statement, easiest to read and explain; date rules live in `CarRentalService.validate()`, days are computed in `PriceCalculator` | `Trip` / `RentalPeriod` value objects: one place for date rules, but extra classes for this scope (extract one if date logic grows, e.g. time slots or time zones) |
| **Licence fields stay on `User`** | One user, one licence in this scope | Separate `License` entity: worth it only with additional drivers or licence verification |

---

## 4. Modelling

### 4.1 Entities (have an id, a lifecycle, a repository)

| Entity | Fields | Notes |
|---|---|---|
| `User` | id, name, email, address, dateOfBirth, licenseNumber, **licenseIssueDate**, licenseExpiryDate | `yearsLicensedOn(date)`, `hasValidLicenseOn(date)` |
| `Booking` | id, userId, vehicleType, **fromDate, toDate, dailyMileage**, totalAmount, status, **createdAt, updatedAt** (audit) | `modify(...)`, `cancel()`, `isActive()`, `overlaps(from, to)`; methods `synchronized` |
| `Fleet` | vehicleType, totalCount | how many cars of a category exist; never changes on booking |
| Rate (row) | vehicleType (or ALL), rateKey, value | stored through `RateRepository` |

### 4.2 Value objects (immutable records, compared by value)

| Value object | Fields | Why it exists |
|---|---|---|
| `RentalOption` | vehicleType, totalAmount | one row of the get-options result |

### 4.3 Enums
`VehicleType` (SEDAN, SUV, VAN, PICKUP_TRUCK) · `BookingStatus` (RESERVED, CANCELLED) ·
`RateKey` (DAILY_RATE, LONG_RENTAL_DAILY_RATE, LONG_RENTAL_MIN_DAYS, PER_MILE_RATE, CLEANING_FEE_PERCENT,
SURCHARGE_MIN_YEARS_LICENSED, SURCHARGE_PERCENT)

### 4.4 Relationships (cardinality)

Relationships are held **by id, like foreign keys**, not as object references: `Booking` stores `userId` and
`vehicleType`; `User` has no list of bookings. A user's bookings would be a repository query
(`findByUserId(userId)`, paginated), not a field.

| Relationship | Cardinality | In the code |
|---|---|---|
| User → Booking | **1 : N** (a booking belongs to exactly one user) | `Booking.userId` → `User.id` |
| VehicleType → Booking | **1 : N** (a booking is for exactly one type) | `Booking.vehicleType` |
| VehicleType → Fleet | **1 : 1** (one car count per type) | `FleetRepository.totalCount(type)` |
| VehicleType → Rate rows | **1 : N**, plus global rows for all types | `RateRepository.getRate(type, key)` (type row first, then global) |
| User → Licence | **1 : 1** (A13) | licence fields on `User` |

---

## 5. Pricing

```
days  = toDate − fromDate                                  return date not charged
total = strategy(category).price(days, dailyMileage)       category rule, incl. VAN cleaning fee
      + licenceSurcharge(total, category, driver, pickUp)  +SURCHARGE_PERCENT if licensed < SURCHARGE_MIN_YEARS
      → rounded to cents (HALF_UP), once
```

| Category | Strategy | Rates it reads |
|---|---|---|
| SEDAN | `SedanPricing` | DAILY_RATE 20, LONG_RENTAL_DAILY_RATE 15, LONG_RENTAL_MIN_DAYS 10 |
| VAN | `VanPricing` | DAILY_RATE 22, CLEANING_FEE_PERCENT 10 |
| SUV | `SuvPricing` | DAILY_RATE 15, PER_MILE_RATE 0.50 |
| PICKUP_TRUCK | `PickupTruckPricing` | DAILY_RATE 30 |
| all | `LicenseSurcharge` | SURCHARGE_MIN_YEARS_LICENSED 3, SURCHARGE_PERCENT 10 (global rows) |

`PriceCalculator` holds an `EnumMap<VehicleType, PricingStrategy>` built from all strategies (Spring injects the list),
picks the one for the category and applies the surcharge.

**Worked examples** (5 days, 100 miles/day): SEDAN $100 · VAN $121 · PICKUP $150 · SUV $325.
Same, driver licensed 2 years: $110 · $133.10 · $165 · $357.50.

**Adding a category** = 1 enum value + 1 strategy class + its rate rows + 1 fleet row. Nothing else changes.

---

## 6. API

### 6.1 Service (`CarRentalService`) and REST

| Operation | Service method | REST | Success | Errors |
|---|---|---|---|---|
| Reserve | `reserve(idempotencyKey, userId, type, from, to, dailyMileage)` | `POST /api/carrental/v1/bookings`, header `Idempotency-Key` | 201 + `BookingResponse` (a retry with the same key returns the same booking) | 400 invalid input / missing key, 404 user, 409 `VEHICLE_UNAVAILABLE`, 422 `IDEMPOTENCY_KEY_REUSED` |
| Modify | `modify(bookingId, type, from, to, dailyMileage)` | `PUT /api/carrental/v1/bookings/{id}` | 200 + `BookingResponse` | 400 invalid input, 404 booking, 409 `VEHICLE_UNAVAILABLE` / `BOOKING_CANCELLED` |
| Cancel | `cancel(bookingId)` | `DELETE /api/carrental/v1/bookings/{id}` | 200 + `BookingResponse` (status CANCELLED); repeating it returns 200 again | 404 booking |
| Get options | `getOptions(userId, from, to, dailyMileage)` | `GET /api/carrental/v1/rental-options?userId=&fromDate=&toDate=&dailyMileage=` | 200 + list of `RentalOptionResponse`, cheapest first | 400 invalid input, 404 user |
| (lookup) | `getBooking(bookingId)` | `GET /api/carrental/v1/bookings/{id}` | 200 + `BookingResponse` | 404 booking |
| (list) | `getBookings(userId)` | `GET /api/carrental/v1/bookings` (optional `?userId=`) | 200 + list of `BookingResponse`, newest first | — |

### 6.2 Errors

Every error has the same shape (RFC 7807 `ProblemDetail`) with a stable, machine-readable `code`:
```json
{ "status": 409, "title": "Conflict", "code": "VEHICLE_UNAVAILABLE",
  "detail": "No VAN available from 2027-03-02 to 2027-03-04", "instance": "/api/carrental/v1/bookings" }
```

| Code | HTTP | When |
|---|---|---|
| `INVALID_REQUEST` | 400 | a required field missing (`userId`, `vehicleType`, dates), return date not after pick-up, past pick-up date, negative mileage, missing `Idempotency-Key`, unknown vehicle type, malformed JSON |
| `LICENSE_NOT_VALID` | 400 | licence not valid for the whole rental (issued after pick-up, or expires before return) |
| `USER_NOT_FOUND` | 404 | unknown user id |
| `BOOKING_NOT_FOUND` | 404 | unknown booking id |
| `ENDPOINT_NOT_FOUND` | 404 | unknown URL |
| `METHOD_NOT_ALLOWED` | 405 | HTTP method not supported on that URL (e.g. PATCH) |
| `VEHICLE_UNAVAILABLE` | 409 | every car of that type is booked for overlapping dates |
| `BOOKING_CANCELLED` | 409 | modifying a cancelled booking |
| `BOOKING_ALREADY_STARTED` | 409 | modifying or cancelling once the pick-up date has arrived (A11) |
| `IDEMPOTENCY_KEY_REUSED` | 422 | the same `Idempotency-Key` sent with a different body (other dates, type or mileage) |
| `PRICING_NOT_CONFIGURED` | 500 | a rate row is missing: our configuration problem, not the client's |
| `INTERNAL_ERROR` | 500 | anything unexpected (a bug): generic message to the client, full stack trace in the log |

4xx = the request is wrong (don't retry unchanged), 5xx = our problem. The status comes from `ErrorCode`, so it is
decided in one place; `RestExceptionHandler` builds the body.

**How it flows:** the service only *throws* `CarRentalException(ErrorCode, message)`; nothing catches it in the
service or controller. Spring hands any exception a controller throws to `RestExceptionHandler`
(`@RestControllerAdvice`), which turns it into the response above. Required fields are checked in the service
(`requirePresent`), so a missing `userId` or `vehicleType` is a 400, never a `NullPointerException` / 500. A final
catch-all handler turns anything unexpected into 500 `INTERNAL_ERROR` without leaking internals, while Spring's own
4xx (unknown URL, wrong method, bad media type) keep their status.

### 6.3 Logging

SLF4J (Logback, via Spring Boot); level set in `application.properties` (`logging.level.com.carrental`).

| Where | Level | What |
|---|---|---|
| `BookingController` | INFO | every API call: one line when the request arrives (endpoint + key inputs), one when it completes (booking id, status, amount / number of options) |
| `CarRentalService` | INFO | every change: reserved (id, user, type, dates, mileage, amount), idempotent retry returning an existing booking, modified (new values and what it was before), cancelled / repeated cancel ignored |
| `CarRentalService` | DEBUG | get-options results |
| `RestExceptionHandler` | WARN | every refused request (4xx): method, URL, error code, message; one line, no stack trace |
| `RestExceptionHandler` | ERROR | every 5xx, with the stack trace |

Each failure is logged exactly once (in the handler), not again in the service. Example:
```
INFO  BookingController   : POST bookings: key k1, user ravi, VAN 2027-03-01 to 2027-03-05, 0 miles/day
INFO  CarRentalService    : Reserved BK-1001: user ravi, VAN 2027-03-01 to 2027-03-05, 0 miles/day, amount 96.80
INFO  BookingController   : POST bookings: BK-1001 RESERVED amount 96.80
INFO  CarRentalService    : Retry with idempotency key k1 for user ravi: returning existing booking BK-1001
WARN  RestExceptionHandler: POST /api/carrental/v1/bookings refused: VEHICLE_UNAVAILABLE No VAN available from 2027-03-02 to 2027-03-04
INFO  CarRentalService    : Modified BK-1001: SEDAN 2027-03-01 to 2027-03-06, 0 miles/day, amount 100.00 (was VAN 2027-03-01 to 2027-03-05, amount 96.80)
INFO  CarRentalService    : Cancelled BK-1001: user ravi, SEDAN 2027-03-01 to 2027-03-06
```
In production: JSON log format with a request / correlation id on every line, shipped to a central log store.

### 6.4 Flows

**Reserve**
1. Idempotency: `userId:key` already seen → same request: return the stored booking; different request
   (dates, type or mileage): 422 `IDEMPOTENCY_KEY_REUSED`.
2. Validate (user exists, dates valid and not in the past, licence valid until return) and price: **no lock**.
3. Lock the category → count overlapping active bookings → if `< fleet count`, save the booking → unlock.

**Modify**
1. Validate and re-price the new request: no lock.
2. Lock the old and new categories (one lock if same; **enum order** if different).
3. Booking still active? Available for the new period **excluding this booking**? → `booking.modify(...)`.

**Cancel**: `booking.cancel()` (status → CANCELLED). No category lock; a second cancel changes nothing.

**Get options**: validate → for each category that is available for the period → price → sort by amount, then category.

---

### 6.5 Frontend (React)

A thin client in `frontend/` (React 18 + Vite, plain `fetch`):

| Component | Does | API |
|---|---|---|
| `SearchForm` | user, pick-up / return date, daily mileage | `GET /rental-options` |
| `OptionsTable` | available cars with totals, cheapest first; **Reserve** per row | `POST /bookings` |
| `BookingDetails` | the selected booking; **Modify** (car, dates, mileage) and **Cancel** | `PUT` / `DELETE /bookings/{id}` |
| `BookingsTable` | every booking with its current status; click a row to open it | `GET /bookings` |

- **No business rules in the UI:** prices, availability and validation come from the backend; the UI shows the
  API's error `detail`.
- **Always current:** the bookings table reloads after every reserve / modify / cancel and polls every 5 seconds,
  so a cancel (or a change made elsewhere) shows without a page refresh. The selected booking is read from that
  list, so its details update too. (Polling keeps it simple; server-sent events or WebSockets would push changes.)
- **Idempotency:** one `Idempotency-Key` per booking intent (same search + same car); clicking Reserve twice
  returns the same booking, and a new search starts new keys. A ref guard blocks a double-click.
- `api.js` is the only file that knows URLs. The dev server proxies `/api` to the backend (one origin, no CORS).

## 7. Concurrency

| Shared state | Race | Protection |
|---|---|---|
| Bookings of one category | two users both see "1 car left" and both book | `ReentrantLock` per category around **count overlaps + save** |
| Two categories in a modify | SEDAN→VAN and VAN→SEDAN at once could deadlock | both locks taken in enum order, released in reverse |
| One booking | cancel and modify interleave | `Booking` methods `synchronized`; modify re-checks `isActive()` under the lock |
| Retried reserve | duplicate booking | `ConcurrentHashMap.computeIfAbsent(userId:key, ...)`: runs once per key; concurrent retries wait and get the same booking; a failed attempt stores nothing, so it can be retried |
| Reused key, different request | a client bug silently answered with an unrelated booking | the first request's fields are stored with the key; a mismatch is refused with 422 `IDEMPOTENCY_KEY_REUSED` |
| Repositories | concurrent reads/writes | `ConcurrentHashMap` |
| Get options | stale availability | acceptable: it's a quote; reserve re-checks under the lock |
| Booking ids | duplicates | `AtomicLong` |

---

## 8. UML

### 8.1 Class diagram

```mermaid
classDiagram
    direction LR

    class BookingController {
        +rentalOptions(userId, from, to, dailyMileage) List~RentalOptionResponse~
        +reserve(idempotencyKey, ReserveRequest) BookingResponse
        +get(bookingId) BookingResponse
        +modify(bookingId, ModifyRequest) BookingResponse
        +cancel(bookingId) BookingResponse
    }
    class BookingResponse {
        <<record DTO>>
        +from(booking) BookingResponse
    }
    class CarRentalException {
        -code : ErrorCode
    }
    class ErrorCode {
        <<enumeration>>
        INVALID_REQUEST 400
        LICENSE_NOT_VALID 400
        USER_NOT_FOUND 404
        BOOKING_NOT_FOUND 404
        VEHICLE_UNAVAILABLE 409
        BOOKING_CANCELLED 409
        IDEMPOTENCY_KEY_REUSED 422
        PRICING_NOT_CONFIGURED 500
    }

    class CarRentalService {
        -locks : lock per VehicleType
        -reservationsByKey : userId_key to request and Booking
        +reserve(idempotencyKey, userId, type, from, to, dailyMileage) Booking
        +modify(bookingId, type, from, to, dailyMileage) Booking
        +cancel(bookingId) Booking
        +getOptions(userId, from, to, dailyMileage) List~RentalOption~
        -isAvailable(type, fromDate, toDate, ignoreBookingId) boolean
    }

    class PriceCalculator {
        -strategies : strategy per VehicleType
        +totalAmount(type, fromDate, toDate, dailyMileage, user) BigDecimal
    }
    class PricingStrategy {
        <<interface>>
        +vehicleType() VehicleType
        +price(days, dailyMileage) BigDecimal
    }
    class SedanPricing
    class VanPricing
    class SuvPricing
    class PickupTruckPricing
    class LicenseSurcharge {
        +apply(amount, type, driver, pickUpDate) BigDecimal
    }

    class UserRepository {
        <<interface>>
        +findById(userId) Optional~User~
    }
    class BookingRepository {
        <<interface>>
        +save(booking)
        +findById(bookingId) Optional~Booking~
        +findActiveByVehicleType(type) List~Booking~
    }
    class FleetRepository {
        <<interface>>
        +totalCount(type) int
    }
    class RateRepository {
        <<interface>>
        +getRate(type, key) BigDecimal
        +saveRate(type, key, value)
        +saveGlobalRate(key, value)
    }

    class User {
        +id
        +licenseIssueDate
        +licenseExpiryDate
        +yearsLicensedOn(date) int
        +hasValidLicenseOn(date) boolean
    }
    class Booking {
        -id
        -userId
        -vehicleType
        -fromDate
        -toDate
        -dailyMileage
        -totalAmount
        -status
        +modify(type, fromDate, toDate, dailyMileage, amount)
        +cancel()
        +isActive() boolean
        +overlaps(from, to) boolean
    }
    class RentalOption {
        <<record>>
        +vehicleType
        +totalAmount
    }
    class Fleet {
        <<record>>
        +vehicleType
        +totalCount
    }
    class VehicleType {
        <<enumeration>>
        SEDAN
        SUV
        VAN
        PICKUP_TRUCK
    }
    class BookingStatus {
        <<enumeration>>
        RESERVED
        CANCELLED
    }

    BookingController --> CarRentalService
    BookingController ..> BookingResponse : maps to
    CarRentalService ..> CarRentalException : throws
    CarRentalException --> ErrorCode
    CarRentalService --> PriceCalculator
    CarRentalService --> UserRepository
    CarRentalService --> BookingRepository
    CarRentalService --> FleetRepository
    PriceCalculator --> PricingStrategy
    PriceCalculator --> LicenseSurcharge
    PricingStrategy <|.. SedanPricing
    PricingStrategy <|.. VanPricing
    PricingStrategy <|.. SuvPricing
    PricingStrategy <|.. PickupTruckPricing
    SedanPricing --> RateRepository
    VanPricing --> RateRepository
    SuvPricing --> RateRepository
    PickupTruckPricing --> RateRepository
    LicenseSurcharge --> RateRepository

    User "1" --> "*" Booking : makes (by userId)
    VehicleType "1" --> "*" Booking : booked as
    Booking --> BookingStatus
    VehicleType "1" --> "1" Fleet : count
    RentalOption --> VehicleType
```

---

## 9. Extensibility

| Change | What to touch |
|---|---|
| New category (e.g. CONVERTIBLE) | enum value, one `PricingStrategy` class, rate rows, fleet row |
| Change a price / surcharge | a rate row (data only) |
| Per-category surcharge | one override rate row for that category |
| Weekend / seasonal pricing | new `RateKey` or effective-dated rate rows |
| Multiple locations | `locationId` on `Fleet`, `Booking` and rate rows; lock per (location, category) |
| Payment | new step after reserve; booking already holds the amount to charge |
| Additional drivers / licence checks | extract `License` entity linked to a `Driver`; pricing takes the driver |
| Real database | `Jdbc*Repository` implementations; service code unchanged |

---

## 10. Production notes

- **Rates table**: `rate(vehicle_type NULL = all, rate_key, value NUMERIC(12,4), effective_from, effective_to, created_by)`,
  partial unique index on the current row, lookup "own category first, then global, as of date", cached in memory and
  refreshed on change.
- **Bookings table**: `booking(id, user_id FK, vehicle_type, from_date, to_date, daily_mileage, total_amount NUMERIC,
  status, idempotency_key, request_hash, created_at)`; index `(vehicle_type, status, from_date, to_date)` for the
  overlap count; `UNIQUE (user_id, idempotency_key)`.
- **Quote vs reserve**: rates may change between get options and reserve. Today reserve re-prices; a quote id holding
  the price for N minutes is the alternative.
- **Idempotency store**: today an in-memory map, so a retry that lands on another server instance isn't recognised.
  In production it is the `UNIQUE (user_id, idempotency_key)` column on `booking`, written in the same transaction,
  with keys expiring after ~24 h. That keeps every app server stateless.
- **Security** (A14): JWT authentication on every endpoint, ownership check on get / modify / cancel (403),
  rate limiting at the gateway (429).
