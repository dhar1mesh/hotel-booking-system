package com.rupeek.hotelbooking.domain.model;

import com.rupeek.hotelbooking.domain.exception.ValidationException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.Objects;

/**
 * Immutable monetary value object normalized to two decimal places.
 */
public record Money(BigDecimal amount, Currency currency) implements Comparable<Money> {

    public static final Currency DEFAULT_CURRENCY = Currency.getInstance("INR");

    public Money {
        if (amount == null) {
            throw new ValidationException("Money amount must not be null");
        }
        if (currency == null) {
            throw new ValidationException("Currency must not be null");
        }
        amount = amount.setScale(2, RoundingMode.HALF_UP);
        if (amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new ValidationException("Money amount must not be negative: " + amount);
        }
    }

    public static Money of(BigDecimal amount, String currencyCode) {
        if (currencyCode == null || currencyCode.isBlank()) {
            return new Money(amount, DEFAULT_CURRENCY);
        }
        try {
            return new Money(amount, Currency.getInstance(currencyCode.trim().toUpperCase()));
        } catch (IllegalArgumentException ex) {
            throw new ValidationException("Unsupported currency code: " + currencyCode);
        }
    }

    public static Money inr(double amount) {
        return new Money(BigDecimal.valueOf(amount), DEFAULT_CURRENCY);
    }

    public static Money zero(Currency currency) {
        return new Money(BigDecimal.ZERO, currency);
    }

    public boolean isPositive() {
        return amount.compareTo(BigDecimal.ZERO) > 0;
    }

    public boolean isZero() {
        return amount.compareTo(BigDecimal.ZERO) == 0;
    }

    public Money add(Money other) {
        assertSameCurrency(other);
        return new Money(this.amount.add(other.amount), this.currency);
    }

    public Money subtract(Money other) {
        assertSameCurrency(other);
        BigDecimal result = this.amount.subtract(other.amount);
        if (result.compareTo(BigDecimal.ZERO) < 0) {
            throw new ValidationException("Resulting money amount cannot be negative: " + result);
        }
        return new Money(result, this.currency);
    }

    public Money multiply(int factor) {
        if (factor < 0) {
            throw new ValidationException("Multiplier must not be negative: " + factor);
        }
        return new Money(this.amount.multiply(BigDecimal.valueOf(factor)), this.currency);
    }

    public Money multiply(BigDecimal factor) {
        if (factor == null || factor.compareTo(BigDecimal.ZERO) < 0) {
            throw new ValidationException("Multiplier must be non-null and non-negative");
        }
        return new Money(this.amount.multiply(factor), this.currency);
    }

    public Money percentage(int percent) {
        if (percent < 0 || percent > 100) {
            throw new ValidationException("Percentage must be between 0 and 100: " + percent);
        }
        return new Money(
                this.amount.multiply(BigDecimal.valueOf(percent))
                        .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP),
                this.currency
        );
    }

    private void assertSameCurrency(Money other) {
        Objects.requireNonNull(other, "Other money must not be null");
        if (!this.currency.equals(other.currency)) {
            throw new ValidationException("Currency mismatch: %s vs %s".formatted(this.currency, other.currency));
        }
    }

    @Override
    public int compareTo(Money other) {
        assertSameCurrency(other);
        return this.amount.compareTo(other.amount);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Money other)) return false;
        return this.currency.equals(other.currency) && this.amount.compareTo(other.amount) == 0;
    }

    @Override
    public int hashCode() {
        return Objects.hash(amount.stripTrailingZeros(), currency);
    }
}
