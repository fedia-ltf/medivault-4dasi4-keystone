import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { Ordonnance, OrdonnanceRequest } from '../models/ordonnance.model';

@Injectable({ providedIn: 'root' })
export class OrdonnanceService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/ordonnances';

  parPatient(patientId: string): Observable<Ordonnance[]> {
    return this.http.get<Ordonnance[]>(`${this.url}/patient/${encodeURIComponent(patientId)}`);
  }

  toutes(): Observable<Ordonnance[]> {
    return this.http.get<Ordonnance[]>(this.url);
  }

  rechercherPatients(query: string): Observable<string[]> {
    return this.http.get<string[]>(`${this.url}/patients/search`, {
      params: { q: query }
    });
  }

  creer(request: OrdonnanceRequest): Observable<Ordonnance> {
    return this.http.post<Ordonnance>(this.url, request);
  }

  modifier(id: number, request: OrdonnanceRequest): Observable<Ordonnance> {
    return this.http.put<Ordonnance>(`${this.url}/${id}`, request);
  }

  supprimer(id: number): Observable<void> {
    return this.http.delete<void>(`${this.url}/${id}`);
  }

  /** Annulation par le médecin : ordonnance-service publie l'événement OrdonnanceAnnulee (RabbitMQ). */
  annuler(id: number, motif: string | null): Observable<Ordonnance> {
    return this.http.put<Ordonnance>(`${this.url}/${id}/annuler`, { motif });
  }

  modifierStatut(id: number, statut: string): Observable<Ordonnance> {
    return this.http.patch<Ordonnance>(
      `${this.url}/${id}/statut?statut=${encodeURIComponent(statut)}`,
      null
    );
  }
}
