package tn.esprit.medivault.notification.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.medivault.notification.entity.EvenementConsomme;

public interface EvenementConsommeRepository extends JpaRepository<EvenementConsomme, String> {
}
