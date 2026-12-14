package tn.esprit.medivault.analyse.event;

import java.time.LocalDateTime;

/**
 * Publié par analyse-service (clé analyse.affectee) quand un rendez-vous de laboratoire confirmé
 * confie une analyse à un laboratoire (statut EN_COURS).
 * Objectif métier : prévenir le laboratoire qu'une analyse lui est confiée (et le médecin qu'elle est prise en charge).
 * Consommateur prévu : la notification (laboratoire et médecin).
 */
public record AnalyseAffecteeEvent(Long analyseId, String patientId, String medecinId, String laboratoireId,
                                   String typeAnalyse, Long rendezVousId, LocalDateTime date) {
}
