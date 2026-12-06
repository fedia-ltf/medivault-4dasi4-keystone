package tn.esprit.medivault.notification.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tn.esprit.medivault.notification.entity.Notification;
import tn.esprit.medivault.notification.enums.CategorieNotification;
import tn.esprit.medivault.notification.enums.PrioriteNotification;

import java.time.LocalDateTime;
import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    boolean existsByCleDeduplication(String cleDeduplication);

    @Query("""
            SELECT n FROM Notification n
            WHERE (:includeAdmin = true AND (n.destinataireId = :destinataireId OR n.destinataireId = 'ADMIN')
                   OR :includeAdmin = false AND n.destinataireId = :destinataireId)
              AND (:nonLuesSeulement = false OR n.lue = false)
              AND (:categorie IS NULL OR n.categorie = :categorie)
            ORDER BY n.dateCreation DESC, n.id DESC
            """)
    List<Notification> findPourDestinataire(
            @Param("destinataireId") String destinataireId,
            @Param("includeAdmin") boolean includeAdmin,
            @Param("nonLuesSeulement") boolean nonLuesSeulement,
            @Param("categorie") CategorieNotification categorie);

    @Query("""
            SELECT n FROM Notification n
            WHERE (:includeAdmin = true AND (n.destinataireId = :destinataireId OR n.destinataireId = 'ADMIN')
                   OR :includeAdmin = false AND n.destinataireId = :destinataireId)
              AND (:nonLuesSeulement = false OR n.lue = false)
              AND (:categorie IS NULL OR n.categorie = :categorie)
            ORDER BY n.dateCreation DESC, n.id DESC
            """)
    Page<Notification> findHistoriquePourDestinataire(
            @Param("destinataireId") String destinataireId,
            @Param("includeAdmin") boolean includeAdmin,
            @Param("nonLuesSeulement") boolean nonLuesSeulement,
            @Param("categorie") CategorieNotification categorie,
            Pageable pageable);

    @Query("""
            SELECT COUNT(n) FROM Notification n
            WHERE (:includeAdmin = true AND (n.destinataireId = :destinataireId OR n.destinataireId = 'ADMIN')
                   OR :includeAdmin = false AND n.destinataireId = :destinataireId)
            """)
    long countTotalPourDestinataire(
            @Param("destinataireId") String destinataireId,
            @Param("includeAdmin") boolean includeAdmin);

    @Query("""
            SELECT COUNT(n) FROM Notification n
            WHERE (:includeAdmin = true AND (n.destinataireId = :destinataireId OR n.destinataireId = 'ADMIN')
                   OR :includeAdmin = false AND n.destinataireId = :destinataireId)
              AND n.lue = false
            """)
    long countNonLuesPourDestinataire(
            @Param("destinataireId") String destinataireId,
            @Param("includeAdmin") boolean includeAdmin);

    @Query("""
            SELECT COUNT(n) FROM Notification n
            WHERE (:includeAdmin = true AND (n.destinataireId = :destinataireId OR n.destinataireId = 'ADMIN')
                   OR :includeAdmin = false AND n.destinataireId = :destinataireId)
              AND n.lue = false
              AND n.priorite = :priorite
            """)
    long countNonLuesParPrioritePourDestinataire(
            @Param("destinataireId") String destinataireId,
            @Param("includeAdmin") boolean includeAdmin,
            @Param("priorite") PrioriteNotification priorite);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Notification n
            SET n.lue = true, n.dateLecture = :dateLecture
            WHERE (:includeAdmin = true AND (n.destinataireId = :destinataireId OR n.destinataireId = 'ADMIN')
                   OR :includeAdmin = false AND n.destinataireId = :destinataireId)
              AND n.lue = false
            """)
    int marquerToutesLues(
            @Param("destinataireId") String destinataireId,
            @Param("includeAdmin") boolean includeAdmin,
            @Param("dateLecture") LocalDateTime dateLecture);

    @Query("""
            SELECT n FROM Notification n
            WHERE (:destinataireId IS NULL OR n.destinataireId = :destinataireId)
              AND (:categorie IS NULL OR n.categorie = :categorie)
              AND (:typeEvenement IS NULL OR n.typeEvenement = :typeEvenement)
              AND (:lue IS NULL OR n.lue = :lue)
            ORDER BY n.dateCreation DESC, n.id DESC
            """)
    List<Notification> findAdminAvecFiltres(
            @Param("destinataireId") String destinataireId,
            @Param("categorie") CategorieNotification categorie,
            @Param("typeEvenement") String typeEvenement,
            @Param("lue") Boolean lue);
}
