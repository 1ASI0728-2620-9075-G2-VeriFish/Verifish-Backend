package io.github.rafaviv.yakubackend.edge.application;

import io.github.rafaviv.yakubackend.edge.domain.model.aggregates.EdgeConnection;
import io.github.rafaviv.yakubackend.edge.infrastructure.persistence.jpa.repositories.EdgeConnectionRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

@Service
public class EdgeConnectionService {

    /** The Edge polls every few seconds; the stored time is refreshed at most this often. */
    private static final long REFRESH_SECONDS = 30;
    /** Without contact for longer than this the Edge is considered disconnected. */
    private static final long CONNECTED_SECONDS = 90;

    private final EdgeConnectionRepository repository;

    public EdgeConnectionService(EdgeConnectionRepository repository) {
        this.repository = repository;
    }

    public void seen(Long farmId) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        var connection = repository.findById(farmId).orElse(null);
        if (connection != null && connection.getLastSeenAt().isAfter(now.minusSeconds(REFRESH_SECONDS))) {
            return;
        }
        if (connection == null) {
            connection = new EdgeConnection(farmId, now);
        } else {
            connection.seenAt(now);
        }
        try {
            repository.save(connection);
        } catch (DataIntegrityViolationException e) {
            // Another request of the same Edge stored it first.
        }
    }

    public Optional<Instant> lastSeenAt(Long farmId) {
        return repository.findById(farmId).map(EdgeConnection::getLastSeenAt);
    }

    public boolean isConnected(Instant lastSeenAt) {
        return lastSeenAt != null && lastSeenAt.isAfter(Instant.now().minusSeconds(CONNECTED_SECONDS));
    }
}
