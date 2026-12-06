package tn.esprit.medivault.soindomicile.services;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tn.esprit.medivault.soindomicile.clients.OrdonnanceClient;
import tn.esprit.medivault.soindomicile.clients.UserClient;
import tn.esprit.medivault.soindomicile.dto.OrdonnanceDTO;
import tn.esprit.medivault.soindomicile.dto.UtilisateurDTO;
import tn.esprit.medivault.soindomicile.entities.Frequence;
import tn.esprit.medivault.soindomicile.entities.PlanSuivi;
import tn.esprit.medivault.soindomicile.entities.TypeSoin;
import tn.esprit.medivault.soindomicile.entities.Visite;
import tn.esprit.medivault.soindomicile.pdf.FicheSoin;
import tn.esprit.medivault.soindomicile.pdf.FicheSoinPdf;

import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Rassemble les informations d'une visite (patient, pharmacie, médecin, ordonnance) pour la fiche de soin.
 * Un service absent n'empêche jamais la fiche : l'identifiant remplace alors le nom.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FicheSoinService {

    private final UserClient users;
    private final OrdonnanceClient ordonnances;
    private final FicheSoinPdf pdf;

    public FicheSoin fiche(Visite v) {
        UtilisateurDTO patient = compte(v.getPatientId());
        UtilisateurDTO pharmacie = compte(v.getPharmacieId());
        PlanSuivi plan = v.getPlan();
        UtilisateurDTO medecin = plan != null ? compte(plan.getMedecinId()) : null;
        OrdonnanceDTO ordonnance = ordonnance(v.getOrdonnanceId());
        OrdonnanceDTO.Ligne ligne = ordonnance != null ? ordonnance.ligne(v.getMedicamentId()) : null;

        String patientEmail = patient != null ? patient.email()
                : (v.getPatientId() != null && v.getPatientId().contains("@") ? v.getPatientId() : null);
        return new FicheSoin(
                v.getId(),
                v.getDate(),
                v.getStatut() != null ? v.getStatut().name() : null,
                libelle(v.getTypeSoin()),
                ligne != null ? ligne.nomMedicament() : null,
                vide(v.getDose()),
                ligne != null ? vide(ligne.posologie()) : null,
                ordonnance != null ? ordonnance.code() : (v.getOrdonnanceId() != null ? "n° " + v.getOrdonnanceId() : null),
                v.isMedicamentSensible(),
                patient != null && patient.nomComplet() != null ? patient.nomComplet() : v.getPatientId(),
                patient != null ? vide(patient.telephone()) : null,
                patientEmail,
                vide(v.getAdresse()),
                v.getLatitude(),
                v.getLongitude(),
                vide(v.getInfirmierNom()),
                vide(v.getInfirmierTelephone()),
                pharmacie != null && pharmacie.nomEtablissement() != null ? pharmacie.nomEtablissement() : v.getPharmacieId(),
                pharmacie != null ? adresse(pharmacie) : null,
                pharmacie != null ? vide(pharmacie.telephone()) : null,
                pharmacie != null ? vide(pharmacie.email()) : null,
                medecin != null && medecin.nomComplet() != null ? medecin.nomComplet() : (plan != null ? plan.getMedecinId() : null),
                plan != null ? libelle(plan.getFrequence()) : null,
                plan != null ? vide(plan.getSeuilAlerte()) : null);
    }

    public byte[] pdf(Visite v) {
        return pdf.generer(fiche(v));
    }

    public byte[] pdf(FicheSoin f) {
        return pdf.generer(f);
    }

    private UtilisateurDTO compte(String id) {
        if (id == null || id.isBlank()) return null;
        try {
            return users.trouver(id);
        } catch (RuntimeException e) {
            log.debug("Compte {} introuvable pour la fiche de soin : {}", id, e.getMessage());
            return null;
        }
    }

    private OrdonnanceDTO ordonnance(Long id) {
        if (id == null) return null;
        try {
            return ordonnances.getById(id);
        } catch (RuntimeException e) {
            log.debug("Ordonnance {} introuvable pour la fiche de soin : {}", id, e.getMessage());
            return null;
        }
    }

    private static String adresse(UtilisateurDTO u) {
        String a = Stream.of(u.adresse(), u.ville()).filter(s -> s != null && !s.isBlank()).map(String::trim)
                .collect(Collectors.joining(", "));
        return a.isEmpty() ? null : a;
    }

    static String libelle(TypeSoin t) {
        if (t == null) return null;
        return switch (t) {
            case INJECTION -> "Injection";
            case MESURE_TENSION -> "Mesure de tension";
            case GLYCEMIE -> "Glycémie";
            case PRISE_DE_SANG -> "Prise de sang";
        };
    }

    private static String libelle(Frequence f) {
        if (f == null) return null;
        return switch (f) {
            case QUOTIDIENNE -> "chaque jour";
            case HEBDOMADAIRE -> "chaque semaine";
            case MENSUELLE -> "chaque mois";
        };
    }

    private static String vide(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
