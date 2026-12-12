package com.attendiq.assistant;

import com.attendiq.common.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/assistant")
public class AssistantController {

    private final AssistantService assistantService;

    public AssistantController(AssistantService assistantService) {
        this.assistantService = assistantService;
    }

    public record AskRequest(@NotBlank String question) {}

    @PostMapping("/ask")
    public ApiResponse<AssistantService.AssistantReply> ask(@Valid @RequestBody AskRequest req) {
        return ApiResponse.ok(assistantService.ask(req.question()));
    }
}
