package tn.esprit.medivault.rendezvous.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import tn.esprit.medivault.rendezvous.entity.Creneau;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface CreneauRepository extends JpaRepository<Creneau, Long> {

    List<Creneau> findByProfessionnelId(String professionnelId);

    @Query("SELECT c FROM Creneau c WHERE c.professionnelId = :professionnelId " +
           "AND c.dateDebut >= :debutJournee AND c.dateDebut < :finJournee")
    List<Creneau> findByProfessionnelIdAndDate(
            @Param("professionnelId") String professionnelId,
            @Param("debutJournee") LocalDateTime debutJournee,
            @Param("finJournee") LocalDateTime finJournee
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Creneau c WHERE c.id = :id")
    Optional<Creneau> findByIdForUpdate(@Param("id") Long id);

    boolean existsByProfessionnelIdAndDateDebutAndDateFin(
            String professionnelId, LocalDateTime dateDebut, LocalDateTime dateFin);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Creneau c WHERE c.professionnelId = :professionnelId " +
           "AND c.dateDebut < :dateFin AND c.dateFin > :dateDebut ORDER BY c.dateDebut ASC")
    List<Creneau> findChevauchantsForUpdate(
            @Param("professionnelId") String professionnelId,
            @Param("dateDebut") LocalDateTime dateDebut,
            @Param("dateFin") LocalDateTime dateFin);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Creneau c WHERE c.bloqueParIndisponibiliteId = :indisponibiliteId ORDER BY c.dateDebut ASC")
    List<Creneau> findByBloqueParIndisponibiliteIdForUpdate(@Param("indisponibiliteId") Long indisponibiliteId);
}

