import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  CreneauIndisponible,
  DemandeAttente,
  DemandeAttenteRequest,
  RendezVous
} from '../models/rendezvous.model';

/**
 * Client métier Smart Waitlist (rendezvous-service).
 * Toutes les notifications (historique, compteur, SSE temps réel) sont centralisées
 * exclusivement dans NotificationService (notification-service).
 */
@Injectable({ providedIn: 'root' })
export class WaitlistService {
  private http = inject(HttpClient);
  private readonly baseUrl = '/api/rendezvous/waitlist';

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
}
