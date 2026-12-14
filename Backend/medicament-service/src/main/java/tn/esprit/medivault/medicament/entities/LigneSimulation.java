package tn.esprit.medivault.medicament.entities;

import jakarta.persistence.*;
import lombok.*;

// Une ligne du résultat : un quota (pharmacie + médicament) du mois, avant et après la redistribution proposée.
@Entity
@Table(name = "ligne_simulation")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LigneSimulation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "simulation_id", nullable = false)
    private Simulation simulation;

    // Le quota réel concerné (modifié seulement si la simulation est approuvée)
    @Column(nullable = false)
    private Long attributionId;
    @Column(nullable = false)
    private String pharmacieId;
    @Column(nullable = false)
    private Long medicamentId;
    @Column(nullable = false)
    private String medicamentNom;

    private int quotaActuel;
    private int vendu;
    private int demandePrevue;   // boîtes demandées d'ici la fin du mois (vendues + à venir) dans ce scénario
    private int quotaPropose;
    // Pharmacie fermée ou désactivée : elle ne vend plus, son reste part aux autres pharmacies
    private boolean fermee;

    public int manqueAvant() {
        return Math.max(0, demandePrevue - quotaActuel);
    }

    public int manqueApres() {
        return Math.max(0, demandePrevue - quotaPropose);
    }
}
