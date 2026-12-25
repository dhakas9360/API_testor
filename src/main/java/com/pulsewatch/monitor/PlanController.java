package com.pulsewatch.monitor;

import com.pulsewatch.login.CurrentAccount;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PlanController {

    private final MonitorService service;
    private final CurrentAccount account;

    PlanController(MonitorService service, CurrentAccount account) {
        this.service = service;
        this.account = account;
    }

    /** The plan of the account that is signed in, and how much of it is used. */
    @GetMapping("/api/v1/plan")
    PlanResponse plan() {
        return service.planOf(account.id());
    }
}
