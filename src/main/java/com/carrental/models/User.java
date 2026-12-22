package com.carrental.models;

import java.time.LocalDate;
import java.time.Period;

public record User(String id, String name, String email, String address, LocalDate dateOfBirth,
                   String licenseNumber, LocalDate licenseIssueDate, LocalDate licenseExpiryDate) {

    /** Full years the user has held a licence on the given date. */
    public int yearsLicensedOn(LocalDate date) {
        return Period.between(licenseIssueDate, date).getYears();
    }

    /** Licensed for the whole rental: issued on or before pick-up, not expiring before the return date. */
    public boolean hasValidLicenseFor(LocalDate fromDate, LocalDate toDate) {
        return !licenseIssueDate.isAfter(fromDate) && !toDate.isAfter(licenseExpiryDate);
    }
}
