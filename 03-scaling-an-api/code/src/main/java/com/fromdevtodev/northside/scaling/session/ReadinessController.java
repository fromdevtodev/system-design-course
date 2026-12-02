package com.fromdevtodev.northside.scaling.session;

import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lets you tell an instance to stop accepting new traffic without killing it, the way a
 * rolling deploy or a drain does. /actuator/health/readiness then answers 503 and a health
 * check can take the instance out of the rotation.
 */
@RestController
public class ReadinessController {

    private final ApplicationContext context;

    public ReadinessController(ApplicationContext context) {
        this.context = context;
    }

    @PostMapping("/admin/ready")
    public String setReady(@RequestParam boolean ready) {
        AvailabilityChangeEvent.publish(context, ready ? ReadinessState.ACCEPTING_TRAFFIC : ReadinessState.REFUSING_TRAFFIC);
        return ready ? "accepting traffic" : "refusing traffic";
    }
}
