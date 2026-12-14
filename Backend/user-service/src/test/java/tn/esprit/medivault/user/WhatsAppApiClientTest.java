package tn.esprit.medivault.user;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.esprit.medivault.user.clients.WhatsAppApiClient;
import tn.esprit.medivault.user.exceptions.EmailIndisponibleException;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Le client WhatsApp (OpenWA) face à un faux serveur local : on vérifie l'appel réellement envoyé.
class WhatsAppApiClientTest {

    private HttpServer serveur;
    private int statut = 201;
    private final AtomicReference<String> chemin = new AtomicReference<>();
    private final AtomicReference<String> cle = new AtomicReference<>();
    private final AtomicReference<String> corps = new AtomicReference<>();

    @BeforeEach
    void demarrer() throws Exception {
        serveur = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serveur.createContext("/", ex -> {
            chemin.set(ex.getRequestMethod() + " " + ex.getRequestURI().getPath());
            cle.set(ex.getRequestHeaders().getFirst("X-API-Key"));
            corps.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] reponse = "{}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(statut, reponse.length);
            ex.getResponseBody().write(reponse);
            ex.close();
        });
        serveur.start();
    }

    @AfterEach
    void arreter() {
        serveur.stop(0);
    }

    private WhatsAppApiClient client(String cleApi) {
        return new WhatsAppApiClient(cleApi, "sess-1", "http://127.0.0.1:" + serveur.getAddress().getPort());
    }

    @Test
    void inactifSansCleOuSansSession() {
        assertThat(client("").isActif()).isFalse();
        assertThat(client("   ").isActif()).isFalse();
        assertThat(client("cle-test").isActif()).isTrue();
        assertThat(new WhatsAppApiClient("cle-test", "", "http://localhost:2785").isActif()).isFalse();
    }

    @Test
    void envoyer_posteLeMessageAvecLaCleEtLeChatId() {
        client("cle-test").envoyer("+216 22 123 456", "Bonjour & merci");

        assertThat(chemin.get()).isEqualTo("POST /api/sessions/sess-1/messages/send-text");
        assertThat(cle.get()).isEqualTo("cle-test");
        assertThat(corps.get()).contains("\"chatId\":\"21622123456@c.us\"").contains("\"text\":\"Bonjour & merci\"");
    }

    @Test
    void envoyer_refus_leveUneException() {
        statut = 401;
        assertThatThrownBy(() -> client("fausse").envoyer("+21622123456", "x")).isInstanceOf(EmailIndisponibleException.class);
    }
}
