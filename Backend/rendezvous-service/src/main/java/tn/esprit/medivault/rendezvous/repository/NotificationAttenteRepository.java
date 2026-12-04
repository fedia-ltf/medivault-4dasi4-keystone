package tn.esprit.medivault.rendezvous.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import tn.esprit.medivault.rendezvous.entity.NotificationAttente;

import java.util.List;
import java.util.Optional;

@Repository
public interface NotificationAttenteRepository extends JpaRepository<NotificationAttente, Long> {

    List<NotificationAttente> findByPatientIdOrderByDateCreationDescIdDesc(String patientId);

    Optional<NotificationAttente> findByIdAndPatientId(Long id, String patientId);
}
