import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { Analyse, ResultatRequest, StatutAnalyse } from '../models/analyse.model';

// Tous les appels HTTP vers /api/analyses (analyse-service, via la Gateway) passent par ce service
@Injectable({ providedIn: 'root' })
export class AnalyseService {
  private http = inject(HttpClient);
  private readonly url = '/api/analyses';

  /** GET /api/analyses?statut=&laboratoireId= (filtres facultatifs) */
  rechercher(filtre: { statut?: StatutAnalyse; laboratoireId?: string } = {}): Observable<Analyse[]> {
    let params = new HttpParams();
    if (filtre.statut) params = params.set('statut', filtre.statut);
    if (filtre.laboratoireId) params = params.set('laboratoireId', filtre.laboratoireId);
    return this.http.get<Analyse[]>(this.url, { params });
  }

  /** GET /api/analyses/patient/{patientId} : les plus récentes d'abord */
  duPatient(patientId: string): Observable<Analyse[]> {
    return this.http.get<Analyse[]>(`${this.url}/patient/${encodeURIComponent(patientId)}`);
  }

  /** POST /api/analyses/{id}/resultats : saisie du laboratoire (RG7, RG10, user-service, dossier-service) */
  saisirResultat(id: number, r: ResultatRequest): Observable<Analyse> {
    return this.http.post<Analyse>(`${this.url}/${id}/resultats`, r);
  }
}

/** Erreur affichable : le backend répond au format Problem Details, le texte est dans "detail". */
export interface ErreurAnalyse {
  titre: string;
  detail: string;
  /** refus (403), indisponible (503) ou autre erreur */
  nature: 'refus' | 'indisponible' | 'autre';
}

export function erreurAnalyse(e: HttpErrorResponse): ErreurAnalyse {
  if (e.status === 0) {
    return { titre: 'Service injoignable', detail: 'analyse-service ne répond pas (port 8086).', nature: 'indisponible' };
  }
  const champs = e.error?.erreurs
    ? ' : ' + Object.entries(e.error.erreurs).map(([k, v]) => `${k} ${v}`).join(', ')
    : '';
  const detail = (e.error?.detail ?? 'Erreur ' + e.status) + champs;
  switch (e.status) {
    case 403: return { titre: 'Saisie refusée (403)', detail, nature: 'refus' };
    case 503: return { titre: 'Service indisponible (503)', detail, nature: 'indisponible' };
    case 409: return { titre: 'Analyse non modifiable (409)', detail, nature: 'autre' };
    case 400: return { titre: 'Données invalides (400)', detail, nature: 'autre' };
    default: return { titre: 'Erreur ' + e.status, detail, nature: 'autre' };
  }
}
