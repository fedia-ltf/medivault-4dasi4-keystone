package tn.esprit.medivault.ordonnance.services;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import tn.esprit.medivault.ordonnance.clients.UserClient;
import tn.esprit.medivault.ordonnance.dto.UtilisateurDTO;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Envoi du PDF de l'ordonnance au patient par e-mail. */
@ExtendWith(MockitoExtension.class)
class OrdonnanceMailServiceTest {

    @Mock private ObjectProvider<JavaMailSender> provider;
    @Mock private JavaMailSender sender;
    @Mock private UserClient userClient;

    private OrdonnanceMailService service;

    @BeforeEach
    void setUp() {
        service = new OrdonnanceMailService(provider, userClient, new OrdonnancePdfService(), true,
                "MediVault <ordonnances@medivault.tn>");
    }

    private void smtpDisponible() {
        when(provider.getIfAvailable()).thenReturn(sender);
        when(sender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
    }

    @Test
    void envoieLePdfAuPatient() throws Exception {
        smtpDisponible();
        when(userClient.trouver("patient-ahmed"))
                .thenReturn(new UtilisateurDTO("patient-ahmed", "Ben Ali", "Ahmed", "ahmed.benali@medivault.tn"));
        when(userClient.trouver("medecin-karim"))
                .thenReturn(new UtilisateurDTO("medecin-karim", "Trabelsi", "Karim", "karim.trabelsi@medivault.tn"));

        assertThat(service.envoyer(OrdonnancePdfServiceTest.ordonnance())).isTrue();

        ArgumentCaptor<MimeMessage> envoye = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(envoye.capture());
        MimeMessage message = envoye.getValue();
        assertThat(message.getAllRecipients()[0].toString()).isEqualTo("ahmed.benali@medivault.tn");
        assertThat(message.getSubject()).contains("ORD-2026-0005");
        MimeMultipart contenu = (MimeMultipart) message.getContent();
        boolean pieceJointePdf = false;
        for (int i = 0; i < contenu.getCount(); i++) {
            String nom = contenu.getBodyPart(i).getFileName();
            pieceJointePdf |= "ordonnance-ORD-2026-0005.pdf".equals(nom);
        }
        assertThat(pieceJointePdf).isTrue();
    }

    @Test
    void patientSansEmail_rienNEstEnvoye() {
        when(provider.getIfAvailable()).thenReturn(sender);
        when(userClient.trouver("patient-ahmed")).thenReturn(new UtilisateurDTO("patient-ahmed", "Ben Ali", "Ahmed", null));

        assertThat(service.envoyer(OrdonnancePdfServiceTest.ordonnance())).isFalse();
        verify(sender, never()).send(any(MimeMessage.class));
    }

    @Test
    void userServiceIndisponible_rienNEstEnvoye() {
        when(provider.getIfAvailable()).thenReturn(sender);
        when(userClient.trouver("patient-ahmed")).thenReturn(null);   // fallback Feign

        assertThat(service.envoyer(OrdonnancePdfServiceTest.ordonnance())).isFalse();
        verifyNoMoreInteractions(sender);
    }

    @Test
    void serveurSmtpEnPanne_pasDException() {
        smtpDisponible();
        when(userClient.trouver(any())).thenReturn(new UtilisateurDTO("x", "Ben Ali", "Ahmed", "ahmed.benali@medivault.tn"));
        doThrow(new MailSendException("connexion refusée")).when(sender).send(any(MimeMessage.class));

        assertThat(service.envoyer(OrdonnancePdfServiceTest.ordonnance())).isFalse();
    }

    @Test
    void envoiDesactive_rienNEstEnvoye() {
        service = new OrdonnanceMailService(provider, userClient, new OrdonnancePdfService(), false, "x@y.tn");

        assertThat(service.envoyer(OrdonnancePdfServiceTest.ordonnance())).isFalse();
        verifyNoInteractions(userClient);
    }
}
