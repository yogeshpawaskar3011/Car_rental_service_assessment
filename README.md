# Car rental service (assessment)

Reserve, modify and cancel a car of a given type, and get priced options for all available types.
Run `CarRentalApplication` (port 8081, users `ravi` and `priya` seeded), `CarRentalDemo` for a walkthrough of every API,
or `mvn test` (36 tests). Try the API with the curl commands in [Try it](#try-it).

## How to run

**Prerequisites:** Java 21 and Maven (IntelliJ includes both).

**1. Start the application**
- **IntelliJ:** File → Open → select this folder's `pom.xml` → Open as Project. Wait for Maven to load, then open
  `src/main/java/com/carrental/CarRentalApplication.java` and click the green ▶ next to `main`.
- **Terminal:** in this folder run `mvn spring-boot:run`.
- **Or as a jar:** `mvn package` then `java -jar target/car-rental-service-assessment-0.0.1-SNAPSHOT.jar`.

The app is ready when the log shows `Started CarRentalApplication`. It runs on **port 8081**
(change `server.port` in `src/main/resources/application.properties`, or start with `--server.port=8082`).

**2. Check it responds**
```bash
curl "http://localhost:8081/api/carrental/v1/rental-options?userId=ravi&fromDate=2027-03-01&toDate=2027-03-03&dailyMileage=0"
```
You should get a JSON list of 4 vehicle types with prices.

**3. Try the APIs**, in order, with the commands in [Try it](#try-it):
options → reserve → get → modify → cancel, then the error cases.
- **curl:** paste a command into a terminal.
- **Postman:** Import → Raw text → paste one command (each is on a single line) → Send.
  For GET you can also just paste the URL into a new request.

**4. Run the tests:** `mvn test` (36 tests: pricing, reserve with concurrency and idempotency, modify / cancel / options).
In IntelliJ: right-click `src/test/java` → Run 'All Tests'.

**5. Without starting the server** (plain Java, no Spring):
- `CarRentalDemo.java`: every API in one run: options, reserve (idempotent retry, reused key, sold out),
  get booking, modify (dates, type change, refused), rate change, cancel (twice), cancel freeing a car for
  a new booking, validation errors and a
  20-thread race for 3 sedans.
- `PricingDemo.java`: price table for every vehicle type, experienced vs new driver.

**Good to know**
- Data lives in memory: restarting the app clears all bookings, and ids start again at `BK-1001`.
- Seeded on start: users `ravi` and `priya`, the fleet and all rates. No bookings.
- To stop the app: the red ■ in IntelliJ, or Ctrl+C in the terminal.

## Frontend (React)

A small React app in `frontend/` (Vite, plain `fetch`, no extra libraries) that uses the REST API:
get options → reserve → modify / cancel, and a table of all bookings at the bottom that updates by itself
(after every action and every 5 seconds).

**Prerequisite:** Node.js 18+ (`brew install node` on macOS; check with `node -v`).

1. Start the backend first (see "How to run"); it must be on port 8081.
2. In a second terminal:
   ```bash
   cd frontend
   npm install      # first time only
   npm run dev
   ```
3. Open http://localhost:5173

The Vite dev server forwards `/api` to `http://localhost:8081`, so no CORS configuration is needed.
All pricing, availability and validation happen in the backend; the UI shows the result or the error message
(`detail` and `code` from the API).

## Public API (`CarRentalService`)

| Method | REST | What it does |
|---|---|---|
| `reserve(idempotencyKey, userId, type, from, to, dailyMileage)` | `POST /api/carrental/v1/bookings` + `Idempotency-Key` header | validate, price, then under the type's lock: check availability and save |
| `modify(bookingId, type, from, to, dailyMileage)` | `PUT /api/carrental/v1/bookings/{id}` | re-validate, re-price, re-check availability (ignoring itself), update |
| `cancel(bookingId)` | `DELETE /api/carrental/v1/bookings/{id}` | status -> CANCELLED (kept for history); a second cancel is a no-op |
| `getOptions(userId, from, to, dailyMileage)` | `GET /api/carrental/v1/rental-options?userId=&fromDate=&toDate=&dailyMileage=` | available types with their price for this user, cheapest first |
| `getBookings(userId)` | `GET /api/carrental/v1/bookings` (optional `?userId=`) | all bookings with current status, newest first (used by the UI's bookings table) |

Errors return HTTP 400 / 404 / 405 / 409 / 422 / 500 with a machine-readable `code` (`ErrorCode`), e.g.
`{"status":409,"code":"VEHICLE_UNAVAILABLE","detail":"No VAN available ..."}`. Responses are DTOs
(`BookingResponse`, `RentalOptionResponse`), not the models. Security is out of scope (see DESIGN.md A14).

Logging: every reserve / modify / cancel at INFO, every refused request at WARN (one line), 5xx at ERROR with the
stack trace (see DESIGN.md 6.3).

## Availability and concurrency

- `available = fleet.totalCount(type) - active bookings of that type overlapping the period`. The fleet count
  never changes on booking, so cancel is just a status change and other dates are never blocked.
- Check + save must be atomic, so it runs under a `ReentrantLock` **per vehicle type** (a SEDAN booking never waits
  for a VAN booking). Validation and pricing run before the lock.
- Modify to another type takes both types' locks in enum order, so two opposite modifications can't deadlock.
- Cancel needs no type lock: freeing a car can't overbook. `Booking`'s methods are synchronized so a cancel and a
  modify of the same booking can't interleave.
- Get options reads without locks: it's a quote; reserve re-checks under the lock.
- Reserve is idempotent (`computeIfAbsent` on `userId:key`); the same key with a different request is refused
  with 422 `IDEMPOTENCY_KEY_REUSED`. Modify and cancel are naturally idempotent.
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

## Try it

Start `CarRentalApplication`, then run these in order. Each command is on one line, so it also works with
Postman's **Import → Raw text**. On a fresh start the first booking is `BK-1001`.

- Seeded users: `ravi` (licensed 2015) and `priya` (licensed 2025, pays the 10% surcharge).
- Fleet: SEDAN 3, SUV 2, VAN 1, PICKUP_TRUCK 1. Bookings start empty and live in memory (a restart clears them).
- Use a **new** `Idempotency-Key` for every new booking; resending the same key is treated as a retry.
- Add `-i` to any command to see the HTTP status.

**1. Get rental options** (priya, 5 days, 100 miles/day, cheapest first)
```bash
curl "http://localhost:8081/api/carrental/v1/rental-options?userId=priya&fromDate=2027-03-01&toDate=2027-03-06&dailyMileage=100"
```
Expected: SEDAN 110.00, VAN 133.10, PICKUP_TRUCK 165.00, SUV 357.50.

**2. Reserve** (run it twice: the second call returns the same booking)
```bash
curl -X POST "http://localhost:8081/api/carrental/v1/bookings" -H "Content-Type: application/json" -H "Idempotency-Key: click-001" -d "{\"userId\":\"priya\",\"vehicleType\":\"VAN\",\"fromDate\":\"2027-03-01\",\"toDate\":\"2027-03-06\",\"dailyMileage\":100}"
```
Expected: 201, `BK-1001`, totalAmount 133.10.

**3. Get the booking**
```bash
curl "http://localhost:8081/api/carrental/v1/bookings/BK-1001"
```

**4. Modify** (PUT replaces type, dates and mileage)
```bash
curl -X PUT "http://localhost:8081/api/carrental/v1/bookings/BK-1001" -H "Content-Type: application/json" -d "{\"vehicleType\":\"SEDAN\",\"fromDate\":\"2027-03-01\",\"toDate\":\"2027-03-13\",\"dailyMileage\":0}"
```
Expected: totalAmount 198.00 (12 days x $15 long-rental rate + 10% surcharge).

**5. Cancel** (run it twice: still 200 and CANCELLED)
```bash
curl -X DELETE "http://localhost:8081/api/carrental/v1/bookings/BK-1001"
```

### Error cases

**409 `VEHICLE_UNAVAILABLE`**: book the only VAN, then the same dates with a new key
```bash
curl -X POST "http://localhost:8081/api/carrental/v1/bookings" -H "Content-Type: application/json" -H "Idempotency-Key: van-a" -d "{\"userId\":\"ravi\",\"vehicleType\":\"VAN\",\"fromDate\":\"2027-04-01\",\"toDate\":\"2027-04-05\",\"dailyMileage\":0}"
curl -X POST "http://localhost:8081/api/carrental/v1/bookings" -H "Content-Type: application/json" -H "Idempotency-Key: van-b" -d "{\"userId\":\"priya\",\"vehicleType\":\"VAN\",\"fromDate\":\"2027-04-02\",\"toDate\":\"2027-04-04\",\"dailyMileage\":0}"
```

**422 `IDEMPOTENCY_KEY_REUSED`**: reuse `van-a` with different dates
```bash
curl -X POST "http://localhost:8081/api/carrental/v1/bookings" -H "Content-Type: application/json" -H "Idempotency-Key: van-a" -d "{\"userId\":\"ravi\",\"vehicleType\":\"VAN\",\"fromDate\":\"2027-04-02\",\"toDate\":\"2027-04-05\",\"dailyMileage\":0}"
```

**409 `BOOKING_CANCELLED`**: modify the booking cancelled in step 5
```bash
curl -X PUT "http://localhost:8081/api/carrental/v1/bookings/BK-1001" -H "Content-Type: application/json" -d "{\"vehicleType\":\"SEDAN\",\"fromDate\":\"2027-03-01\",\"toDate\":\"2027-03-05\",\"dailyMileage\":0}"
```

**400 `INVALID_REQUEST`**: return date before pick-up
```bash
curl -X POST "http://localhost:8081/api/carrental/v1/bookings" -H "Content-Type: application/json" -H "Idempotency-Key: bad-1" -d "{\"userId\":\"ravi\",\"vehicleType\":\"SUV\",\"fromDate\":\"2027-03-05\",\"toDate\":\"2027-03-01\",\"dailyMileage\":0}"
```

**400 `INVALID_REQUEST`**: missing `Idempotency-Key` header
```bash
curl -X POST "http://localhost:8081/api/carrental/v1/bookings" -H "Content-Type: application/json" -d "{\"userId\":\"ravi\",\"vehicleType\":\"SUV\",\"fromDate\":\"2027-03-01\",\"toDate\":\"2027-03-02\",\"dailyMileage\":0}"
```

**List all bookings** (newest first; add `?userId=priya` to filter)
```bash
curl "http://localhost:8081/api/carrental/v1/bookings"
```

**404 `USER_NOT_FOUND`** and **404 `BOOKING_NOT_FOUND`**
```bash
curl "http://localhost:8081/api/carrental/v1/rental-options?userId=nobody&fromDate=2027-03-01&toDate=2027-03-03&dailyMileage=0"
curl "http://localhost:8081/api/carrental/v1/bookings/BK-404"
```
