package com.pulsewatch.payment;

import com.pulsewatch.login.CurrentAccount;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/upgrade")
class UpgradeController {

    private final UpgradeService service;
    private final CurrentAccount account;

    UpgradeController(UpgradeService service, CurrentAccount account) {
        this.service = service;
        this.account = account;
    }

    /** The price of Pro, or 204 when there is nothing to upgrade to. */
    @GetMapping
    ResponseEntity<UpgradeService.Price> offer() {
        return service.offerFor(account.id()).map(ResponseEntity::ok).orElse(ResponseEntity.noContent().build());
    }

    @PostMapping
    UpgradeService.Checkout start() {
        return service.start(account.id());
    }

    record Confirmation(boolean paid) {
    }

    /** Called by the page after paying. It carries no proof of payment, because only Razorpay's own answer counts. */
    @PostMapping("/confirm")
    Confirmation confirm() {
        return new Confirmation(service.confirm(account.id()));
    }
}
