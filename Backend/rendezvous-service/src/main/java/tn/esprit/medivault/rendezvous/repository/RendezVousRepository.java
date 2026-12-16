package tn.esprit.medivault.rendezvous.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import tn.esprit.medivault.rendezvous.entity.RendezVous;
import tn.esprit.medivault.rendezvous.enums.StatutRdv;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface RendezVousRepository extends JpaRepository<RendezVous, Long> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RendezVous r WHERE r.id = :id")
    Optional<RendezVous> findByIdForUpdate(@Param("id") Long id);

    List<RendezVous> findByPatientId(String patientId);

    Optional<RendezVous> findFirstByConsultationId(Long consultationId);

    List<RendezVous> findByPatientIdOrderByCreneauDateDebutDesc(String patientId);

    List<RendezVous> findByCreneauProfessionnelId(String professionnelId);

    List<RendezVous> findByCreneauProfessionnelIdOrderByCreneauDateDebutDesc(String professionnelId);

    Optional<RendezVous> findTopByPatientIdAndCreneauProfessionnelIdAndStatutOrderByCreneauDateDebutDesc(
            String patientId, String professionnelId, StatutRdv statut);

    @Query("SELECT COUNT(r) > 0 FROM RendezVous r WHERE r.patientId = :patientId " +
           "AND r.statut = :statut AND r.creneau.dateDebut < :dateFin AND r.creneau.dateFin > :dateDebut")
    boolean existsChevauchementPatient(
            @Param("patientId") String patientId,
            @Param("statut") StatutRdv statut,
            @Param("dateDebut") LocalDateTime dateDebut,
            @Param("dateFin") LocalDateTime dateFin);

    @Query("SELECT r FROM RendezVous r WHERE r.creneau.professionnelId = :professionnelId " +
           "AND r.statut = :statut AND r.creneau.dateDebut < :dateFin AND r.creneau.dateFin > :dateDebut " +
           "ORDER BY r.creneau.dateDebut ASC")
    List<RendezVous> findImpactesParPeriode(
            @Param("professionnelId") String professionnelId,
            @Param("statut") StatutRdv statut,
            @Param("dateDebut") LocalDateTime dateDebut,
            @Param("dateFin") LocalDateTime dateFin);

    List<RendezVous> findByIndisponibiliteIdOrderByCreneauDateDebutAsc(Long indisponibiliteId);
}

