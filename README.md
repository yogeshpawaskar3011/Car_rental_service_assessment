# Car rental service (assessment)

Reserve, modify and cancel a car of a given type, and get priced options for all available types.
Run `CarRentalApplication` (port 8081, users `ravi` and `priya` seeded), `PricingDemo` for a price table,
or `mvn test` (27 tests).

## Public API (`CarRentalService`)

| Method | REST | What it does |
|---|---|---|
| `reserve(idempotencyKey, userId, type, from, to, dailyMileage)` | `POST /api/carrental/v1/bookings` + `Idempotency-Key` header | validate, price, then under the type's lock: check availability and save |
| `modify(bookingId, type, from, to, dailyMileage)` | `PUT /api/carrental/v1/bookings/{id}` | re-validate, re-price, re-check availability (ignoring itself), update |
| `cancel(bookingId)` | `DELETE /api/carrental/v1/bookings/{id}` | status -> CANCELLED (kept for history); a second cancel is a no-op |
| `getOptions(userId, from, to, dailyMileage)` | `GET /api/carrental/v1/rental-options?userId=&fromDate=&toDate=&dailyMileage=` | available types with their price for this user, cheapest first |

Errors return HTTP 400 / 404 / 409 / 500 with a machine-readable `code` (`ErrorCode`), e.g.
`{"status":409,"code":"VEHICLE_UNAVAILABLE","detail":"No VAN available ..."}`. Responses are DTOs
(`BookingResponse`, `RentalOptionResponse`), not the models. Security is out of scope (see DESIGN.md A14).

## Availability and concurrency

- `available = fleet.totalCount(type) - active bookings of that type overlapping the period`. The fleet count
  never changes on booking, so cancel is just a status change and other dates are never blocked.
- Check + save must be atomic, so it runs under a `ReentrantLock` **per vehicle type** (a SEDAN booking never waits
  for a VAN booking). Validation and pricing run before the lock.
- Modify to another type takes both types' locks in enum order, so two opposite modifications can't deadlock.
- Cancel needs no type lock: freeing a car can't overbook. `Booking`'s methods are synchronized so a cancel and a
  modify of the same booking can't interleave.
- Get options reads without locks: it's a quote; reserve re-checks under the lock.
- Reserve is idempotent (`computeIfAbsent` on `userId:key`); modify and cancel are naturally idempotent.
- Several servers: `SELECT ... FROM fleet WHERE vehicle_type = ? FOR UPDATE`, count overlaps, insert, in one
  transaction; idempotency = `UNIQUE (user_id, idempotency_key)` on bookings.

## Decisions

- **Bookings are by vehicle type**, not by a specific car, so there is no `Vehicle` entity.
  `Fleet` holds how many cars of each type exist; a type is available for a period if fewer than that
  many active bookings overlap it.
- **Single location** for now.
- **Rental days** = return date - pick-up date (1 Mar to 3 Mar = 2 days). The return date isn't charged,
  so a car returned on the 3rd can be picked up by someone else on the 3rd.
- **Money** is `BigDecimal`, rounded to cents once, at the end.
- **Payment** is out of scope; the booking stores the amount that was quoted.

## Pricing

```
total = strategy(vehicle type).price(days, dailyMileage)   per-type rule, incl. the VAN cleaning fee
      + licence surcharge (10% of that total)    if licensed < 3 years on the pick-up date (both values in the rates table)
```

| Type | Rule | Class |
|---|---|---|
| SEDAN | $20/day; $15/day if 10+ days | `SedanPricing` |
| VAN | $22/day + 10% cleaning fee | `VanPricing` |
| SUV | $15/day + $0.50/mile (daily mileage x days) | `SuvPricing` |
| PICKUP_TRUCK | $30/day | `PickupTruckPricing` |

- One `PricingStrategy` per type; `PriceCalculator` picks it by type and applies `LicenseSurcharge` once,
  so the surcharge isn't repeated in every strategy.
- Strategies take `price(days, dailyMileage)` and read only the rates they need.
- Rates are rows of (vehicle type, `RateKey`, value) in `RateRepository`. Changing a price is a data update;
  a new kind of rate is a new `RateKey`, not a new column for every vehicle type.
- Values for every type (the licence surcharge's 3 years and 10%) are **global** rows. A lookup uses the type's
  own row first, then the global one, so one type can get its own surcharge with a single extra row.
- Adding a vehicle type = one enum value, one strategy class, its rate rows and a `Fleet` row.

## Models

| Model | Fields |
|---|---|
| `User` | id, name, email, address, date of birth, licence number, **licence issue date**, licence expiry |
| `Booking` | id, userId, vehicle type, from date, to date, daily mileage, total amount, status (RESERVED / CANCELLED); `overlaps(from, to)` |
| `Fleet` | vehicle type, total count |
| `RentalOption` | vehicle type, total amount (one row of Get options) |

User 1 - N Booking. Booking N - 1 vehicle type (`Fleet` row).
