package com.carrental;

import com.carrental.enums.VehicleType;
import com.carrental.models.User;
import com.carrental.pricing.LicenseSurcharge;
import com.carrental.pricing.PickupTruckPricing;
import com.carrental.pricing.PriceCalculator;
import com.carrental.pricing.SedanPricing;
import com.carrental.pricing.SuvPricing;
import com.carrental.pricing.VanPricing;
import com.carrental.repository.InMemoryRateRepository;
import java.time.LocalDate;
import java.util.List;

// Plain Java, no Spring: prices for each vehicle type for an experienced and a new driver.
public class PricingDemo {

    public static void main(String[] args) {
        InMemoryRateRepository rates = new InMemoryRateRepository();
        PriceCalculator calculator = new PriceCalculator(
            List.of(new SedanPricing(rates), new VanPricing(rates), new SuvPricing(rates), new PickupTruckPricing(rates)),
            new LicenseSurcharge(rates));

        User experienced = driver("Ravi", LocalDate.of(2015, 6, 1));
        User newDriver = driver("Priya", LocalDate.of(2025, 1, 15));

        for (int days : new int[] {5, 12}) {
            LocalDate from = LocalDate.of(2027, 3, 1);
            LocalDate to = from.plusDays(days);
            System.out.println(days + " days, 100 miles/day:");
            for (VehicleType type : VehicleType.values()) {
                System.out.printf("  %-13s licensed 10+ years $%-8s licensed 2 years $%s%n", type,
                    calculator.totalAmount(type, from, to, 100, experienced), calculator.totalAmount(type, from, to, 100, newDriver));
            }
        }
    }

    private static User driver(String name, LocalDate licenseIssued) {
        return new User(name.toLowerCase(), name, name.toLowerCase() + "@mail.com", "Pune",
            LocalDate.of(1995, 1, 1), "DL-" + name, licenseIssued, licenseIssued.plusYears(20));
    }
}
