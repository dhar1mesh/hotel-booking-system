package com.rupeek.hotelbooking.domain.model;

import com.rupeek.hotelbooking.domain.exception.ValidationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DateRangeAndMoneyTest {

    @Test
    void halfOpenDateRangesAllowBackToBackStaysWithoutOverlap() {
        DateRange stayA = new DateRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12));
        DateRange stayB = new DateRange(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 15));

        assertThat(stayA.nights()).isEqualTo(2);
        assertThat(stayB.nights()).isEqualTo(3);
        assertThat(stayA.overlaps(stayB)).isFalse();
        assertThat(stayB.overlaps(stayA)).isFalse();
    }

    @Test
    void overlappingDateRangesAreDetected() {
        DateRange stayA = new DateRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 13));
        DateRange stayB = new DateRange(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 15));
        DateRange enclosed = new DateRange(LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 12));

        assertThat(stayA.overlaps(stayB)).isTrue();
        assertThat(stayA.overlaps(enclosed)).isTrue();
    }

    @Test
    void invalidDateRangesThrowValidationException() {
        LocalDate d = LocalDate.of(2026, 12, 10);
        assertThatThrownBy(() -> new DateRange(d, d))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> new DateRange(d.plusDays(2), d))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void moneyNormalizesScaleAndGuardsCurrencyMismatch() {
        Money a = Money.of(new BigDecimal("100.0"), "inr");
        Money b = Money.of(new BigDecimal("100.00"), "INR");
        assertThat(a).isEqualTo(b);
        assertThat(a.percentage(50)).isEqualTo(Money.inr(50));

        Money usd = new Money(BigDecimal.TEN, Currency.getInstance("USD"));
        assertThatThrownBy(() -> a.add(usd)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> Money.inr(-1)).isInstanceOf(ValidationException.class);
    }
}
