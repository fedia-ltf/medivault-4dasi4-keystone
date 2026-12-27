import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  signal
} from '@angular/core';
import { DatePipe } from '@angular/common';
import { forkJoin } from 'rxjs';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Icon } from '../../../shared/icon';
import { CountUp } from '../../../shared/count-up';
import { DossiersScene } from '../components/dossiers-scene';
import {
  Consultation,
  ConsultationUpdateRequest,
  Dossier,
  FiltresConsultation,
  NouvelleConsultation,
  PageResponse
} from '../models/dossier.model';
import { DossierService } from '../services/dossier.service';
import { AuthService } from '../../../core/auth.service';
import { PatientMedecin, PatientsService, initiales } from '../../../core/patients.service';

export const PATIENT_DEFAUT = 'patient-ahmed';

@Component({
  selector: 'mv-dossiers-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DatePipe, Icon, DossiersScene, CountUp],
  templateUrl: './dossiers-page.html'
})
export class DossiersPage {
  /** Soins à domicile reçus (événement soin.realise de soin-domicile-service), du plus récent au plus ancien */
  protected soinsDomicile(d: Dossier) {
    return (d.liens ?? [])
      .filter(l => l.type === 'SOIN')
      .sort((a, b) => (b.date ?? '').localeCompare(a.date ?? ''));
  }

  /** Ordonnances ajoutées au dossier quand la pharmacie les valide ou les délivre */
  protected ordonnancesDossier(d: Dossier) {
    return (d.liens ?? [])
      .filter(l => l.type === 'ORDONNANCE')
      .sort((a, b) => (b.date ?? '').localeCompare(a.date ?? ''));
  }

  protected libelleStatutOrdonnance(statut?: string | null): string {
    // Lien plus ancien que le suivi du statut : il vient de OrdonnanceCreee, publié seulement pour une ordonnance VALIDEE
    statut = statut || 'VALIDEE';
    return ({
      VALIDEE: 'Validée',
      EN_ATTENTE_VERIFICATION: 'En attente de vérification',
      PARTIELLEMENT_DELIVREE: 'Partiellement délivrée',
      DELIVREE: 'Délivrée',
      EXPIREE: 'Expirée',
      ANNULEE: 'Annulée'
    } as Record<string, string>)[statut ?? ''] ?? 'Statut inconnu';
  }

  protected classeStatutOrdonnance(statut?: string | null): string {
    // Lien plus ancien que le suivi du statut : il vient de OrdonnanceCreee, publié seulement pour une ordonnance VALIDEE
    statut = statut || 'VALIDEE';
    return ({
      VALIDEE: 'bg-emerald-50 text-emerald-700 border-emerald-200',
      EN_ATTENTE_VERIFICATION: 'bg-amber-50 text-amber-700 border-amber-200',
      PARTIELLEMENT_DELIVREE: 'bg-violet-50 text-violet-700 border-violet-200',
      DELIVREE: 'bg-sky-50 text-sky-700 border-sky-200',
      EXPIREE: 'bg-rose-50 text-rose-700 border-rose-200',
      ANNULEE: 'bg-ink-100 text-ink-500 border-ink-200 line-through'
    } as Record<string, string>)[statut ?? ''] ?? 'bg-ink-50 text-ink-600 border-ink-200';
  }

  /** « Soin INJECTION » -> « Injection » */
  protected libelleSoin(libelle: string): string {
    const t = (libelle ?? '').replace(/^Soin\s+/, '').replace(/_/g, ' ').toLowerCase();
    return t.charAt(0).toUpperCase() + t.slice(1);
  }

  protected readonly api = inject(DossierService);
  private readonly auth = inject(AuthService);
  private readonly annuaire = inject(PatientsService);

  // ---------- Patients du médecin connecté (consultations dans dossier-service) ----------
  protected readonly mesPatients = signal<PatientMedecin[]>([]);
  protected readonly tousPatients = signal<string[]>([]);
  private readonly dossiersParPatient = signal<Record<string, number>>({});
  /** Patient choisi dans le formulaire « Nouvelle consultation » (parmi les patients du médecin) */
  protected readonly patientConsultation = signal<string>('');
  protected readonly nomsPatients = signal<Record<string, string>>({});
  /** Patients dont le nom, le prénom ou l'identifiant contient la saisie (liste affichée sous le champ). */
  protected readonly resultatsRecherche = computed(() => {
    const q = this.patientIdSaisi().trim().toLowerCase();
    if (!q) return [] as string[];
    const noms = this.nomsPatients();
    return this.tousPatients().filter(id => (noms[id] ?? '').toLowerCase().includes(q) || id.toLowerCase().includes(q));
  });
  protected readonly initiales = initiales;

  // ---------- Médecin connecté ----------
  /** Seul un compte MEDECIN peut ajouter, modifier ou supprimer une consultation. */
  protected readonly estMedecin = computed(() => this.auth.role() === 'MEDECIN' && !!this.auth.id());
  /** Id du compte dans user-service (renvoyé par POST /api/auth/login) : envoyé comme medecinId. */
  protected readonly medecinConnecteId = computed(() => (this.estMedecin() ? this.auth.id() ?? '' : ''));
  /** Prénom + nom du médecin connecté, affiché en lecture seule dans le formulaire. */
  protected readonly medecinConnecteNom = computed(() => (this.estMedecin() ? this.auth.nom() : ''));
  protected readonly messageReserveMedecin =
    'Seul un médecin connecté peut ajouter, modifier ou supprimer une consultation.';

  // ---------- Patient actif ----------
  // Un patient connecté ne voit QUE son propre dossier ; les autres rôles démarrent sur le patient de démonstration
  private readonly patientParDefaut = this.auth.role() === 'PATIENT' && this.auth.id() ? this.auth.id()! : PATIENT_DEFAUT;
  protected readonly patientId = signal<string>(this.patientParDefaut);
  protected patientIdSaisi = signal<string>(this.patientParDefaut);

  // ---------- État du dossier (synthèse) ----------
  protected dossier = signal<Dossier | null>(null);
  protected chargement = signal<boolean>(true);
  protected erreur = signal<{ status: number; message: string; detail?: string } | null>(null);

  // ---------- Pagination et filtres des consultations ----------
  protected pageCourante = signal<number>(0);
  protected taillePage = signal<number>(10);
  protected totalElements = signal<number>(0);
  protected totalPages = signal<number>(0);
  protected consultationsPage = signal<Consultation[]>([]);
  protected chargementConsultations = signal<boolean>(false);

  // Filtres actifs
  protected filtreMedecinId = signal<string>('');
  protected filtreDu = signal<string>('');
  protected filtreAu = signal<string>('');
  // Filtres en cours de saisie (avant d'appuyer sur Filtrer)
  protected saisieFiltreMedecin = signal<string>('');
  protected saisieFiltredu = signal<string>('');
  protected saisieFiltreAu = signal<string>('');

  // ---------- Statistiques dérivées (sur la synthèse dossier) ----------
  protected stats = computed(() => {
    const d = this.dossier();
    const nbAllergies = d?.allergies?.length ?? 0;
    const totalConsultations = this.totalElements();

    return [
      { label: 'Groupe sanguin', texte: this.libelleGroupe(d?.groupeSanguin), icon: 'heart', ton: 'from-rose-50 to-white text-rose-600' },
      { label: 'Allergies connues', valeur: nbAllergies, icon: 'alert', ton: 'from-amber-50 to-white text-amber-600' },
      { label: 'Consultations', valeur: totalConsultations, icon: 'stethoscope', ton: 'from-aqua-50 to-white text-aqua-600' },
      { label: 'Page', texte: totalConsultations > 0 ? `${this.pageCourante() + 1}/${this.totalPages()}` : '—', icon: 'activity', ton: 'from-sky-50 to-white text-sky-600' }
    ];
  });

  // ---------- Formulaire (Ajout et Modification) ----------
  protected formulaireOuvert = signal<boolean>(false);
  protected enEdition = signal<Consultation | null>(null);
  protected soumissionEnCours = signal<boolean>(false);
  protected erreurFormulaire = signal<string | null>(null);

  protected saisie = {
    medecinId: '',
    motif: '',
    diagnostic: '',
    observations: '',
    analysesDemandeesStr: ''
  };

  // ---------- Modale de confirmation de suppression ----------
  protected aSupprimer = signal<Consultation | null>(null);
  protected suppressionEnCours = signal<boolean>(false);
  protected erreurSuppression = signal<string | null>(null);

  // ---------- Notifications ----------
  protected toast = signal<string | null>(null);

  // ---------- Informations médicales (groupe sanguin, allergies, antécédents) : saisies par le médecin ----------
  protected readonly groupesSanguins = [
    { valeur: 'A_POSITIF', libelle: 'A+' }, { valeur: 'A_NEGATIF', libelle: 'A−' },
    { valeur: 'B_POSITIF', libelle: 'B+' }, { valeur: 'B_NEGATIF', libelle: 'B−' },
    { valeur: 'AB_POSITIF', libelle: 'AB+' }, { valeur: 'AB_NEGATIF', libelle: 'AB−' },
    { valeur: 'O_POSITIF', libelle: 'O+' }, { valeur: 'O_NEGATIF', libelle: 'O−' },
    { valeur: 'INCONNU', libelle: 'Inconnu' }
  ];
  protected readonly editionInfos = signal(false);
  protected readonly erreurInfos = signal('');
  protected readonly enregistrementInfos = signal(false);
  protected infos = { groupeSanguin: 'INCONNU', allergies: [] as string[], antecedents: '', nouvelleAllergie: '' };

  // ---------- Téléchargement PDF ----------
  protected pdfEnCours = signal<boolean>(false);
  protected erreurPdf = signal<string | null>(null);

  constructor() {
    this.charger();
    this.chargerMesPatients();
  }

  /** Médecin : les patients qu'il a reçus en consultation, pour ouvrir leur dossier en un clic. */
  protected chargerMesPatients() {
    const medecinId = this.medecinConnecteId();
    if (!medecinId) return;
    forkJoin({
      mes: this.annuaire.patientsDuMedecin(medecinId),
      tous: this.annuaire.tousLesPatients(),          // MongoDB (user-service)
      dossiers: this.annuaire.tousLesDossiers()       // id du dossier de chaque patient (dossier-service)
    }).subscribe(({ mes, tous, dossiers }) => {
      this.mesPatients.set(mes);
      this.tousPatients.set(tous);
      this.dossiersParPatient.set(Object.fromEntries(dossiers.map(p => [p.patientId, p.dossierId])));
      this.annuaire.noms$([...mes.map(p => p.patientId), ...tous])
        .subscribe(noms => this.nomsPatients.set(noms));
    });
  }

  protected nomPatient(patientId: string): string {
    return this.nomsPatients()[patientId] ?? patientId;
  }

  protected ouvrirPatient(patientId: string) {
    if (!patientId) return;
    this.patientIdSaisi.set(patientId);
    this.changerPatient();
  }

  // =========================================================
  // CHARGEMENT
  // =========================================================

  protected charger() {
    this.chargement.set(true);
    this.erreur.set(null);
    this.pageCourante.set(0);

    this.api.getDossier(this.patientId()).subscribe({
      next: (data: Dossier) => {
        this.dossier.set(data);
        this.chargement.set(false);
        this.chargerConsultations();
      },
      error: (err: unknown) => {
        this.dossier.set(null);
        this.chargement.set(false);
        this.erreur.set(this.api.formaterErreur(err));
      }
    });
  }

  protected chargerConsultations() {
    const d = this.dossier();
    if (!d) return;

    this.chargementConsultations.set(true);

    const filtres: FiltresConsultation = {};
    const med = this.filtreMedecinId().trim();
    const du  = this.filtreDu().trim();
    const au  = this.filtreAu().trim();
    if (med) filtres.medecinId = med;
    if (du)  filtres.du = du;
    if (au)  filtres.au = au;

    this.api.listerConsultations(d.id, {
      page: this.pageCourante(),
      size: this.taillePage(),
      ...filtres
    }).subscribe({
      next: (page: PageResponse<Consultation>) => {
        this.consultationsPage.set(page.content);
        this.totalElements.set(page.totalElements);
        this.totalPages.set(page.totalPages);
        this.chargementConsultations.set(false);
      },
      error: () => {
        this.chargementConsultations.set(false);
      }
    });
  }

  // =========================================================
  // NAVIGATION PATIENT
  // =========================================================

  protected changerPatient() {
    if (this.auth.role() === 'PATIENT') return;          // un patient ne peut pas ouvrir le dossier d'un autre
    const saisie = this.patientIdSaisi().trim();
    if (!saisie) return;
    const nouveau = this.resoudrePatient(saisie);
    if (nouveau && nouveau !== this.patientId()) {
      this.patientId.set(nouveau);
      this.reinitialiserFiltres();
      this.charger();
    }
  }

  /** Accepte un identifiant, un nom ou un prénom (parmi « Tous les patients »). */
  private resoudrePatient(saisie: string): string | null {
    const liste = this.tousPatients();
    if (!liste.length) return saisie;                    // rôle sans liste : identifiant tel quel
    if (liste.includes(saisie)) return saisie;           // identifiant exact
    const q = saisie.toLowerCase();
    const noms = this.nomsPatients();
    const candidats = liste.filter(id => (noms[id] ?? '').toLowerCase().includes(q));
    if (candidats.length === 1) return candidats[0];
    if (candidats.length > 1) {
      this.afficherToast('Plusieurs patients correspondent : cliquez sur un nom dans la liste');
      return null;
    }
    this.afficherToast('Aucun patient ne correspond à cette saisie');
    return null;
  }

  protected reinitialiserPatientDefaut() {
    this.patientIdSaisi.set(this.patientParDefaut);
    this.patientId.set(this.patientParDefaut);
    this.reinitialiserFiltres();
    this.charger();
  }

  // =========================================================
  // FILTRES
  // =========================================================

  protected appliquerFiltres() {
    this.filtreMedecinId.set(this.saisieFiltreMedecin().trim());
    this.filtreDu.set(this.saisieFiltredu().trim());
    this.filtreAu.set(this.saisieFiltreAu().trim());
    this.pageCourante.set(0);
    this.chargerConsultations();
  }

  protected reinitialiserFiltres() {
    this.saisieFiltreMedecin.set('');
    this.saisieFiltredu.set('');
    this.saisieFiltreAu.set('');
    this.filtreMedecinId.set('');
    this.filtreDu.set('');
    this.filtreAu.set('');
    this.pageCourante.set(0);
  }

  protected filtresActifs(): boolean {
    return !!(this.filtreMedecinId() || this.filtreDu() || this.filtreAu());
  }

  // =========================================================
  // PAGINATION
  // =========================================================

  protected pagePrecedente() {
    if (this.pageCourante() > 0) {
      this.pageCourante.update(p => p - 1);
      this.chargerConsultations();
    }
  }

  protected pageSuivante() {
    if (this.pageCourante() < this.totalPages() - 1) {
      this.pageCourante.update(p => p + 1);
      this.chargerConsultations();
    }
  }

  protected changerTaillePage(event: Event) {
    const val = parseInt((event.target as HTMLSelectElement).value, 10);
    this.taillePage.set(val);
    this.pageCourante.set(0);
    this.chargerConsultations();
  }

  // =========================================================
  // FORMULAIRE CONSULTATION
  // =========================================================

  /** Formulaire « Nouvelle consultation » : d'abord les patients du médecin, puis tous les autres patients de la base. */
  protected patientsPourConsultation(): { patientId: string; nombreConsultations: number }[] {
    return this.mesPatients().map(p => ({ patientId: p.patientId, nombreConsultations: p.nombreConsultations }));
  }

  protected autresPatients(): string[] {
    const miens = new Set(this.mesPatients().map(p => p.patientId));
    const courant = this.dossier()?.patientId;
    const ids = [...this.tousPatients()];
    if (courant && !ids.includes(courant)) ids.unshift(courant);
    return ids.filter(id => !miens.has(id));
  }

  /** Le patient choisi fait-il partie des patients du médecin (consultation ou accès actif au dossier) ? */
  protected estMonPatient(patientId: string): boolean {
    return this.mesPatients().some(p => p.patientId === patientId);
  }

  /** Dossier dans lequel la consultation sera enregistrée (celui du patient choisi). */
  protected dossierCible(): number | null {
    const choisi = this.patientConsultation();
    const courant = this.dossier();
    if (courant && choisi === courant.patientId) return courant.id;
    return this.mesPatients().find(p => p.patientId === choisi)?.dossierId
      ?? this.dossiersParPatient()[choisi] ?? null;
  }

  protected ouvrirAjoutConsultation() {
    if (!this.estMedecin()) return;
    this.patientConsultation.set(this.dossier()?.patientId ?? this.patientId());
    this.enEdition.set(null);
    this.saisie = { medecinId: this.medecinConnecteId(), motif: '', diagnostic: '', observations: '', analysesDemandeesStr: '' };
    this.erreurFormulaire.set(null);
    this.formulaireOuvert.set(true);
  }

  protected ouvrirModification(c: Consultation) {
    if (!this.estMedecin()) return;
    this.enEdition.set(c);
    this.saisie = {
      medecinId: this.medecinConnecteId(),
      motif: c.motif,
      diagnostic: c.diagnostic || '',
      observations: c.observations || '',
      analysesDemandeesStr: c.analysesDemandees ? c.analysesDemandees.join(', ') : ''
    };
    this.erreurFormulaire.set(null);
    this.formulaireOuvert.set(true);
  }

  protected fermerFormulaire() {
    if (!this.soumissionEnCours()) {
      this.formulaireOuvert.set(false);
      this.enEdition.set(null);
      this.erreurFormulaire.set(null);
    }
  }

  protected enregistrerConsultation() {
    const d = this.dossier();
    if (!d) return;

    // Le médecin n'est plus saisi : c'est toujours le compte connecté (id user-service)
    const medecinId = this.medecinConnecteId();
    const motif     = this.saisie.motif.trim();
    const diagnostic = this.saisie.diagnostic.trim();

    if (!medecinId) {
      this.erreurFormulaire.set(this.messageReserveMedecin);
      return;
    }
    if (!motif) {
      this.erreurFormulaire.set('Le motif est obligatoire.');
      return;
    }

    this.soumissionEnCours.set(true);
    this.erreurFormulaire.set(null);

    const edition = this.enEdition();

    if (edition) {
      const payload: ConsultationUpdateRequest = { medecinId, motif, diagnostic, observations: this.saisie.observations.trim() };
      this.api.modifierConsultation(d.id, edition.id, payload).subscribe({
        next: (miseAJour: Consultation) => {
          this.soumissionEnCours.set(false);
          this.formulaireOuvert.set(false);
          this.enEdition.set(null);
          this.afficherToast(`Consultation n° ${miseAJour.id} mise à jour avec succès`);
          this.chargerConsultations();
        },
        error: (err: unknown) => {
          this.soumissionEnCours.set(false);
          const f = this.api.formaterErreur(err);
          this.erreurFormulaire.set(f.detail || f.message);
        }
      });
    } else {
      const analyses = this.saisie.analysesDemandeesStr
        ? this.saisie.analysesDemandeesStr.split(',').map(s => s.trim()).filter(Boolean)
        : [];

      const payload: NouvelleConsultation = { medecinId, motif, diagnostic, observations: this.saisie.observations.trim(), analysesDemandees: analyses };
      const patientChoisi = this.patientConsultation() || d.patientId;
      const dossierId = this.dossierCible();
      if (dossierId === null) {
        this.soumissionEnCours.set(false);
        this.erreurFormulaire.set(this.patientConsultation()
          ? 'Ce patient n\'a pas encore de dossier médical : il est créé à son inscription ou à son premier rendez-vous.'
          : 'Choisissez un patient dans la liste.');
        return;
      }
      this.api.ajouterConsultation(dossierId, payload).subscribe({
        next: (creee: Consultation) => {
          this.soumissionEnCours.set(false);
          this.formulaireOuvert.set(false);
          this.afficherToast(`Consultation n° ${creee.id} enregistrée pour ${this.nomPatient(patientChoisi)}`);
          this.chargerMesPatients();
          if (patientChoisi !== d.patientId) {
            this.ouvrirPatient(patientChoisi);      // affiche le dossier du patient choisi
          } else {
            this.pageCourante.set(0);
            this.chargerConsultations();
          }
        },
        error: (err: unknown) => {
          this.soumissionEnCours.set(false);
          const f = this.api.formaterErreur(err);
          this.erreurFormulaire.set(f.detail || f.message);
        }
      });
    }
  }

  // =========================================================
  // SUPPRESSION
  // =========================================================

  protected ouvrirSuppression(c: Consultation) {
    if (!this.estMedecin()) return;
    this.aSupprimer.set(c);
    this.erreurSuppression.set(null);
  }

  protected fermerSuppression() {
    if (!this.suppressionEnCours()) {
      this.aSupprimer.set(null);
      this.erreurSuppression.set(null);
    }
  }

  protected confirmerSuppression() {
    const c = this.aSupprimer();
    const d = this.dossier();
    const medecinId = this.medecinConnecteId();
    if (!c || !d) return;
    if (!medecinId) {
      this.erreurSuppression.set(this.messageReserveMedecin);
      return;
    }

    this.suppressionEnCours.set(true);
    this.erreurSuppression.set(null);

    this.api.supprimerConsultation(d.id, c.id, medecinId).subscribe({
      next: () => {
        this.suppressionEnCours.set(false);
        this.aSupprimer.set(null);
        this.afficherToast(`Consultation n° ${c.id} supprimée avec succès`);
        // Si on est sur la dernière page et qu'elle se vide, reculer d'une page
        if (this.consultationsPage().length === 1 && this.pageCourante() > 0) {
          this.pageCourante.update(p => p - 1);
        }
        this.chargerConsultations();
      },
      error: (err: unknown) => {
        this.suppressionEnCours.set(false);
        const f = this.api.formaterErreur(err);
        this.erreurSuppression.set(f.detail || f.message);
      }
    });
  }

  // =========================================================
  // EXPORT PDF
  // =========================================================

  protected telechargerPdf() {
    this.pdfEnCours.set(true);
    this.erreurPdf.set(null);

    const filtres: FiltresConsultation = {};
    if (this.filtreMedecinId()) filtres.medecinId = this.filtreMedecinId();
    if (this.filtreDu())        filtres.du = this.filtreDu();
    if (this.filtreAu())        filtres.au = this.filtreAu();

    this.api.telechargerPdf(this.patientId(), filtres).subscribe({
      next: (blob: Blob) => {
        this.pdfEnCours.set(false);
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = `consultations-${this.patientId()}.pdf`;
        a.click();
        setTimeout(() => URL.revokeObjectURL(url), 5000);
        this.afficherToast('PDF téléchargé avec succès');
      },
      error: (err: unknown) => {
        this.pdfEnCours.set(false);
        const f = this.api.formaterErreur(err);
        this.erreurPdf.set(f.detail || f.message);
      }
    });
  }

  // =========================================================
  // INFORMATIONS MÉDICALES (médecin)
  // =========================================================

  protected libelleGroupe(valeur: string | null | undefined): string {
    return this.groupesSanguins.find(g => g.valeur === valeur)?.libelle ?? 'Inconnu';
  }

  protected ouvrirInfos(d: Dossier) {
    this.infos = { groupeSanguin: d.groupeSanguin || 'INCONNU', allergies: [...(d.allergies ?? [])],
                   antecedents: d.antecedents ?? '', nouvelleAllergie: '' };
    this.erreurInfos.set('');
    this.editionInfos.set(true);
  }

  protected ajouterAllergie() {
    const a = this.infos.nouvelleAllergie.trim();
    if (a && !this.infos.allergies.some(x => x.toLowerCase() === a.toLowerCase())) this.infos.allergies.push(a);
    this.infos.nouvelleAllergie = '';
  }

  protected retirerAllergie(index: number) {
    this.infos.allergies.splice(index, 1);
  }

  /** PUT /dossiers/{id}/informations-medicales : ordonnance-service lira ces allergies avant chaque ordonnance. */
  protected enregistrerInfos(d: Dossier) {
    this.ajouterAllergie();                         // une allergie tapée mais pas encore ajoutée compte aussi
    this.enregistrementInfos.set(true);
    this.api.modifierInformationsMedicales(d.id, {
      medecinId: this.medecinConnecteId(), groupeSanguin: this.infos.groupeSanguin,
      allergies: this.infos.allergies, antecedents: this.infos.antecedents
    }).subscribe({
      next: (maj: Dossier) => {
        this.enregistrementInfos.set(false);
        this.editionInfos.set(false);
        this.dossier.set({ ...d, groupeSanguin: maj.groupeSanguin, allergies: maj.allergies, antecedents: maj.antecedents });
        this.afficherToast('Informations médicales enregistrées');
      },
      error: (e: { status?: number; error?: { detail?: string } }) => {
        this.enregistrementInfos.set(false);
        this.erreurInfos.set(e.error?.detail ?? (e.status === 0 ? 'dossier-service ne répond pas.' : 'Enregistrement refusé.'));
      }
    });
  }

  // =========================================================
  // TOAST
  // =========================================================

  protected afficherToast(message: string) {
    this.toast.set(message);
    setTimeout(() => this.toast.set(null), 3500);
  }
}
