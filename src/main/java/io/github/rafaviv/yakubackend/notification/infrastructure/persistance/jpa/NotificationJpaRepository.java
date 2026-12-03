package io.github.rafaviv.yakubackend.notification.infrastructure.persistance.jpa;

import io.github.rafaviv.yakubackend.notification.domain.models.valueobjects.NotificationType;
import io.github.rafaviv.yakubackend.notification.domain.models.valueobjects.SensorType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface NotificationJpaRepository extends JpaRepository<NotificationEntity, Long> {
    List<NotificationEntity> findByRecipientUserIdOrderByCreatedAtDesc(Long recipientUserId);

    boolean existsByRecipientUserIdAndPondIdAndTriggerSensorTypeAndTypeAndCategoryAndCreatedAtAfter(
            Long recipientUserId, Long pondId, SensorType triggerSensorType, NotificationType type,
            String category, LocalDateTime createdAfter);

    @Modifying
    @Transactional
    @Query("UPDATE NotificationEntity n SET n.isRead = true WHERE n.recipientUserId = :userId")
    void markAllAsReadByUserId(@Param("userId") Long userId);
}
