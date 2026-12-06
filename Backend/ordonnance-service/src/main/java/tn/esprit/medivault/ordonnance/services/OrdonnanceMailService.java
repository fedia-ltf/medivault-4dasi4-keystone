package tn.esprit.medivault.ordonnance.services;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import tn.esprit.medivault.ordonnance.clients.UserClient;
import tn.esprit.medivault.ordonnance.dto.OrdonnanceResponseDTO;
import tn.esprit.medivault.ordonnance.dto.UtilisateurDTO;
import tn.esprit.medivault.ordonnance.messaging.OrdonnanceCreeeMail;

import java.nio.charset.StandardCharsets;

/**
 * Envoie au patient, par e-mail, le PDF de l'ordonnance qui vient d'être créée.
 * L'envoi a lieu après le commit et en arrière-plan : un e-mail en échec (SMTP arrêté, patient sans adresse)
 * n'empêche jamais la création de l'ordonnance.
 */
@Service
@Slf4j
public class OrdonnanceMailService {

    private final ObjectProvider<JavaMailSender> mailSender;
    private final UserClient userClient;
    private final OrdonnancePdfService pdfService;
    private final boolean actif;
    private final String expediteur;

    public OrdonnanceMailService(ObjectProvider<JavaMailSender> mailSender, UserClient userClient,
                                 OrdonnancePdfService pdfService,
                                 @Value("${medivault.mail.ordonnance.enabled:true}") boolean actif,
                                 @Value("${medivault.mail.expediteur:MediVault <ordonnances@medivault.tn>}") String expediteur) {
        this.mailSender = mailSender;
        this.userClient = userClient;
        this.pdfService = pdfService;
        this.actif = actif;
        this.expediteur = expediteur;
    }

    @Async
    @TransactionalEventListener
    public void onOrdonnanceCreee(OrdonnanceCreeeMail evenement) {
        envoyer(evenement.ordonnance());
    }

    /** @return true si l'e-mail est parti */
    public boolean envoyer(OrdonnanceResponseDTO o) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (!actif || sender == null) {
            log.info("Envoi des ordonnances par e-mail désactivé : {} non envoyée", o.getCode());
            return false;
        }
        UtilisateurDTO patient = userClient.trouver(o.getPatientId());
        if (patient == null || patient.email() == null || patient.email().isBlank()) {
            log.warn("Ordonnance {} : pas d'adresse e-mail pour le patient {}, PDF non envoyé", o.getCode(), o.getPatientId());
            return false;
        }
        UtilisateurDTO medecin = userClient.trouver(o.getMedecinId());
        String nomMedecin = medecin != null ? medecin.nomComplet() : o.getMedecinId();

        try {
            byte[] pdf = pdfService.generer(o, patient.nomComplet(), patient.email(), nomMedecin);
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(expediteur);
            helper.setTo(patient.email());
            helper.setSubject("Votre ordonnance " + o.getCode() + " - MediVault");
            helper.setText(corps(patient.nomComplet(), nomMedecin, o), true);
            helper.addAttachment("ordonnance-" + o.getCode() + ".pdf", new ByteArrayResource(pdf), "application/pdf");
            sender.send(message);
            log.info("Ordonnance {} envoyée en PDF à {}", o.getCode(), patient.email());
            return true;
        } catch (MessagingException | MailException | IllegalStateException e) {
            log.warn("Ordonnance {} enregistrée, mais e-mail non envoyé à {} : {}", o.getCode(), patient.email(), e.getMessage());
            return false;
        }
    }

    private static String corps(String nomPatient, String nomMedecin, OrdonnanceResponseDTO o) {
        return "<p>Bonjour " + html(nomPatient) + ",</p>"
                + "<p>Le Dr " + html(nomMedecin) + " vous a prescrit l'ordonnance <b>" + html(o.getCode()) + "</b>"
                + " (valable jusqu'au " + html(o.getDateExpiration()) + ").</p>"
                + "<p>Vous la trouverez en pièce jointe au format PDF. Présentez-la, ou son code, à votre pharmacie.</p>"
                + "<p>L'équipe MediVault</p>";
    }

    private static String html(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
