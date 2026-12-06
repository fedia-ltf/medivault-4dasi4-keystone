package tn.esprit.medivault.notification.messaging;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tn.esprit.medivault.notification.dto.NotificationResponse;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Diffuse en temps réel (Server-Sent Events) les notifications vers Angular pour tout rôle MediVault.
 * Les notifications adressées au canal global "ADMIN" sont diffusées à tous les administrateurs abonnés.
 */
@Service
@Slf4j
public class NotificationStreamService {

    private static final long SSE_TIMEOUT_MS = 30 * 60 * 1000L;

    private final Map<String, List<SseEmitter>> emittersParDestinataire = new ConcurrentHashMap<>();
    private final Set<String> adminsAbonnes = ConcurrentHashMap.newKeySet();

    public SseEmitter abonner(String destinataireId, boolean estAdmin) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        List<SseEmitter> liste = emittersParDestinataire
                .computeIfAbsent(destinataireId, k -> new CopyOnWriteArrayList<>());
        liste.add(emitter);
        if (estAdmin) {
            adminsAbonnes.add(destinataireId);
        }

        Runnable nettoyer = () -> {
            liste.remove(emitter);
            if (liste.isEmpty()) {
                adminsAbonnes.remove(destinataireId);
            }
        };
        emitter.onCompletion(nettoyer);
        emitter.onTimeout(nettoyer);
        emitter.onError(e -> nettoyer.run());

        try {
            emitter.send(SseEmitter.event()
                    .name("connecte")
                    .data("Flux temps réel MediVault actif pour " + destinataireId));
        } catch (IOException | IllegalStateException e) {
            nettoyer.run();
        }
        return emitter;
    }

    public void diffuser(NotificationResponse notification) {
        if (notification == null || notification.destinataireId() == null) {
            return;
        }
        if ("ADMIN".equalsIgnoreCase(notification.destinataireId())) {
            Set<String> cibles = new LinkedHashSet<>(adminsAbonnes);
            cibles.add("ADMIN");
            cibles.forEach(cible -> envoyerVersDestinataire(cible, notification));
            return;
        }
        envoyerVersDestinataire(notification.destinataireId(), notification);
    }

    private void envoyerVersDestinataire(String destinataireId, NotificationResponse notification) {
        List<SseEmitter> liste = emittersParDestinataire.get(destinataireId);
        if (liste == null || liste.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : liste) {
            try {
                SseEmitter.SseEventBuilder eventBuilder = SseEmitter.event()
                        .name("notification")
                        .data(notification);
                if (notification.id() != null) {
                    eventBuilder.id(String.valueOf(notification.id()));
                }
                emitter.send(eventBuilder);
            } catch (IOException | IllegalStateException e) {
                log.debug("Client SSE déconnecté pour {} : {}", destinataireId, e.getMessage());
                liste.remove(emitter);
            }
        }
    }
}
