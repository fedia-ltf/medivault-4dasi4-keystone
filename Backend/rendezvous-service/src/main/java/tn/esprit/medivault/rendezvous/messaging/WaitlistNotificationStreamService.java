package tn.esprit.medivault.rendezvous.messaging;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tn.esprit.medivault.rendezvous.dto.NotificationAttenteResponse;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Diffuse en temps réel (SSE) les propositions et alertes Smart Waitlist vers les patients connectés.
 */
@Service
@Slf4j
public class WaitlistNotificationStreamService {

    private final Map<String, List<SseEmitter>> emittersParPatient = new ConcurrentHashMap<>();

    public SseEmitter abonner(String patientId) {
        SseEmitter emitter = new SseEmitter(30 * 60 * 1000L);
        List<SseEmitter> liste = emittersParPatient.computeIfAbsent(patientId, k -> new CopyOnWriteArrayList<>());
        liste.add(emitter);

        Runnable nettoyer = () -> liste.remove(emitter);
        emitter.onCompletion(nettoyer);
        emitter.onTimeout(nettoyer);
        emitter.onError(e -> nettoyer.run());

        try {
            emitter.send(SseEmitter.event().name("connecte").data("Flux Smart Waitlist actif"));
        } catch (IOException e) {
            nettoyer.run();
        }
        return emitter;
    }

    public void diffuser(NotificationAttenteResponse notification) {
        List<SseEmitter> liste = emittersParPatient.get(notification.getPatientId());
        if (liste == null || liste.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : liste) {
            try {
                emitter.send(SseEmitter.event()
                        .name("waitlist-notification")
                        .data(notification));
            } catch (IOException | IllegalStateException e) {
                log.debug("Client SSE déconnecté pour {} : {}", notification.getPatientId(), e.getMessage());
                liste.remove(emitter);
            }
        }
    }
}
