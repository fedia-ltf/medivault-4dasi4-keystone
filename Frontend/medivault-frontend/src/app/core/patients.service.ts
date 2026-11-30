import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError, forkJoin, map, of, shareReplay } from 'rxjs';

/** Un patient qui a eu au moins une consultation avec le médecin (dossier-service). */
export interface PatientMedecin {
  patientId: string;
  dossierId: number;
  nombreConsultations: number;
  derniereConsultation: string | null;
}

/**
 * Patients vus par le médecin connecté (GET /api/dossiers/medecin/{id}/patients)
 * et noms des patients (GET /api/utilisateurs/{id} de user-service), partagés par les pages Ordonnances et Dossiers.
 */
@Injectable({ providedIn: 'root' })
export class PatientsService {
  private readonly http = inject(HttpClient);
  private readonly noms = new Map<string, Observable<string>>();

  /**
   * Tous les patients actifs de MongoDB (user-service : GET /api/utilisateurs/patients, triés par nom).
   * Leurs noms sont gardés en cache : plus besoin d'un appel par patient.
   */
  tousLesPatients(): Observable<string[]> {
    return this.http.get<{ id: string; nom?: string; prenom?: string }[]>('/api/utilisateurs/patients').pipe(
      map(patients => {
        patients.forEach(p => {
          if (!this.noms.has(p.id)) this.noms.set(p.id, of(`${p.prenom ?? ''} ${p.nom ?? ''}`.trim() || p.id));
        });
        return patients.map(p => p.id);
      }),
      catchError(() => of([] as string[]))
    );
  }

  /** Dossier médical de chaque patient (dossier-service) : id du dossier où enregistrer une consultation. */
  tousLesDossiers(): Observable<{ patientId: string; dossierId: number }[]> {
    return this.http.get<{ patientId: string; dossierId: number }[]>('/api/dossiers/patients').pipe(
      catchError(() => of([] as { patientId: string; dossierId: number }[]))
    );
  }

  patientsDuMedecin(medecinId: string): Observable<PatientMedecin[]> {
    return this.http
      .get<PatientMedecin[]>(`/api/dossiers/medecin/${encodeURIComponent(medecinId)}/patients`)
      .pipe(catchError(() => of([] as PatientMedecin[])));
  }

  /** « Prénom Nom » du patient, ou son identifiant si user-service ne répond pas. Mis en cache. */
  nom(patientId: string): Observable<string> {
    let nom$ = this.noms.get(patientId);
    if (!nom$) {
      nom$ = this.http.get<{ nom?: string; prenom?: string }>(`/api/utilisateurs/${encodeURIComponent(patientId)}`).pipe(
        map(u => `${u.prenom ?? ''} ${u.nom ?? ''}`.trim() || patientId),
        catchError(() => of(patientId)),
        shareReplay(1)
      );
      this.noms.set(patientId, nom$);
    }
    return nom$;
  }

  /** Noms de plusieurs patients : { 'patient-ahmed': 'Ahmed Ben Ali', ... } */
  noms$(patientIds: string[]): Observable<Record<string, string>> {
    const uniques = [...new Set(patientIds.filter(Boolean))];
    if (!uniques.length) return of({});
    return forkJoin(uniques.map(id => this.nom(id).pipe(map(nom => [id, nom] as const)))).pipe(
      map(paires => Object.fromEntries(paires))
    );
  }
}

/** « Ahmed Ben Ali » -> « AB » */
export function initiales(nom: string): string {
  const mots = (nom || '?').replace(/[-_]/g, ' ').split(' ').filter(Boolean);
  return (mots.length > 1 ? mots[0][0] + mots[1][0] : (mots[0] ?? '?').slice(0, 2)).toUpperCase();
}
