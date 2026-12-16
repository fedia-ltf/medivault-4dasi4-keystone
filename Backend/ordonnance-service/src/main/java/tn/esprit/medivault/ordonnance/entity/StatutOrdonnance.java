package tn.esprit.medivault.ordonnance.entity;

public enum StatutOrdonnance {
    EN_ATTENTE_VERIFICATION,
    VALIDEE,
    PARTIELLEMENT_DELIVREE,
    DELIVREE,
    EXPIREE,
    /** Annulée par le médecin avant délivrance (événement ordonnance.annulee) */
    ANNULEE
}
