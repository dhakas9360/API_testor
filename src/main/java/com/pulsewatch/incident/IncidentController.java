package com.pulsewatch.incident;

import com.pulsewatch.login.CurrentAccount;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class IncidentController {

    private final IncidentService service;
    private final CurrentAccount account;

    IncidentController(IncidentService service, CurrentAccount account) {
        this.service = service;
        this.account = account;
    }

    @GetMapping("/api/v1/incidents")
    List<IncidentResponse> list(@RequestParam(defaultValue = "false") boolean openOnly, @RequestParam(defaultValue = "50") @Min(1) @Max(500) int limit) {
        return service.list(account.id(), openOnly, limit);
    }
}
