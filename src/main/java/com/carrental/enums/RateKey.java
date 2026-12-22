package com.carrental.enums;

/**
 * Names of the rate values a vehicle type can have. Rates are stored as (vehicle type, key, value),
 * so a new pricing rule only needs a new key, not a new column for every vehicle type.
 */
public enum RateKey {
    DAILY_RATE,
    LONG_RENTAL_DAILY_RATE,     // SEDAN: cheaper daily rate for long bookings
    LONG_RENTAL_MIN_DAYS,       // SEDAN: bookings of at least this many days get the long rental rate
    PER_MILE_RATE,              // SUV
    CLEANING_FEE_PERCENT,       // VAN: percent of the booking amount
    SURCHARGE_MIN_YEARS_LICENSED, // global: drivers licensed for fewer years pay the surcharge
    SURCHARGE_PERCENT           // global: percent of the total booking amount
}
