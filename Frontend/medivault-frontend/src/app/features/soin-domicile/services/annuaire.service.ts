import { Injectable, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError, map, of } from 'rxjs';
import { PHARMACIES, Pharmacie } from '../models/visite.model';

/** Patient enregistré dans user-service (GET /api/utilisateurs/patients). */
export interface PatientAnnuaire {
  id: string;
  nom?: string;
  prenom?: string;
  email: string;
  adresse?: string;
  ville?: string;
}

interface CompteApi {
  id: string;
  nom?: string;
  prenom?: string;
  email: string;
  nomEtablissement?: string;
  adresse?: string;
  ville?: string;
}

/**
 * Comptes réels de user-service utilisés par le soin à domicile :
 * pharmacies (GET /api/professionnels?type=PHARMACIEN), patients et adresse du domicile.
 */
@Injectable({ providedIn: 'root' })
export class AnnuaireSoinService {
  private readonly http = inject(HttpClient);

  /** Pharmacies proposées dans les formulaires (pharmacies de démonstration tant que user-service n'a pas répondu). */
  readonly pharmacies = signal<Pharmacie[]>([...PHARMACIES]);
  private pharmaciesChargees = false;

  chargerPharmacies(): void {
    if (this.pharmaciesChargees) return;
    this.http.get<CompteApi[]>('/api/professionnels', { params: { type: 'PHARMACIEN' } }).pipe(
      map(comptes => comptes.map(c => ({
        id: c.id,
        nom: c.nomEtablissement || `${c.prenom ?? ''} ${c.nom ?? ''}`.trim() || c.email,
        adresse: [c.adresse, c.ville].filter(Boolean).join(', ') || undefined
      })).sort((a, b) => a.nom.localeCompare(b.nom, 'fr'))),
      catchError(() => of([] as Pharmacie[]))
    ).subscribe(liste => {
      if (!liste.length) return;                     // user-service arrêté : on garde la liste de démonstration
      this.pharmaciesChargees = true;
      PHARMACIES.splice(0, PHARMACIES.length, ...liste);   // nomPharmacie() et l'administration voient les vraies pharmacies
      this.pharmacies.set(liste);
    });
  }

  /** Patients actifs (triés par nom) avec leur e-mail et l'adresse de leur domicile. */
  patients(): Observable<PatientAnnuaire[]> {
    return this.http.get<PatientAnnuaire[]>('/api/utilisateurs/patients').pipe(catchError(() => of([] as PatientAnnuaire[])));
  }

  /** Profil d'un utilisateur (adresse du domicile du patient connecté). */
  profil(id: string): Observable<PatientAnnuaire | null> {
    return this.http.get<PatientAnnuaire>(`/api/utilisateurs/${encodeURIComponent(id)}`).pipe(catchError(() => of(null)));
  }

  /** Enregistre l'adresse du domicile : le médecin la reprend pour les suivis à domicile. */
  enregistrerAdresse(id: string, adresse: string): Observable<PatientAnnuaire | null> {
    return this.http.patch<PatientAnnuaire>(`/api/utilisateurs/${encodeURIComponent(id)}/adresse`, { adresse })
      .pipe(catchError(() => of(null)));
  }
}

/** Adresse complète d'un patient (« 8 rue Ibn Khaldoun, Ariana »), ou '' s'il n'en a pas. */
export function adressePatient(p: PatientAnnuaire | null | undefined): string {
  if (!p?.adresse?.trim()) return '';
  const adresse = p.adresse.trim();
  return p.ville && !adresse.toLowerCase().includes(p.ville.toLowerCase()) ? `${adresse}, ${p.ville}` : adresse;
}

/** « Ahmed Ben Ali » (ou l'e-mail si le nom manque). */
export function nomPatient(p: PatientAnnuaire): string {
  return `${p.prenom ?? ''} ${p.nom ?? ''}`.trim() || p.email;
}
