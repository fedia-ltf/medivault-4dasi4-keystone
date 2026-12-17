import { ChangeDetectionStrategy, Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { catchError, of } from 'rxjs';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { toSignal } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { Icon } from '../../../../shared/icon';
import { CountUp } from '../../../../shared/count-up';
import { Hero } from '../../components/hero';
import { SidePanel } from '../../components/side-panel';
import { Pagination, paginer } from '../../components/pagination';
import { QuotaBar } from '../../components/quota-bar';
import { CategorieBadge } from '../../components/categorie-badge';
import {
  Attribution, CATEGORIES, Categorie, MedicamentSensible, ResultatLot, VenteSensible, categorieInfo, libelleMois, MotifRefus, NiveauPrevision, NiveauRisque } from '../../models/sensible.model';
import { SensibleService } from '../../services/sensible.service';

type Onglet = 'catalogue' | 'quotas' | 'ventes';

/** L'ordonnance qui justifie une vente, lue dans ordonnance-service (GET /api/ordonnances/{id}) */
interface OrdonnanceJustif {
  code: string; statut: string; medecinId: string; dateEmission: string; dateExpiration: string;
  lignes: { nomMedicament: string; posologie: string; quantite: number; quantiteDelivree: number }[];
}
interface Justification { chargement: boolean; ordonnance: OrdonnanceJustif | null; patient: string; medecin: string; }

const auMoinsUn = (c: AbstractControl): ValidationErrors | null => (c.value?.length ? null : { vide: true });
const normaliser = (s: string) => s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().trim();

// Espace administrateur : catalogue des médicaments sensibles, quotas des pharmacies et ventes.
// L'admin gère tout (CRUD) ; les formulaires sont des Reactive Forms avec validation.
import { Regle } from '../../../../shared/regle';
import { ListeDeroulante, OptionListe } from '../../../../shared/liste-deroulante';
import { ChoixMois } from '../../../../shared/choix-mois';
import { REGEX, format } from '../../../../shared/validation';
@Component({
  selector: 'mv-medicaments-admin',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, DatePipe, Icon, CountUp, Hero, SidePanel, QuotaBar, CategorieBadge, Regle, ListeDeroulante, ChoixMois, Pagination],
  templateUrl: './medicaments-admin-page.html'
})
export class MedicamentsAdminPage {
  protected s = inject(SensibleService);
  private fb = inject(FormBuilder);
  private http = inject(HttpClient);

  // ---------- Justification d'une vente : vraie ordonnance (ordonnance-service) et vrais noms (user-service) ----------
  protected justification = signal<Justification | null>(null);
  private readonly chargerJustification = effect(() => {
    const v = this.detailVente();
    untracked(() => {
      if (!v) { this.justification.set(null); return; }
      this.justification.set({ chargement: true, ordonnance: null, patient: v.patientId, medecin: '' });
      this.nomDe(v.patientId, nom => this.justification.update(j => j && { ...j, patient: nom }));
      this.http.get<OrdonnanceJustif>(`/api/ordonnances/${v.ordonnanceId}`).pipe(catchError(() => of(null))).subscribe(o => {
        this.justification.update(j => j && { ...j, chargement: false, ordonnance: o, medecin: o?.medecinId ?? '' });
        if (o) this.nomDe(o.medecinId, nom => this.justification.update(j => j && { ...j, medecin: nom }));
      });
    });
  });

  /** Le nom affiché d'un compte du user-service (« Dr Karim Trabelsi »), sinon son identifiant */
  private nomDe(id: string, appliquer: (nom: string) => void) {
    this.http.get<{ nom: string; prenom: string; role: string }>(`/api/utilisateurs/${encodeURIComponent(id)}`)
      .pipe(catchError(() => of(null)))
      .subscribe(u => u && appliquer(`${u.role === 'MEDECIN' ? 'Dr ' : ''}${u.prenom} ${u.nom}`.trim()));
  }

  protected readonly categories = CATEGORIES;
  protected readonly libelleMois = libelleMois;
  protected readonly categorieInfo = categorieInfo;

  protected onglet = signal<Onglet>('catalogue');
  protected filtreCat = signal<Categorie | null>(null);
  protected recherche = signal('');
  protected pret = signal(false);
  protected toast = signal<{ texte: string; ok: boolean } | null>(null);

  // ---------- Panneaux ----------
  protected detailMed = signal<MedicamentSensible | null>(null);
  protected fiche = signal<number | null>(null);
  protected detailVente = signal<VenteSensible | null>(null);
  protected formMedOuvert = signal(false);
  protected enEdition = signal<number | null>(null);
  protected lotOuvert = signal(false);
  protected quotaEdite = signal<Attribution | null>(null);
  protected aSupprimer = signal<{ type: 'med' | 'quota'; id: number; libelle: string } | null>(null);
  protected envoi = signal(false);
  protected erreurForm = signal('');
  protected resultatLot = signal<ResultatLot | null>(null);
  protected recherchePharma = signal('');

  // ---------- Formulaires (Reactive Forms) ----------
  protected formMed = this.fb.nonNullable.group({
    // mêmes règles que medicament-service (MedicamentSensibleDtos.Requete)
    nomCommercial: ['', [Validators.required, Validators.minLength(2), Validators.maxLength(120), format(REGEX.contientLettre, 'lettre')]],
    dci: ['', [Validators.required, Validators.minLength(3), Validators.maxLength(120), format(REGEX.lettres, 'lettres')]],
    categorie: ['' as Categorie | '', Validators.required],
    description: ['', [Validators.required, Validators.minLength(10), Validators.maxLength(1000)]],
    precautions: ['', [Validators.required, Validators.minLength(5), Validators.maxLength(1000)]]
  });
  protected formLot = this.fb.group({
    medicamentId: [null as number | null, Validators.required],
    mois: [this.s.moisCourant, [Validators.required, (c: AbstractControl) => (c.value && c.value < this.s.moisCourant ? { moisPasse: true } : null)]],
    quantite: [null as number | null, [Validators.required, Validators.min(1), Validators.max(10000), Validators.pattern(/^\d+$/)]],
    pharmacieIds: [[] as number[], auMoinsUn],
    // l'administrateur choisit : le quota revient chaque mois, ou seulement pour ce mois
    renouvelable: [false]
  });
  protected formQuota = this.fb.nonNullable.group({ quantite: [1, [Validators.required, Validators.min(1), Validators.max(10000), Validators.pattern(/^\d+$/)]], renouvelable: [false] });
  private lotValeurs = toSignal(this.formLot.valueChanges, { initialValue: this.formLot.getRawValue() });

  // ---------- Données affichées ----------
  protected comptes = computed(() => CATEGORIES.map(c => ({ ...c, nb: this.s.medicaments().filter(m => m.categorie === c.cle).length })));

  protected catalogue = computed(() => {
    const q = normaliser(this.recherche()), c = this.filtreCat();
    return this.s.medicaments()
      .filter(m => (!c || m.categorie === c) && (!q || normaliser(`${m.nomCommercial} ${m.dci}`).includes(q)))
      .map(m => {
        const att = this.s.attributionsDuMois().filter(a => a.medicamentId === m.id);
        return { m, nbPharmacies: att.length, vendus: att.reduce((t, a) => t + a.quantiteVendue, 0) };
      });
  });

  protected quotasParPharmacie = computed(() =>
    this.s.pharmacies.map(p => {
      const quotas = this.s.attributionsDuMois().filter(a => a.pharmacieId === p.id);
      return {
        p, quotas, attribue: quotas.reduce((t, a) => t + a.quantiteAttribuee, 0), vendu: quotas.reduce((t, a) => t + a.quantiteVendue, 0),
        avert: quotas.reduce((t, a) => t + a.avertissements, 0), statut: this.s.statutPharmacie(p.id)
      };
    }).filter(l => l.quotas.length)
  );

  // ---------- Surveillance : pharmacies à surveiller, ventes refusées, prévision ----------
  protected aSurveiller = computed(() => this.s.risques().filter(r => r.niveau !== 'FAIBLE'));
  protected refusRecents = computed(() => this.s.refus());
  protected libelleMotif(m: MotifRefus) {
    return { PHARMACIE_INACTIVE: 'Pharmacie inactive', AUCUN_QUOTA: 'Aucun quota', PHARMACIE_SUSPENDUE: 'Pharmacie suspendue',
      ORDONNANCE_NON_JUSTIFIEE: 'Ordonnance non justifiée', QUOTA_EPUISE: 'Quota épuisé', ALLERGIE_PATIENT: 'Allergie du patient',
      MEDICAMENT_RETIRE: 'Médicament retiré' }[m];
  }
  protected tonRisque(n: NiveauRisque) { return n === 'ELEVE' ? 'bg-rose-50 text-rose-700' : n === 'MOYEN' ? 'bg-sky-50 text-sky-700' : 'bg-emerald-50 text-emerald-700'; }
  protected libelleRisque(n: NiveauRisque) { return { FAIBLE: 'Faible', MOYEN: 'À surveiller', ELEVE: 'Risque élevé' }[n]; }
  protected tonPrevision(n: NiveauPrevision) { return n === 'ALERTE' || n === 'EPUISE' ? 'bg-rose-50 text-rose-800' : n === 'A_SURVEILLER' ? 'bg-sky-50 text-sky-900' : 'bg-emerald-50 text-emerald-800'; }

  // choix des listes déroulantes (mv-liste-deroulante)
  protected optionsMedicaments = computed<OptionListe<number>[]>(() =>
    this.s.medicaments().map(m => ({ valeur: m.id, libelle: m.nomCommercial })));
  protected optionsFiltreMedicament = computed<OptionListe<number>[]>(() =>
    [{ valeur: 0, libelle: 'Tous les médicaments' }, ...this.optionsMedicaments()]);
  /** les pharmacies arrivent du user-service après le chargement : la liste est relue à chaque affichage */
  protected optionsFiltrePharmacie(): OptionListe<number>[] {
    return [{ valeur: 0, libelle: 'Toutes les pharmacies' }, ...this.s.pharmacies.map(p => ({ valeur: p.id, libelle: p.nom }))];
  }

  protected fPharma = signal(0);
  protected fMed = signal(0);
  /** filtre des ventes : un mois (« 2026-11 ») ou un jour (« 2026-11-29 ») ; rien après aujourd'hui (pas encore de ventes) */
  protected fMois = signal(this.s.moisCourant);
  protected readonly aujourdhui = new Date().toLocaleDateString('sv-SE');
  protected ventesFiltrees = computed(() =>
    this.s.ventes().filter(v =>
      (!this.fPharma() || v.pharmacieId === this.fPharma()) &&
      (!this.fMed() || v.medicamentId === this.fMed()) &&
      (!this.fMois() || v.date.startsWith(this.fMois()))
    )
  );

  // ---------- Pagination des tableaux ----------
  protected pCatalogue = paginer(this.catalogue, 10);
  protected pQuotas = paginer(this.quotasParPharmacie, 8);
  protected pVentes = paginer(this.ventesFiltrees, 10);
  protected pRefus = paginer(this.refusRecents, 8);

  protected pharmaciesDuMed = computed(() => {
    const m = this.detailMed();
    return m ? this.s.attributionsDuMois().filter(a => a.medicamentId === m.id).map(a => ({ a, p: this.s.pharmacie(a.pharmacieId)! })) : [];
  });

  protected fichePharmacie = computed(() => {
    const id = this.fiche();
    if (id === null) return null;
    const quotas = this.s.attributionsDuMois().filter(a => a.pharmacieId === id).map(a => ({ a, m: this.s.medicament(a.medicamentId)! }));
    const attribue = quotas.reduce((t, q) => t + q.a.quantiteAttribuee, 0), vendu = quotas.reduce((t, q) => t + q.a.quantiteVendue, 0);
    return {
      p: this.s.pharmacie(id)!, statut: this.s.statutPharmacie(id), quotas, attribue, vendu,
      taux: attribue ? Math.round((vendu / attribue) * 100) : 0, avert: quotas.reduce((t, q) => t + q.a.avertissements, 0),
      ventes: this.s.ventes().filter(v => v.pharmacieId === id).slice(0, 6)
    };
  });

  protected pharmaciesFiltrees = computed(() => {
    const q = normaliser(this.recherchePharma());
    return this.s.pharmacies.filter(p => !q || normaliser(`${p.nom} ${p.ville}`).includes(q));
  });
  protected resume = computed(() => {
    const v = this.lotValeurs();
    const n = v.pharmacieIds?.length ?? 0, med = this.s.medicament(Number(v.medicamentId));
    if (!n || !v.quantite || !med || !v.mois) return '';
    return `${n} pharmacie${n > 1 ? 's' : ''} recevr${n > 1 ? 'ont' : 'a'} ${v.quantite} ${med.nomCommercial} en ${libelleMois(v.mois)}`;
  });
  protected nomMedLot = computed(() => this.s.medicament(Number(this.lotValeurs().medicamentId))?.nomCommercial ?? '');

  constructor() {
    this.s.charger().subscribe();
    setTimeout(() => this.pret.set(true), 300);
  }

  // ---------- Aides d'affichage ----------
  protected msg(c: AbstractControl | null) {
    if (!c || !(c.touched || c.dirty) || !c.errors) return '';
    if (c.errors['required']) return 'Ce champ est obligatoire.';
    if (c.errors['minlength']) return `Au moins ${c.errors['minlength'].requiredLength} caractères.`;
    if (c.errors['maxlength']) return `Au plus ${c.errors['maxlength'].requiredLength} caractères.`;
    if (c.errors['lettre']) return 'Le nom doit contenir des lettres (pas seulement des chiffres).';
    if (c.errors['lettres']) return 'Lettres seulement : pas de chiffres ni de symboles.';
    if (c.errors['min']) return 'La valeur doit être supérieure à 0.';
    if (c.errors['max']) return `Au plus ${c.errors['max'].max.toLocaleString('fr-FR')} boîtes.`;
    if (c.errors['pattern']) return 'Un nombre entier, sans virgule.';
    if (c.errors['moisPasse']) return 'Le mois ne peut pas être déjà passé.';
    if (c.errors['vide']) return 'Sélectionnez au moins une pharmacie.';
    return 'Valeur invalide.';
  }
  protected nbJours(date: string) { return new Date(date); }
  protected tauxVente(a: Attribution) { return a.quantiteAttribuee ? Math.round((a.quantiteVendue / a.quantiteAttribuee) * 100) : 0; }

  private notifier(texte: string, ok = true) {
    this.toast.set({ texte, ok });
    setTimeout(() => this.toast.set(null), 3500);
  }

  // ---------- Médicament : ajout, modification ----------
  protected ouvrirAjout() {
    this.enEdition.set(null);
    this.formMed.reset({ nomCommercial: '', dci: '', categorie: '', description: '', precautions: '' });
    this.erreurForm.set('');
    this.formMedOuvert.set(true);
  }
  protected ouvrirEdition(m: MedicamentSensible) {
    this.detailMed.set(null);
    this.enEdition.set(m.id);
    this.formMed.reset({ nomCommercial: m.nomCommercial, dci: m.dci, categorie: m.categorie, description: m.description, precautions: m.precautions });
    this.erreurForm.set('');
    this.formMedOuvert.set(true);
  }
  protected choisirCategorie(c: Categorie) {
    this.formMed.controls.categorie.setValue(c);
    this.formMed.controls.categorie.markAsTouched();
  }
  protected enregistrerMed() {
    if (this.formMed.invalid) { this.formMed.markAllAsTouched(); return; }
    const v = this.formMed.getRawValue();
    const corps = { ...v, categorie: v.categorie as Categorie };
    const id = this.enEdition();
    this.envoi.set(true);
    (id === null ? this.s.creerMedicament(corps) : this.s.modifierMedicament(id, corps)).subscribe({
      next: m => {
        this.envoi.set(false);
        this.formMedOuvert.set(false);
        this.notifier(id === null ? `${m.nomCommercial} ajouté au catalogue` : `${m.nomCommercial} mis à jour`);
      },
      error: e => {
        this.envoi.set(false);
        this.erreurForm.set(e?.status === 409 ? 'Ce médicament existe déjà dans le catalogue.' : 'Enregistrement impossible. Réessayez dans un instant.');
      }
    });
  }

  // ---------- Quotas : attribution en lot ----------
  protected ouvrirLot(med?: MedicamentSensible) {
    this.detailMed.set(null);
    this.fiche.set(null);
    this.formLot.reset({ medicamentId: med?.id ?? null, mois: this.s.moisCourant, quantite: null, pharmacieIds: [], renouvelable: false });
    this.recherchePharma.set('');
    this.resultatLot.set(null);
    this.erreurForm.set('');
    this.lotOuvert.set(true);
  }
  protected cocher(id: number) {
    const c = this.formLot.controls.pharmacieIds;
    const liste = c.value ?? [];
    c.setValue(liste.includes(id) ? liste.filter(x => x !== id) : [...liste, id]);
    c.markAsTouched();
  }
  protected estCochee(id: number) { return (this.lotValeurs().pharmacieIds ?? []).includes(id); }
  protected toutCocher() {
    const ids = this.pharmaciesFiltrees().map(p => p.id), c = this.formLot.controls.pharmacieIds;
    const tous = ids.every(id => (c.value ?? []).includes(id));
    c.setValue(tous ? (c.value ?? []).filter(x => !ids.includes(x)) : [...new Set([...(c.value ?? []), ...ids])]);
    c.markAsTouched();
  }
  protected validerLot() {
    if (this.formLot.invalid) { this.formLot.markAllAsTouched(); return; }
    const v = this.formLot.getRawValue();
    this.envoi.set(true);
    this.s.attribuerLot({ medicamentId: Number(v.medicamentId), mois: v.mois!, quantite: Number(v.quantite), pharmacieIds: v.pharmacieIds!, renouvelable: !!v.renouvelable }).subscribe({
      next: r => { this.envoi.set(false); this.resultatLot.set(r); },
      error: () => { this.envoi.set(false); this.erreurForm.set('Attribution impossible. Réessayez dans un instant.'); }
    });
  }

  // ---------- Quotas : modification d'un quota ----------
  protected ouvrirQuota(a: Attribution) {
    this.quotaEdite.set(a);
    this.formQuota.reset({ quantite: a.quantiteAttribuee, renouvelable: a.renouvelable });
  }
  protected enregistrerQuota() {
    const a = this.quotaEdite();
    if (!a) return;
    if (this.formQuota.invalid) { this.formQuota.markAllAsTouched(); return; }
    const v = this.formQuota.getRawValue();
    this.s.modifierAttribution(a.id, v.quantite, v.renouvelable).subscribe(() => {
      this.quotaEdite.set(null);
      this.notifier('Quota mis à jour');
    });
  }

  // ---------- Suppression avec confirmation ----------
  protected demanderSuppression(type: 'med' | 'quota', id: number, libelle: string) { this.aSupprimer.set({ type, id, libelle }); }
  protected confirmerSuppression() {
    const x = this.aSupprimer();
    if (!x) return;
    (x.type === 'med' ? this.s.supprimerMedicament(x.id) : this.s.supprimerAttribution(x.id)).subscribe({
      next: () => { this.aSupprimer.set(null); this.detailMed.set(null); this.notifier(`${x.libelle} supprimé`); },
      error: () => { this.aSupprimer.set(null); this.notifier('Suppression impossible', false); }
    });
  }

  // ---------- Retrait du marché (rappel de lot, interdiction) ----------
  protected aRetirer = signal<MedicamentSensible | null>(null);
  protected motifRetrait = signal('');
  protected retraitEnCours = signal(false);
  protected demanderRetrait(m: MedicamentSensible) { this.motifRetrait.set(''); this.aRetirer.set(m); }
  protected confirmerRetrait() {
    const m = this.aRetirer();
    const motif = this.motifRetrait().trim();
    if (!m || motif.length < 5) return;
    this.retraitEnCours.set(true);
    this.s.retirerMedicament(m.id, motif).subscribe({
      next: r => {
        this.retraitEnCours.set(false);
        this.aRetirer.set(null);
        if (this.detailMed()?.id === r.id) this.detailMed.set(r);
        this.notifier(`${m.nomCommercial} retiré du marché · soin à domicile prévenu`);
      },
      error: e => {
        this.retraitEnCours.set(false);
        this.aRetirer.set(null);
        this.notifier(e?.error?.detail ?? 'Retrait impossible', false);
      }
    });
  }
}
