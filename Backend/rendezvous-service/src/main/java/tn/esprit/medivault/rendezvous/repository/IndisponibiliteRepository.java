package tn.esprit.medivault.rendezvous.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import tn.esprit.medivault.rendezvous.entity.Indisponibilite;
import tn.esprit.medivault.rendezvous.enums.StatutIndisponibilite;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface IndisponibiliteRepository extends JpaRepository<Indisponibilite, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM Indisponibilite i WHERE i.id = :id")
    Optional<Indisponibilite> findByIdForUpdate(@Param("id") Long id);

    List<Indisponibilite> findByProfessionnelIdOrderByDateDebutDesc(String professionnelId);

    List<Indisponibilite> findByProfessionnelIdAndStatutOrderByDateDebutAsc(
            String professionnelId, StatutIndisponibilite statut);

    @Query("SELECT COUNT(i) > 0 FROM Indisponibilite i WHERE i.professionnelId = :professionnelId " +
           "AND i.statut = tn.esprit.medivault.rendezvous.enums.StatutIndisponibilite.ACTIVE " +
           "AND (:ignorerId IS NULL OR i.id <> :ignorerId) " +
           "AND i.dateDebut < :dateFin AND i.dateFin > :dateDebut")
    boolean existsChevauchementActif(
            @Param("professionnelId") String professionnelId,
            @Param("dateDebut") LocalDateTime dateDebut,
            @Param("dateFin") LocalDateTime dateFin,
            @Param("ignorerId") Long ignorerId);

    List<Indisponibilite> findByStatutAndDateFinBefore(StatutIndisponibilite statut, LocalDateTime now);
}
