package tn.esprit.medivault.notification;

import com.sun.net.httpserver.HttpServer;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import tn.esprit.medivault.notification.channel.ChannelResult;
import tn.esprit.medivault.notification.channel.EmailChannelDispatcher;
import tn.esprit.medivault.notification.channel.WhatsAppChannelDispatcher;
import tn.esprit.medivault.notification.dto.NotificationAttachment;
import tn.esprit.medivault.notification.template.EmailTemplateRenderer;
import tn.esprit.medivault.notification.template.MedicalPrivacySanitizer;
import tn.esprit.medivault.notification.template.NotificationTemplateData;
import tn.esprit.medivault.notification.template.PhoneNumberUtils;
import tn.esprit.medivault.notification.template.WhatsAppTemplateRenderer;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ChannelAndTemplateUnitTest {

    private HttpServer server;

    @AfterEach
    void arreterServeur() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    @Test
    void normalisationEtMasquageNumeroTelephone() {
        assertThat(PhoneNumberUtils.normaliserChiffres("22 145 870")).isEqualTo("21622145870");
        assertThat(PhoneNumberUtils.normaliserChiffres("+216 22 145 870")).isEqualTo("21622145870");
        assertThat(PhoneNumberUtils.normaliserChiffres("0021622145870")).isEqualTo("21622145870");
        assertThat(PhoneNumberUtils.normaliserChiffres("abc")).isNull();
        assertThat(PhoneNumberUtils.masquer("+21622145870")).isEqualTo("+216****5870");
    }

    @Test
    void filtreConfidentialiteProtegeDonneesCliniquesBrutesSurCanauxExternes() {
        String brut = "Mesures critiques détectées pour le patient patient-ahmed (tension=19/11, glycémie=3.2, seuil=CRITIQUE).";
        String nettoye = MedicalPrivacySanitizer.assainirPourCanalExterne("AlerteMesure", brut, "41");
        assertThat(nettoye)
                .doesNotContain("19/11")
                .doesNotContain("3.2")
                .doesNotContain("tension=")
                .contains("espace sécurisé MediVault");

        EmailTemplateRenderer emailRenderer = new EmailTemplateRenderer();
        var email = emailRenderer.rendre(new NotificationTemplateData(
                "AlerteMesure", "Dr. Karim", "MEDECIN", "Alerte clinique", brut, "VISITE", "41"));
        assertThat(email.sujet()).contains("Alerte prioritaire");
        assertThat(email.html()).doesNotContain("19/11").doesNotContain("3.2");
        assertThat(email.texte()).doesNotContain("19/11").doesNotContain("3.2");

        WhatsAppTemplateRenderer waRenderer = new WhatsAppTemplateRenderer();
        String wa = waRenderer.rendre(new NotificationTemplateData(
                "AlerteMesure", "Dr. Karim", "MEDECIN", "Alerte clinique", brut, "VISITE", "41"));
        assertThat(wa).contains("*MediVault · Alerte prioritaire*").doesNotContain("19/11").doesNotContain("3.2");
    }

    @Test
    void emailUtiliseBrevoEnPrioriteEtBasculeSurSmtpAvecPieceJointeEnCasDEchecApi() throws Exception {
        AtomicInteger brevoCalls = new AtomicInteger();
        AtomicReference<String> apiKeyHeader = new AtomicReference<>();
        AtomicReference<String> bodyRecu = new AtomicReference<>();

        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/v3/smtp/email", exchange -> {
            int call = brevoCalls.incrementAndGet();
            apiKeyHeader.set(exchange.getRequestHeaders().getFirst("api-key"));
            bodyRecu.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            int status = call == 1 ? 200 : 503;
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v3";

        JavaMailSender smtpMock = mock(JavaMailSender.class);
        when(smtpMock.createMimeMessage()).thenAnswer(inv -> new MimeMessage(Session.getInstance(new Properties())));
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(smtpMock);

        EmailChannelDispatcher dispatcher = new EmailChannelDispatcher(
                provider, "cle-brevo-test", "noreply@medivault.tn", "MediVault",
                baseUrl, "brevo", true, "MediVault <local@medivault.tn>");

        NotificationAttachment pdf = new NotificationAttachment(
                "ordonnance-ORD-1.pdf", "application/pdf", "%PDF-1.4".getBytes(StandardCharsets.UTF_8));

        // 1er appel : Brevo réussit en priorité (SMTP non appelé)
        ChannelResult r1 = dispatcher.envoyer("ahmed@medivault.tn", "Ahmed", "Sujet", "<p>Hi</p>", "Hi", List.of(pdf));
        assertThat(r1.succes()).isTrue();
        assertThat(r1.fournisseur()).isEqualTo("BREVO");
        assertThat(apiKeyHeader.get()).isEqualTo("cle-brevo-test");
        assertThat(bodyRecu.get()).contains("ordonnance-ORD-1.pdf").contains("attachment");
        verify(smtpMock, never()).send(any(MimeMessage.class));

        // 2e appel : Brevo renvoie 503 -> repli automatique sur SMTP/Mailpit
        ChannelResult r2 = dispatcher.envoyer("ahmed@medivault.tn", "Ahmed", "Sujet", "<p>Hi</p>", "Hi", List.of(pdf));
        assertThat(r2.succes()).isTrue();
        assertThat(r2.fournisseur()).isEqualTo("SMTP");
        verify(smtpMock, times(1)).send(any(MimeMessage.class));
    }

    @Test
    void emailNonConfigureRenvoieEchecNonRetentableSansPretendreEnvoye() {
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);

        EmailChannelDispatcher dispatcher = new EmailChannelDispatcher(
                provider, "", "", "MediVault", "", "brevo", false, "");
        ChannelResult res = dispatcher.envoyer("a@b.tn", "A", "S", "<p>S</p>", "S", List.of());
        assertThat(res.succes()).isFalse();
        assertThat(res.retentable()).isFalse();
        assertThat(res.fournisseur()).isEqualTo("NONE");
    }

    @Test
    void whatsAppOpenWaEnvoieTexteEtPdfEtClasseErreur500CommeRetentable() throws Exception {
        List<String> routesAppelees = new ArrayList<>();
        AtomicInteger statusToReturn = new AtomicInteger(200);

        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/api/sessions/medivault/messages/", exchange -> {
            routesAppelees.add(exchange.getRequestURI().getPath());
            String apiKey = exchange.getRequestHeaders().getFirst("X-API-Key");
            assertThat(apiKey).isEqualTo("openwa-secret");
            exchange.sendResponseHeaders(statusToReturn.get(), -1);
            exchange.close();
        });
        server.start();
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();

        WhatsAppChannelDispatcher dispatcher = new WhatsAppChannelDispatcher(
                baseUrl, "openwa-secret", "medivault", "");

        NotificationAttachment pdf = new NotificationAttachment(
                "fiche-soin-1.pdf", "application/pdf", "%PDF-1.4".getBytes(StandardCharsets.UTF_8));

        ChannelResult ok = dispatcher.envoyer("22 145 870", "Bonjour infirmier", List.of(pdf));
        assertThat(ok.succes()).isTrue();
        assertThat(ok.fournisseur()).isEqualTo("OPENWA");
        assertThat(ok.cible()).isEqualTo("+21622145870");
        assertThat(routesAppelees).containsExactly(
                "/api/sessions/medivault/messages/send-text",
                "/api/sessions/medivault/messages/send-document");

        statusToReturn.set(503);
        ChannelResult fail = dispatcher.envoyer("22 145 870", "Test retry", List.of());
        assertThat(fail.succes()).isFalse();
        assertThat(fail.retentable()).isTrue();
        assertThat(fail.fournisseur()).isEqualTo("OPENWA");
    }
}
