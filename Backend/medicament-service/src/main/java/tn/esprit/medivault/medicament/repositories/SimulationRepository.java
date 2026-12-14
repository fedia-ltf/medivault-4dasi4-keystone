package tn.esprit.medivault.medicament.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.medivault.medicament.entities.Simulation;
import tn.esprit.medivault.medicament.entities.StatutSimulation;
import tn.esprit.medivault.medicament.entities.TypeScenario;

import java.time.YearMonth;
import java.util.List;

public interface SimulationRepository extends JpaRepository<Simulation, Long> {

    List<Simulation> findAllByOrderByDateCreationDesc();

    long countByStatut(StatutSimulation statut);

    boolean existsByTypeAndPharmacieIdAndMoisAndStatut(TypeScenario type, String pharmacieId, YearMonth mois, StatutSimulation statut);
}
