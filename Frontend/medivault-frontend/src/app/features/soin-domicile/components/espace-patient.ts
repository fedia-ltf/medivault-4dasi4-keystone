import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, effect, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { EMPTY, Subject, catchError, debounceTime, of, switchMap } from 'rxjs';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Icon } from '../../../shared/icon';
import { AuthService } from '../../../core/auth.service';
import { SoinService, messageErreur } from '../services/soin.service';
import { LocalisationService } from '../services/localisation.service';
import { AnnuaireSoinService, adressePatient } from '../services/annuaire.service';
import { OrdonnanceService } from '../../ordonnances/services/ordonnance.service';
import { LigneOrdonnance, Ordonnance } from '../../ordonnances/models/ordonnance.model';
import {
  RechercheVisites, STATUTS, StatutVisite, TYPES_SOIN, Visite, VisiteRequest, libelleSoin, lienCarte, nomPharmacie,
  ordonnanceObligatoire
} from '../models/visite.model';

// Espace patient : demander un soin à domicile, suivre sa confirmation et l'infirmier affecté
@Component({
  selector: 'mv-espace-patient',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DatePipe, Icon],
  templateUrl: './espace-patient.html'
})
export class EspacePatient implements OnInit {
  private soin = inject(SoinService);
  private auth = inject(AuthService);
  private localisation = inject(LocalisationService);
  private annuaire = inject(AnnuaireSoinService);
  private destroyRef = inject(DestroyRef);
  private ordonnances = inject(OrdonnanceService);
  private http = inject(HttpClient);

  // Ordonnances encore utilisables (VALIDEE ou PARTIELLEMENT_DELIVREE, non expirées) et catalogue des médicaments sensibles
  protected readonly mesOrdonnances = signal<Ordonnance[]>([]);
  protected readonly ordonnanceChoisie = signal<Ordonnance | null>(null);
  // '' | 'chargement' | 'indisponible' : ordonnance-service arrêté ne doit pas ressembler à « aucune ordonnance »
  protected readonly etatOrdonnances = signal<'' | 'chargement' | 'indisponible'>('');
  private readonly sensibles = signal<Map<number, string>>(new Map());

  protected readonly typesSoin = TYPES_SOIN;
  protected readonly pharmacies = this.annuaire.pharmacies;
  // Adresse du domicile enregistrée dans le profil : reprise par le médecin pour les suivis à domicile
  protected readonly adresseDomicile = signal('');
  protected readonly statuts = STATUTS;
  protected readonly libelleSoin = libelleSoin;
  protected readonly nomPharmacie = nomPharmacie;
  protected readonly lienCarte = lienCarte;

  protected readonly visites = signal<Visite[]>([]);
  protected readonly message = signal('');
  protected readonly erreur = signal('');
  // État de la localisation automatique : '' | 'recherche' | 'ok' | message d'erreur
  protected readonly etatPosition = signal('');

  // ---------- Recherche dans mes demandes (/api/visites/recherche?patientId=...) ----------
  protected readonly listeStatuts = Object.entries(STATUTS).map(([valeur, s]) => ({ valeur: valeur as StatutVisite, libelle: s.libelle }));
  protected filtre: RechercheVisites = this.filtreVide();
  protected readonly resultats = signal<Visite[] | null>(null);       // null = pas de recherche
  private readonly recherche$ = new Subject<RechercheVisites>();

  // Les demandes les plus récentes en premier
  protected readonly mesVisites = computed(() =>
    [...(this.resultats() ?? this.visites())].sort((a, b) => b.date.localeCompare(a.date)));

  protected demande: VisiteRequest = this.demandeVide();

  private get patientId(): string { return this.auth.utilisateur()?.id ?? this.auth.utilisateur()?.email ?? ''; }

  constructor() {
    effect(() => {
      const liste = this.pharmacies();
      if (liste.length && !liste.some(p => p.id === this.demande.pharmacieId)) this.demande.pharmacieId = liste[0].id;
    });
  }

  ngOnInit(): void {
    this.annuaire.chargerPharmacies();
    if (this.auth.utilisateur()?.id) {
      this.annuaire.profil(this.patientId).subscribe(p => {
        const adresse = adressePatient(p);
        this.adresseDomicile.set(adresse);
        if (adresse && !this.demande.adresse) this.demande.adresse = adresse;   // en attendant (ou à défaut de) la position GPS
      });
    }
    this.recherche$.pipe(
      debounceTime(300),
      switchMap(f => this.soin.rechercher(f).pipe(catchError(e => { this.afficherErreur(e); return EMPTY; }))),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(v => this.resultats.set(v));
    this.charger();
    this.chargerOrdonnances();
    this.localiser();             // l'adresse se remplit toute seule avec la position actuelle
  }

  /** Position actuelle du patient : remplit l'adresse et joint les coordonnées GPS. */
  protected localiser(): void {
    this.etatPosition.set('recherche');
    this.localisation.positionActuelle()
      .then(p => {
        this.demande.adresse = p.adresse;
        this.demande.latitude = p.latitude;
        this.demande.longitude = p.longitude;
        this.etatPosition.set('ok');
      })
      .catch((e: Error) => this.etatPosition.set(e.message));
  }

  protected retirerPosition(): void {
    this.demande.latitude = undefined;
    this.demande.longitude = undefined;
    this.etatPosition.set('');
  }

  protected charger(): void {
    if (this.etatOrdonnances() === 'indisponible') this.chargerOrdonnances();   // « Actualiser » réessaie aussi
    this.soin.lister({ patientId: this.patientId }).subscribe({
      next: v => this.visites.set(v),
      error: e => this.afficherErreur(e)
    });
    this.rechercher();
  }

  /** Recherche dans MES demandes seulement : le patientId est toujours envoyé. */
  protected rechercher(): void {
    const { q, statut, typeSoin } = this.filtre;
    if (!q?.trim() && !statut && !typeSoin) { this.resultats.set(null); return; }
    this.recherche$.next({ ...this.filtre, patientId: this.patientId });
  }

  protected effacerRecherche(): void {
    this.filtre = this.filtreVide();
    this.resultats.set(null);
  }

  private filtreVide(): RechercheVisites { return { q: '', statut: '', typeSoin: '' }; }

  protected ordonnanceObligatoire(): boolean { return ordonnanceObligatoire(this.demande.typeSoin); }

  /** Mes ordonnances valides (ordonnance-service) et le catalogue des médicaments sensibles (medicament-service). */
  protected chargerOrdonnances(): void {
    if (!this.auth.utilisateur()?.id) return;
    const aujourdhui = new Date().toISOString().slice(0, 10);
    this.etatOrdonnances.set('chargement');
    this.ordonnances.parPatient(this.patientId).subscribe({
      next: liste => {
        this.etatOrdonnances.set('');
        this.mesOrdonnances.set(liste.filter(o =>
          ['VALIDEE', 'PARTIELLEMENT_DELIVREE'].includes(o.statut) && (!o.dateExpiration || o.dateExpiration >= aujourdhui)));
      },
      error: () => { this.etatOrdonnances.set('indisponible'); this.mesOrdonnances.set([]); }
    });
    this.http.get<{ id: number; nomCommercial: string }[]>('/api/medicaments-sensibles')
      .pipe(catchError(() => of([] as { id: number; nomCommercial: string }[])))
      .subscribe(l => this.sensibles.set(new Map(l.map(m => [m.id, m.nomCommercial]))));
  }

  protected choisirOrdonnance(id: number | undefined): void {
    const o = this.mesOrdonnances().find(x => x.id === Number(id)) ?? null;
    this.ordonnanceChoisie.set(o);
    this.demande.medicamentId = undefined;
    this.demande.medicamentSensible = false;
    if (o?.lignes.length === 1) this.choisirMedicament(o.lignes[0].medicamentId);   // un seul médicament : choisi d'office
  }

  /** Le médicament injecté vient de l'ordonnance ; s'il est au catalogue des sensibles, la vente sera déclarée. */
  protected choisirMedicament(id: number | undefined): void {
    const ligne = this.ordonnanceChoisie()?.lignes.find(l => l.medicamentId === Number(id));
    this.demande.medicamentId = ligne?.medicamentId;
    this.demande.medicamentSensible = !!ligne && this.estSensible(ligne);
    if (ligne) this.demande.dose = ligne.nomMedicament + (ligne.posologie ? ' — ' + ligne.posologie : '');
  }

  protected estSensible(l: LigneOrdonnance): boolean { return this.sensibles().has(l.medicamentId); }

  protected libelleOrdonnance(o: Ordonnance): string {
    const date = o.dateEmission ? o.dateEmission.split('-').reverse().join('/') : '';
    return `${o.code} · ${date} · ${o.lignes.map(l => l.nomMedicament).join(', ')}`;
  }

  protected libelleLigne(l: LigneOrdonnance): string {
    return l.nomMedicament + (l.posologie ? ' — ' + l.posologie : '') + (this.estSensible(l) ? ' · médicament sensible' : '');
  }

  protected envoyer(): void {
    const injection = this.demande.typeSoin === 'INJECTION';
    const requete: VisiteRequest = {
      ...this.demande,
      patientId: this.patientId,
      ordonnanceId: this.ordonnanceObligatoire() ? this.demande.ordonnanceId : undefined,
      medicamentId: injection ? this.demande.medicamentId : undefined,
      medicamentSensible: injection && this.demande.medicamentSensible
    };
    this.soin.demander(requete).subscribe({
      next: () => {
        this.succes('Demande envoyée à ' + nomPharmacie(this.demande.pharmacieId) + '. Vous serez informé dès qu\'un infirmier est affecté.');
        const { adresse, latitude, longitude } = this.demande;   // on garde la position pour la prochaine demande
        this.memoriserAdresse(adresse);
        this.demande = { ...this.demandeVide(), adresse, latitude, longitude };
        this.ordonnanceChoisie.set(null);
        this.charger();
      },
      error: e => this.afficherErreur(e)
    });
  }

  /** L'adresse d'une demande devient l'adresse du domicile : le médecin n'a plus à la taper. */
  private memoriserAdresse(adresse: string): void {
    const nouvelle = adresse?.trim();
    if (!nouvelle || nouvelle === this.adresseDomicile() || !this.auth.utilisateur()?.id) return;
    this.annuaire.enregistrerAdresse(this.patientId, nouvelle).subscribe(p => {
      if (p) this.adresseDomicile.set(adressePatient(p));
    });
  }

  protected annuler(v: Visite): void {
    this.soin.annuler(v.id).subscribe({
      next: () => { this.succes('Demande annulée.'); this.charger(); },
      error: e => this.afficherErreur(e)
    });
  }

  private demandeVide(): VisiteRequest {
    return { patientId: '', pharmacieId: this.pharmacies()[0]?.id ?? '', date: '', adresse: '', typeSoin: 'INJECTION', medicamentSensible: false };
  }

  private succes(m: string): void { this.erreur.set(''); this.message.set(m); }
  private afficherErreur(e: HttpErrorResponse): void { this.message.set(''); this.erreur.set(messageErreur(e)); }
}
