import math
from app.schemas.models import PredictionRequest, PredictionResponse


def forecast_attendance(req: PredictionRequest) -> PredictionResponse:
    conducted = max(0, req.total_conducted)
    attended = max(0, min(req.total_attended, conducted))
    remaining = max(0, req.remaining_lectures)
    threshold = req.required_percentage

    current_pct = round((attended * 100.0) / conducted, 2) if conducted > 0 else 100.0

    # Estimate ongoing attendance rate weighted by recent 14-day absence intensity
    recent_penalty = min(0.25, req.recent_absences_14d * 0.04 + req.consecutive_absences * 0.03)
    baseline_rate = (attended / conducted) if conducted > 0 else 1.0
    projected_rate = max(0.0, min(1.0, baseline_rate - recent_penalty))

    if conducted + remaining > 0:
        projected_attended = attended + remaining * projected_rate
        projected_pct = round((projected_attended * 100.0) / (conducted + remaining), 2)
    else:
        projected_pct = current_pct

    risk_score = 0
    if current_pct < threshold - 15:
        risk_score += 50
    elif current_pct < threshold:
        risk_score += 35
    elif current_pct < threshold + 5:
        risk_score += 15

    risk_score += min(25, req.recent_absences_14d * 8)
    risk_score += min(25, req.consecutive_absences * 8)
    risk_score = min(100, risk_score)

    if risk_score >= 70:
        risk_level = "CRITICAL"
    elif risk_score >= 45:
        risk_level = "HIGH"
    elif risk_score >= 25:
        risk_level = "MODERATE"
    else:
        risk_level = "LOW"

    factors: list[str] = []
    recommendations: list[str] = []

    if current_pct < threshold:
        factors.append(f"Current attendance ({current_pct:.1f}%) is below the required {threshold:.0f}% threshold.")
    elif current_pct < threshold + 5:
        factors.append(f"Current attendance ({current_pct:.1f}%) is within 5% of the minimum threshold.")
    else:
        factors.append(f"Current attendance ({current_pct:.1f}%) satisfies the {threshold:.0f}% requirement.")

    if req.recent_absences_14d > 0:
        factors.append(f"{req.recent_absences_14d} absence(s) recorded in the past 14 days.")
    if req.consecutive_absences >= 2:
        factors.append(f"{req.consecutive_absences} consecutive recent absence(s).")

    target = threshold / 100.0
    if current_pct < threshold and target < 1.0:
        needed = max(0, math.ceil((target * conducted - attended) / (1.0 - target)))
        if remaining > 0 and needed > remaining:
            recommendations.append(
                f"Reaching {threshold:.0f}% requires {needed} consecutive lectures, exceeding {remaining} remaining scheduled sessions. Check excuse eligibility or speak with faculty."
            )
        else:
            recommendations.append(
                f"Attend the next {needed} consecutive lecture(s) without absence to recover to {threshold:.0f}%."
            )
    else:
        recommendations.append("Maintain regular attendance to preserve your standing.")

    return PredictionResponse(
        projected_percentage=projected_pct,
        risk_score=risk_score,
        risk_level=risk_level,
        methodology="deterministic_forecast_v1",
        factors=factors,
        recommendations=recommendations,
    )
