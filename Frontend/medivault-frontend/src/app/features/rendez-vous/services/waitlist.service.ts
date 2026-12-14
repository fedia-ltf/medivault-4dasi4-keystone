import { Injectable, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, tap } from 'rxjs';
import { AuthService } from '../../../core/auth.service';
import {
  CreneauIndisponible,
  DemandeAttente,
  DemandeAttenteRequest,
  NotificationAttente,
  RendezVous
} from '../models/rendezvous.model';

@Injectable({ providedIn: 'root' })
export class WaitlistService {
  private http = inject(HttpClient);
  private auth = inject(AuthService);
  private readonly baseUrl = '/api/rendezvous/waitlist';

  readonly notifications = signal<NotificationAttente[]>([]);
  readonly nonLues = computed(() => this.notifications().filter(n => !n.lue).length);

  private streamController: AbortController | null = null;
  private streamPatientId: string | null = null;

  rejoindre(request: DemandeAttenteRequest): Observable<DemandeAttente> {
    return this.http.post<DemandeAttente>(this.baseUrl, request);
  }

  modifier(id: number, request: DemandeAttenteRequest): Observable<DemandeAttente> {
    return this.http.put<DemandeAttente>(`${this.baseUrl}/${id}`, request);
  }

  annuler(id: number): Observable<DemandeAttente> {
    return this.http.delete<DemandeAttente>(`${this.baseUrl}/${id}`);
  }

  demandesPatient(patientId: string): Observable<DemandeAttente[]> {
    return this.http.get<DemandeAttente[]>(`${this.baseUrl}/patient/${encodeURIComponent(patientId)}`);
  }

  demandesProfessionnel(professionnelId: string): Observable<DemandeAttente[]> {
    return this.http.get<DemandeAttente[]>(`${this.baseUrl}/professionnel/${encodeURIComponent(professionnelId)}`);
  }

  creneauxIndisponibles(professionnelId: string, dateDebut?: string, dateFin?: string): Observable<CreneauIndisponible[]> {
    const params: Record<string, string> = { professionnelId };
    if (dateDebut) params['dateDebut'] = dateDebut;
    if (dateFin) params['dateFin'] = dateFin;
    return this.http.get<CreneauIndisponible[]>(`${this.baseUrl}/indisponibles`, { params });
  }

  accepter(id: number): Observable<RendezVous> {
    return this.http.post<RendezVous>(`${this.baseUrl}/${id}/accepter`, null);
  }

  refuser(id: number): Observable<DemandeAttente> {
    return this.http.post<DemandeAttente>(`${this.baseUrl}/${id}/refuser`, null);
  }

  chargerNotifications(patientId: string): Observable<NotificationAttente[]> {
    return this.http.get<NotificationAttente[]>(`${this.baseUrl}/notifications/patient/${encodeURIComponent(patientId)}`).pipe(
      tap(liste => this.notifications.set(liste))
    );
  }

  marquerLue(notificationId: number): Observable<NotificationAttente> {
    return this.http.patch<NotificationAttente>(`${this.baseUrl}/notifications/${notificationId}/lue`, null).pipe(
      tap(maj => this.notifications.update(liste => liste.map(n => (n.id === maj.id ? maj : n))))
    );
  }

  /**
   * Flux SSE authentifié via fetch() (permet d'envoyer Authorization: Bearer + X-User-Id vers la Gateway).
   */
  demarrerFlux(patientId: string, onEvent?: (notif: NotificationAttente) => void) {
    if (!patientId) return;
    if (this.streamPatientId === patientId && this.streamController) {
      return;
    }
    this.arreterFlux();
    this.streamPatientId = patientId;
    const controller = new AbortController();
    this.streamController = controller;

    const headers: Record<string, string> = { Accept: 'text/event-stream' };
    const token = this.auth.jeton();
    if (token) headers['Authorization'] = `Bearer ${token}`;
    const user = this.auth.utilisateur();
    if (user?.id) headers['X-User-Id'] = user.id;
    if (user?.role) headers['X-User-Role'] = user.role;

    void this.lireStream(patientId, headers, controller.signal, onEvent);
  }

  arreterFlux() {
    this.streamController?.abort();
    this.streamController = null;
    this.streamPatientId = null;
  }

  private async lireStream(
    patientId: string,
    headers: Record<string, string>,
    signal: AbortSignal,
    onEvent?: (notif: NotificationAttente) => void
  ) {
    try {
      const response = await fetch(`${this.baseUrl}/stream/${encodeURIComponent(patientId)}`, { headers, signal });
      if (!response.ok || !response.body) return;

      const reader = response.body.getReader();
      const decoder = new TextDecoder();
      let buffer = '';

      while (!signal.aborted) {
        const { value, done } = await reader.read();
        if (done) break;
        buffer += decoder.decode(value, { stream: true });

        let index: number;
        while ((index = buffer.indexOf('\n\n')) !== -1) {
          const bloc = buffer.slice(0, index);
          buffer = buffer.slice(index + 2);
          this.traiterBlocSse(bloc, onEvent);
        }
      }
    } catch {
      // Connexion fermée ou abortée proprement
    }
  }

  private traiterBlocSse(bloc: string, onEvent?: (notif: NotificationAttente) => void) {
    const lignes = bloc.split(/\r?\n/);
    let eventName = '';
    const dataLines: string[] = [];
    for (const ligne of lignes) {
      if (ligne.startsWith('event:')) eventName = ligne.slice(6).trim();
      else if (ligne.startsWith('data:')) dataLines.push(ligne.slice(5).trim());
    }
    if (eventName !== 'waitlist-notification' || dataLines.length === 0) return;

    try {
      const notif = JSON.parse(dataLines.join('\n')) as NotificationAttente;
      this.notifications.update(liste => [notif, ...liste.filter(n => n.id !== notif.id)]);
      onEvent?.(notif);
    } catch {
      // Ignore payload illisible
    }
  }
}
