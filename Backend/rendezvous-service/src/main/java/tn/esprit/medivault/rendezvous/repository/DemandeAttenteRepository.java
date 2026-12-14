package tn.esprit.medivault.rendezvous.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import tn.esprit.medivault.rendezvous.entity.DemandeAttente;
import tn.esprit.medivault.rendezvous.enums.StatutDemandeAttente;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface DemandeAttenteRepository extends JpaRepository<DemandeAttente, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM DemandeAttente d WHERE d.id = :id")
    Optional<DemandeAttente> findByIdForUpdate(@Param("id") Long id);

    List<DemandeAttente> findByPatientIdOrderByDateInscriptionDescIdDesc(String patientId);

    List<DemandeAttente> findByProfessionnelIdAndStatutOrderByDateInscriptionAscIdAsc(
            String professionnelId, StatutDemandeAttente statut);

    List<DemandeAttente> findByProfessionnelIdAndStatutInOrderByDateInscriptionAscIdAsc(
            String professionnelId, Collection<StatutDemandeAttente> statuts);

    List<DemandeAttente> findByPatientIdAndProfessionnelIdAndStatutIn(
            String patientId, String professionnelId, Collection<StatutDemandeAttente> statuts);

    List<DemandeAttente> findByStatutAndDateFinSouhaiteeBefore(
            StatutDemandeAttente statut, LocalDate today);

    Optional<DemandeAttente> findByRendezVousConfirmeId(Long rendezVousConfirmeId);
}
