package tn.esprit.medivault.rendezvous.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import tn.esprit.medivault.rendezvous.entity.EvenementConsomme;

@Repository
public interface EvenementConsommeRepository extends JpaRepository<EvenementConsomme, String> {
}
