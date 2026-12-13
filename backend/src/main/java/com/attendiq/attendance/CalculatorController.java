package com.attendiq.attendance;

import com.attendiq.common.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/calculator")
public class CalculatorController {

    private final CalculatorService calculatorService;

    public CalculatorController(CalculatorService calculatorService) {
        this.calculatorService = calculatorService;
    }

    public record CalculatorRequest(
            @Min(0) int totalConducted,
            @DecimalMin("0") double totalAttended,
            @DecimalMin("1.0") @DecimalMax("100.0") double requiredPercentage,
            @Min(0) int remainingScheduled
    ) {}

    @PostMapping("/attendance")
    public ApiResponse<CalculatorService.CalculatorResult> calculate(@Valid @RequestBody CalculatorRequest req) {
        return ApiResponse.ok(calculatorService.calculate(
                req.totalConducted(), req.totalAttended(), req.requiredPercentage(), req.remainingScheduled()));
    }
}
