package com.pulsewatch.engine;

import com.pulsewatch.monitor.MonitorService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CheckController {

    private final MonitorService monitors;
    private final CheckHistory history;

    CheckController(MonitorService monitors, CheckHistory history) {
        this.monitors = monitors;
        this.history = history;
    }

    @GetMapping("/api/v1/monitors/{id}/checks")
    List<CheckResultResponse> latest(
            @PathVariable Long id, @RequestParam(defaultValue = "50") @Min(1) @Max(500) int limit) {
        monitors.get(id); // 404 for an unknown monitor
        return history.latest(id, limit);
    }
}
