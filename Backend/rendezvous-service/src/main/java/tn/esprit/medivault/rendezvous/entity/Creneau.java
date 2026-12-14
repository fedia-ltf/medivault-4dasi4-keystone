package tn.esprit.medivault.rendezvous.entity;

import jakarta.persistence.*;
import lombok.*;
import tn.esprit.medivault.rendezvous.enums.StatutRdv;
import tn.esprit.medivault.rendezvous.enums.TypeProfessionnel;

import java.time.LocalDateTime;

/**
 * Créneau horaire d'un professionnel (médecin ou laborantin).
 * professionnelId est l'identifiant String MongoDB de user-service (pas de clé étrangère).
 */
@Entity
@Table(name = "creneaux")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Creneau {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "professionnel_id", nullable = false)
    private String professionnelId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type_professionnel", nullable = false)
    private TypeProfessionnel typeProfessionnel;

    @Column(name = "date_debut", nullable = false)
    private LocalDateTime dateDebut;

    @Column(name = "date_fin", nullable = false)
    private LocalDateTime dateFin;

    @OneToOne(mappedBy = "creneau", cascade = CascadeType.ALL)
    private RendezVous rendezVous;

    /** Identifiant de la demande d'attente qui bloque temporairement ce créneau pendant une proposition. */
    @Column(name = "demande_attente_reservee_id")
    private Long demandeAttenteReserveeId;

    /** Identifiant de la proposition active associée à ce verrou temporaire. */
    @Column(name = "proposition_reservee_id")
    private Long propositionReserveeId;

    /** Date d'expiration du verrou temporaire sur le créneau. */
    @Column(name = "reservation_temporaire_expire_a")
    private LocalDateTime reservationTemporaireExpireA;

    /** Identifiant de l'indisponibilité active bloquant ce créneau (null si non bloqué). */
    @Column(name = "bloque_par_indisponibilite_id")
    private Long bloqueParIndisponibiliteId;

    @Version
    private Long version;

    public boolean estBloque() {
        return bloqueParIndisponibiliteId != null;
    }

    public boolean estReserveTemporairement(LocalDateTime maintenant) {
        return demandeAttenteReserveeId != null
                && reservationTemporaireExpireA != null
                && reservationTemporaireExpireA.isAfter(maintenant);
    }

    public void reserverTemporairement(Long demandeId, Long propositionId, LocalDateTime expireA) {
        this.demandeAttenteReserveeId = demandeId;
        this.propositionReserveeId = propositionId;
        this.reservationTemporaireExpireA = expireA;
    }

    public void libererReservationTemporaire() {
        this.demandeAttenteReserveeId = null;
        this.propositionReserveeId = null;
        this.reservationTemporaireExpireA = null;
    }

    /**
     * RG8 + Smart Waitlist + Smart Availability :
     * Un créneau est libre s'il n'a aucun rendez-vous actif (null ou ANNULE),
     * n'est pas temporairement réservé pour une proposition waitlist non expirée,
     * et n'est pas bloqué par une indisponibilité active.
     */
    public boolean estLibre() {
        boolean aucunRdvActif = rendezVous == null || rendezVous.getStatut() == StatutRdv.ANNULE;
        return aucunRdvActif && !estBloque() && !estReserveTemporairement(LocalDateTime.now());
    }
}
