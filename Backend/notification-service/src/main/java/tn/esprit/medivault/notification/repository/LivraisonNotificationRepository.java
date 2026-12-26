package tn.esprit.medivault.notification.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tn.esprit.medivault.notification.entity.LivraisonNotification;
import tn.esprit.medivault.notification.enums.CanalNotification;
import tn.esprit.medivault.notification.enums.StatutLivraison;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface LivraisonNotificationRepository extends JpaRepository<LivraisonNotification, Long> {

    List<LivraisonNotification> findByNotificationIdOrderByCanalAsc(Long notificationId);

    Optional<LivraisonNotification> findByNotificationIdAndCanal(Long notificationId, CanalNotification canal);

    void deleteByNotificationId(Long notificationId);

    boolean existsByCleIdempotence(String cleIdempotence);

    @Query("""
            SELECT l FROM LivraisonNotification l
            JOIN FETCH l.notification n
            WHERE l.statut = :statut
              AND l.tentatives < l.maxTentatives
              AND l.prochaineTentative IS NOT NULL
              AND l.prochaineTentative <= :maintenant
            ORDER BY l.prochaineTentative ASC, l.id ASC
            """)
    List<LivraisonNotification> findARelancer(
            @Param("statut") StatutLivraison statut,
            @Param("maintenant") LocalDateTime maintenant);
}
