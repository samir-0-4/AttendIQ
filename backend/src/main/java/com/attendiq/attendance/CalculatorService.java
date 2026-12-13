package com.attendiq.attendance;

import com.attendiq.common.BusinessException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Service
public class CalculatorService {

    public record CalculatorResult(
            int totalConducted,
            double totalAttended,
            double requiredPercentage,
            int remainingScheduled,
            double currentPercentage,
            int consecutiveRequiredToReachTarget,
            int maxCanMissWhileStayingAboveTarget,
            double maxAchievablePercentage,
            boolean targetMet,
            boolean achievable,
            String summaryMessage
    ) {}

    public CalculatorResult calculate(int totalConducted, double totalAttended, double requiredPercentage, int remainingScheduled) {
        if (totalConducted < 0 || !Double.isFinite(totalAttended) || totalAttended < 0 || remainingScheduled < 0) {
            throw new BusinessException("Lecture counts cannot be negative.");
        }
        if (totalAttended > totalConducted) {
            throw new BusinessException("Attended lectures cannot exceed conducted lectures.");
        }
        if (!Double.isFinite(requiredPercentage) || requiredPercentage <= 0 || requiredPercentage > 100) {
            throw new BusinessException("Required percentage must be between 0 (exclusive) and 100.");
        }

        long maxConducted = (long) totalConducted + remainingScheduled;
        double currentPct = AttendanceCalculation.percentage(totalAttended, totalConducted);
        double maxAchievable = AttendanceCalculation.percentage(totalAttended + remainingScheduled, maxConducted);
        BigDecimal credit = BigDecimal.valueOf(totalAttended);
        BigDecimal target = BigDecimal.valueOf(requiredPercentage).movePointLeft(2);
        BigDecimal gap = target.multiply(BigDecimal.valueOf(totalConducted)).subtract(credit);
        boolean targetMet = totalConducted > 0 && gap.signum() <= 0;

        int consecutiveRequired;
        if (gap.signum() <= 0) {
            consecutiveRequired = 0;
        } else if (target.compareTo(BigDecimal.ONE) == 0) {
            consecutiveRequired = -1;
        } else {
            consecutiveRequired = gap.divide(BigDecimal.ONE.subtract(target), 0, RoundingMode.CEILING)
                    .min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValueExact();
        }

        int maxMissable = targetMet
                ? gap.negate().divide(target, 0, RoundingMode.FLOOR).min(BigDecimal.valueOf(remainingScheduled)).intValueExact()
                : 0;
        boolean achievable = maxConducted > 0 && credit.add(BigDecimal.valueOf(remainingScheduled))
                .compareTo(target.multiply(BigDecimal.valueOf(maxConducted))) >= 0;

        String summary;
        if (totalConducted == 0) {
            summary = "No lectures conducted yet. Attend upcoming classes to build your record.";
        } else if (consecutiveRequired < 0) {
            summary = "A 100% target cannot be reached mathematically after missing a lecture.";
        } else if (targetMet) {
            summary = "Target met (" + currentPct + "%). You can miss up to " + maxMissable
                    + " upcoming lecture(s) while staying at or above " + requiredPercentage + "%.";
        } else if (!achievable) {
            summary = "Target of " + requiredPercentage + "% is not mathematically reachable with "
                    + remainingScheduled + " remaining lecture(s) (max achievable: " + maxAchievable + "%).";
        } else {
            summary = "Attend " + consecutiveRequired + " consecutive lecture(s) without absence to reach "
                    + requiredPercentage + "%.";
        }

        return new CalculatorResult(
                totalConducted,
                totalAttended,
                requiredPercentage,
                remainingScheduled,
                currentPct,
                consecutiveRequired,
                maxMissable,
                maxAchievable,
                targetMet,
                achievable,
                summary
        );
    }

}
