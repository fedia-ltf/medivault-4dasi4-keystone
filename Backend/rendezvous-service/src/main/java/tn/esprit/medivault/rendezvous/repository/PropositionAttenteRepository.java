package tn.esprit.medivault.rendezvous.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import tn.esprit.medivault.rendezvous.entity.PropositionAttente;
import tn.esprit.medivault.rendezvous.enums.StatutDemandeAttente;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PropositionAttenteRepository extends JpaRepository<PropositionAttente, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PropositionAttente p WHERE p.id = :id")
    Optional<PropositionAttente> findByIdForUpdate(@Param("id") Long id);

    List<PropositionAttente> findByDemandeAttenteIdOrderByDatePropositionDescIdDesc(Long demandeAttenteId);

    boolean existsByDemandeAttenteIdAndCreneauIdAndStatutIn(
            Long demandeAttenteId, Long creneauId, Collection<StatutDemandeAttente> statuts);

    List<PropositionAttente> findByStatutAndDateExpirationBefore(
            StatutDemandeAttente statut, LocalDateTime now);

    Optional<PropositionAttente> findByDemandeAttenteIdAndStatut(
            Long demandeAttenteId, StatutDemandeAttente statut);
}
