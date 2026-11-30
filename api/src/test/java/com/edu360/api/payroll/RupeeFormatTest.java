package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RupeeFormatTest {
    @Test
    @DisplayName("Rupee formatting uses Indian digit grouping and whole-rupee HALF_UP rounding")
    void formatsWholeRupeesForIndianInstitutions() {
        assertEquals("₹1,23,456",RupeeFormat.format(new BigDecimal("123456.40")));
        assertEquals("₹1,23,457",RupeeFormat.format(new BigDecimal("123456.50")));
        assertEquals("INR 1,23,457",RupeeFormat.formatForPdf(new BigDecimal("123456.50")));
    }
}
