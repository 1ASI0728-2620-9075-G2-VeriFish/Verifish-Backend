package io.github.rafaviv.yakubackend.equipment.domain.model.aggregates;

import io.github.rafaviv.yakubackend.equipment.domain.model.valueobjects.MaintenanceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** A care task done on a pond. The latest one restarts the Edge forecast window. */
@Entity
@Table(name = "maintenance_records",
        indexes = @Index(name = "idx_maintenance_pond_time", columnList = "pond_id, performed_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MaintenanceRecord {

    public static final int MAX_NOTES = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "pond_id", nullable = false)
    private Long pondId;

    @Column(nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MaintenanceType type;

    @Column(nullable = false, length = MAX_NOTES)
    private String notes;

    @Column(name = "performed_at", nullable = false)
    private Instant performedAt;

    public MaintenanceRecord(Long pondId, Long userId, MaintenanceType type, String notes, Instant performedAt) {
        if (pondId == null || userId == null || type == null || performedAt == null) {
            throw new IllegalArgumentException("pondId, userId, type and performedAt are required");
        }
        if (notes != null && notes.length() > MAX_NOTES) {
            throw new IllegalArgumentException("notes cannot exceed " + MAX_NOTES + " characters");
        }
        this.pondId = pondId;
        this.userId = userId;
        this.type = type;
        this.notes = notes != null ? notes.trim() : "";
        this.performedAt = performedAt.truncatedTo(ChronoUnit.SECONDS);
    }
}
