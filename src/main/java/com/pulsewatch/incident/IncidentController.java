package com.pulsewatch.incident;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class IncidentController {

    private final IncidentService service;

    IncidentController(IncidentService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/incidents")
    List<IncidentResponse> list(
            @RequestParam(defaultValue = "false") boolean openOnly,
            @RequestParam(defaultValue = "50") @Min(1) @Max(500) int limit) {
        return service.list(openOnly, limit);
    }
}
