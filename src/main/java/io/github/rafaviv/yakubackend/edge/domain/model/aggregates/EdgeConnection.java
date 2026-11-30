package io.github.rafaviv.yakubackend.edge.domain.model.aggregates;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.Instant;

/** Last time the Edge of a farm contacted the cloud. */
@Entity
@Table(name = "edge_connections")
@Getter
public class EdgeConnection {

    @Id
    private Long farmId;

    @Column(nullable = false)
    private Instant lastSeenAt;

    protected EdgeConnection() {
    }

    public EdgeConnection(Long farmId, Instant lastSeenAt) {
        this.farmId = farmId;
        this.lastSeenAt = lastSeenAt;
    }

    public void seenAt(Instant when) {
        this.lastSeenAt = when;
    }
}
