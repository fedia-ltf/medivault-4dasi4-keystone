package tn.esprit.medivault.medicament.entities;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

// SIMULATEUR DE CRISE : un scénario (« la demande de stupéfiants augmente de 30 % »), son résultat
// (qui va manquer, combien) et la redistribution des quotas proposée. Rien n'est appliqué avant l'approbation.
@Entity
@Table(name = "simulation")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Simulation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TypeScenario type;

    @Convert(converter = YearMonthConverter.class)
    @Column(nullable = false, length = 7)
    private YearMonth mois;

    // Paramètres du scénario (facultatifs selon le type)
    private Integer pourcentage;
    private Long medicamentId;
    @Enumerated(EnumType.STRING)
    private Categorie categorie;
    private String pharmacieId;

    // Phrase lisible : « Hausse de la demande de 30 % (stupéfiants) »
    @Column(nullable = false, length = 300)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private StatutSimulation statut = StatutSimulation.PROPOSEE;

    // ADMIN (demandée dans le panneau) ou AUTOMATIQUE (compte de pharmacie désactivé dans user-service)
    @Column(nullable = false, length = 20)
    private String origine;

    private String creePar;
    @Column(nullable = false)
    private LocalDateTime dateCreation;
    private String decidePar;
    private LocalDateTime dateDecision;

    // Résumé : avant / après la redistribution
    private int quotaTotal;
    private int demandeTotale;
    private int ruptureAvant;     // pharmacies qui vont manquer avec les quotas actuels
    private int ruptureApres;     // pharmacies qui manquent encore après la redistribution
    private int manqueAvant;      // boîtes manquantes avec les quotas actuels
    private int manqueApres;      // boîtes manquantes après la redistribution

    // Messages pour l'administrateur (service indisponible, ordonnances en attente...)
    @Column(length = 2000)
    private String remarques;

    @OneToMany(mappedBy = "simulation", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("medicamentNom ASC, pharmacieId ASC")
    @Builder.Default
    private List<LigneSimulation> lignes = new ArrayList<>();

    public void ajouter(LigneSimulation ligne) {
        ligne.setSimulation(this);
        lignes.add(ligne);
    }
}
