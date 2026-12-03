package io.github.rafaviv.yakubackend.traceability.application.internal.commandservices;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Runs the anchoring worker periodically. Only when the blockchain is enabled. */
@Component
@ConditionalOnProperty(name = "trace.blockchain.enabled", havingValue = "true")
public class AnchorScheduler {

    private final AnchorService anchorService;

    public AnchorScheduler(AnchorService anchorService) {
        this.anchorService = anchorService;
    }

    @Scheduled(fixedDelayString = "${trace.blockchain.poll-ms:15000}", initialDelayString = "10000")
    public void run() {
        anchorService.processDue();
    }
}
