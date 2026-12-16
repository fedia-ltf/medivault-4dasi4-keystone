package tn.esprit.medivault.ordonnance.exceptions;

/** Annulation impossible : ordonnance déjà délivrée (même partiellement), déjà annulée, ou d'un autre médecin. */
public class OrdonnanceNonAnnulableException extends RuntimeException {
    public OrdonnanceNonAnnulableException(String message) {
        super(message);
    }
}
