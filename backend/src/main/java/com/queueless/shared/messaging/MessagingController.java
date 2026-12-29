package com.queueless.shared.messaging;

import java.time.Instant;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/platform/messaging")
class MessagingController {

    private final MessagingAdmin admin;

    MessagingController(MessagingAdmin admin) {
        this.admin = admin;
    }

    @Schema(requiredProperties = {"name", "waiting", "failed"})
    record ConsumerResponse(String name, long waiting, long failed) {
    }

    @Schema(requiredProperties = {"brokerReachable", "unpublished", "consumers"})
    record MessagingResponse(boolean brokerReachable, int unpublished, Instant oldestUnpublished,
                             List<ConsumerResponse> consumers) {
    }

    @Schema(requiredProperties = {"replayed"})
    record ReplayResponse(int replayed) {
    }

    @GetMapping
    MessagingResponse state() {
        MessagingAdmin.State state = admin.state();
        return new MessagingResponse(state.brokerReachable(), state.unpublished(), state.oldestUnpublished(),
                state.consumers().stream().map(c -> new ConsumerResponse(c.name(), c.waiting(), c.failed())).toList());
    }

    @PostMapping("/{consumer}/replay")
    ReplayResponse replay(@PathVariable String consumer) {
        return new ReplayResponse(admin.replay(consumer));
    }
}
