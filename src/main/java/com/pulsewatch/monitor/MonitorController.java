package com.pulsewatch.monitor;

import com.pulsewatch.login.CurrentAccount;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/monitors")
class MonitorController {

    private final MonitorService service;
    private final CurrentAccount account;

    MonitorController(MonitorService service, CurrentAccount account) {
        this.service = service;
        this.account = account;
    }

    @PostMapping
    ResponseEntity<MonitorResponse> register(@Valid @RequestBody MonitorRequest request) {
        MonitorResponse created = service.register(account.id(), request);
        return ResponseEntity.created(URI.create("/api/v1/monitors/" + created.id())).body(created);
    }

    @GetMapping("/{id}")
    MonitorResponse get(@PathVariable Long id) {
        return service.get(account.id(), id);
    }

    @GetMapping
    List<MonitorResponse> list() {
        return service.list(account.id());
    }

    @PutMapping("/{id}")
    MonitorResponse edit(@PathVariable Long id, @Valid @RequestBody MonitorRequest request) {
        return service.edit(account.id(), id, request);
    }

    @PutMapping("/{id}/enabled")
    MonitorResponse setEnabled(@PathVariable Long id, @Valid @RequestBody EnabledRequest request) {
        return service.setEnabled(account.id(), id, request.enabled());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable Long id) {
        service.delete(account.id(), id);
    }
}
