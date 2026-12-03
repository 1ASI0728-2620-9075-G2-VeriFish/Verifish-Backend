package io.github.rafaviv.yakubackend.edge.infrastructure.persistence.jpa.repositories;

import io.github.rafaviv.yakubackend.edge.domain.model.aggregates.EdgeConnection;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EdgeConnectionRepository extends JpaRepository<EdgeConnection, Long> {
}
