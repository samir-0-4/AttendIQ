package com.attendiq.attendance;

import com.attendiq.common.BusinessException;
import org.springframework.stereotype.Service;

@Service
public class CalculatorService {

    public record CalculatorResult(
            int totalConducted,
            int totalAttended,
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

    public CalculatorResult calculate(int totalConducted, int totalAttended, double requiredPercentage, int remainingScheduled) {
        if (totalConducted < 0 || totalAttended < 0 || remainingScheduled < 0) {
            throw new BusinessException("Lecture counts cannot be negative.");
        }
        if (totalAttended > totalConducted) {
            throw new BusinessException("Attended lectures cannot exceed conducted lectures.");
        }
        if (requiredPercentage <= 0 || requiredPercentage > 100) {
            throw new BusinessException("Required percentage must be between 0 (exclusive) and 100.");
        }

        double currentPct = totalConducted == 0
                ? 100.0
                : round2((totalAttended * 100.0) / totalConducted);
        double target = requiredPercentage / 100.0;
        double maxAchievable = (totalConducted + remainingScheduled) == 0
                ? 100.0
                : round2(((totalAttended + remainingScheduled) * 100.0) / (totalConducted + remainingScheduled));

        boolean targetMet = totalConducted > 0 && currentPct >= requiredPercentage;

        int consecutiveRequired;
        if (target >= 1.0) {
            // 100% target cannot be recovered if even 1 lecture was missed
            consecutiveRequired = (totalAttended == totalConducted) ? 0 : Integer.MAX_VALUE;
        } else {
            double raw = (target * totalConducted - totalAttended) / (1.0 - target);
            consecutiveRequired = Math.max(0, (int) Math.ceil(raw));
        }

        int maxMissable = 0;
        if (target > 0 && totalConducted > 0 && currentPct >= requiredPercentage) {
            double rawMiss = (totalAttended - target * totalConducted) / target;
            maxMissable = Math.max(0, (int) Math.floor(rawMiss));
            if (remainingScheduled > 0) {
                maxMissable = Math.min(maxMissable, remainingScheduled);
            }
        }

        boolean achievable;
        if (target >= 1.0) {
            achievable = totalAttended == totalConducted;
        } else if (remainingScheduled == 0 && totalConducted > 0) {
            achievable = currentPct >= requiredPercentage;
        } else {
            achievable = maxAchievable >= requiredPercentage;
        }

        String summary;
        if (totalConducted == 0) {
            summary = "No lectures conducted yet. Attend upcoming classes to build your record.";
        } else if (target >= 1.0 && totalAttended < totalConducted) {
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
                consecutiveRequired == Integer.MAX_VALUE ? -1 : consecutiveRequired,
                maxMissable,
                maxAchievable,
                targetMet,
                achievable,
                summary
        );
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
