import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  Creneau,
  Indisponibilite,
  IndisponibiliteRequest,
  RendezVous
} from '../models/rendezvous.model';

@Injectable({ providedIn: 'root' })
export class IndisponibiliteService {
  private http = inject(HttpClient);
  private readonly baseUrl = '/api/rendezvous/indisponibilites';
  private readonly rdvUrl = '/api/rendezvous';

  apercuImpactes(professionnelId: string, dateDebut: string, dateFin: string): Observable<RendezVous[]> {
    return this.http.get<RendezVous[]>(`${this.baseUrl}/apercu-impactes`, {
      params: { professionnelId, dateDebut, dateFin }
    });
  }

  creer(request: IndisponibiliteRequest): Observable<Indisponibilite> {
    return this.http.post<Indisponibilite>(this.baseUrl, request);
  }

  parProfessionnel(professionnelId: string): Observable<Indisponibilite[]> {
    return this.http.get<Indisponibilite[]>(`${this.baseUrl}/professionnel/${encodeURIComponent(professionnelId)}`);
  }

  modifier(id: number, request: IndisponibiliteRequest): Observable<Indisponibilite> {
    return this.http.put<Indisponibilite>(`${this.baseUrl}/${id}`, request);
  }

  annuler(id: number): Observable<Indisponibilite> {
    return this.http.delete<Indisponibilite>(`${this.baseUrl}/${id}`);
  }

  rendezVousImpactes(id: number): Observable<RendezVous[]> {
    return this.http.get<RendezVous[]>(`${this.baseUrl}/${id}/rendezvous-impactes`);
  }

  calendrierProfessionnel(professionnelId: string): Observable<Creneau[]> {
    return this.http.get<Creneau[]>(`/api/creneaux/professionnel/${encodeURIComponent(professionnelId)}/calendrier`);
  }

  creneauxAlternatifs(rdvId: number): Observable<Creneau[]> {
    return this.http.get<Creneau[]>(`${this.rdvUrl}/${rdvId}/creneaux-alternatifs`);
  }

  reprogrammer(rdvId: number, nouveauCreneauId: number): Observable<RendezVous> {
    return this.http.post<RendezVous>(`${this.rdvUrl}/${rdvId}/reprogrammer`, { nouveauCreneauId });
  }

  refuserReprogrammation(rdvId: number): Observable<RendezVous> {
    return this.http.post<RendezVous>(`${this.rdvUrl}/${rdvId}/refuser-reprogrammation`, null);
  }
}
