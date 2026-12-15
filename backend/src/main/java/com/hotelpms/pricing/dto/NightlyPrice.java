package com.hotelpms.pricing.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record NightlyPrice(LocalDate date, BigDecimal nightlyRate, BigDecimal deltaAmount) {
    public static NightlyPrice of(LocalDate date, BigDecimal rate, BigDecimal base) {
        return new NightlyPrice(date, rate, rate.subtract(base));
    }
}
