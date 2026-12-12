package com.attendiq;

import com.attendiq.attendance.CalculatorService;
import com.attendiq.report.ReportService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CalculatorAndSecurityUnitTest {

    private final CalculatorService calculatorService = new CalculatorService();

    @Test
    void calculatorHandlesExactRecoveryFormulaAndEdgeCases() {
        // 15/20 = 75% -> target 75% already met
        var met = calculatorService.calculate(20, 15, 75.0, 10);
        assertTrue(met.targetMet());
        assertTrue(met.achievable());
        assertEquals(0, met.consecutiveRequiredToReachTarget());
        assertEquals(0, met.maxCanMissWhileStayingAboveTarget());

        // 10/20 = 50% -> to reach 75%, ceil((0.75*20 - 10)/0.25) = ceil(5 / 0.25) = 20 consecutive
        var recover = calculatorService.calculate(20, 10, 75.0, 25);
        assertFalse(recover.targetMet());
        assertTrue(recover.achievable());
        assertEquals(20, recover.consecutiveRequiredToReachTarget());

        // 10/20 with only 10 remaining -> max achievable = 20/30 = 66.67% -> not achievable
        var impossible = calculatorService.calculate(20, 10, 75.0, 10);
        assertFalse(impossible.achievable());
        assertEquals(66.67, impossible.maxAchievablePercentage());

        // 0 conducted lectures
        var zero = calculatorService.calculate(0, 0, 75.0, 15);
        assertTrue(zero.achievable());
        assertEquals(100.0, zero.currentPercentage());

        // 100% target after missing one class
        var hundred = calculatorService.calculate(10, 9, 100.0, 10);
        assertFalse(hundred.achievable());
        assertEquals(-1, hundred.consecutiveRequiredToReachTarget());
    }

    @Test
    void spreadsheetFormulaInjectionIsSanitized() {
        assertEquals("'=CMD()", ReportService.sanitizeFormula("=CMD()"));
        assertEquals("'+1+1", ReportService.sanitizeFormula("+1+1"));
        assertEquals("'-2+3", ReportService.sanitizeFormula("-2+3"));
        assertEquals("'@SUM(A1)", ReportService.sanitizeFormula("@SUM(A1)"));
        assertEquals("Normal Name", ReportService.sanitizeFormula("Normal Name"));
    }
}
