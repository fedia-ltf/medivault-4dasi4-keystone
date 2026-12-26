import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Icon } from '../../../shared/icon';
import { RendezvousService } from '../services/rendezvous.service';
import { Creneau, ProfessionnelOption, RendezVous } from '../models/rendezvous.model';
import { AuthService } from '../../../core/auth.service';
import { AnalyseService } from '../../analyses/services/analyse.service';
import { Analyse } from '../../analyses/models/analyse.model';
import { WaitlistPatientComponent } from './waitlist-patient';
import { IndisponibiliteService } from '../services/indisponibilite.service';
import { NotificationService } from '../../../core/notification.service';

interface PraticienOption {
  id: string;
  nom: string;
  specialite: string;
  type: 'MEDECIN' | 'LABORANTIN';
  adresse: string;
  icon: string;
}

// Espace dédié pour le rôle PATIENT
// Option A : Réservation classique d'un créneau libre
// Option B : Liste d'attente intelligente (Smart Waitlist) avec préférences de disponibilité
@Component({
  selector: 'mv-espace-patient',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, Icon, WaitlistPatientComponent],
  template: `
    <div class="space-y-6">

      <!-- Bandeau Patient personnalisé -->
      <div class="card p-6 bg-gradient-to-r from-teal-500/10 via-aqua-500/5 to-transparent border-teal-200/60">
        <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div class="flex items-center gap-4">
            <div class="grid h-14 w-14 shrink-0 place-items-center rounded-2xl bg-teal-500 text-white shadow-md">
              <mv-icon name="user" [size]="28" />
            </div>
            <div>
              <span class="chip bg-teal-100 text-teal-800 text-xs font-bold uppercase tracking-wider">
                Espace Patient Sécurisé
              </span>
              <h2 class="mt-1 font-display text-3xl text-ink-900">Bienvenue, {{ auth.nom() }}</h2>
              <p class="text-sm text-ink-500">Prenez vos rendez-vous médicaux et consultez votre historique en toute simplicité.</p>
            </div>
          </div>
          <div class="flex items-center gap-2">
            <button (click)="rafraichir()" class="btn btn-soft px-4 py-2.5 text-xs">
              <mv-icon name="refresh" [size]="15" [class.animate-spin]="chargement()" /> Actualiser mes rendez-vous
            </button>
          </div>
        </div>
      </div>

      <!-- Sélecteur Option A (Réservation classique) / Option B (Ma liste d'attente) -->
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div class="inline-grid grid-cols-2 rounded-full bg-white p-1 text-sm font-bold shadow-[0_10px_24px_-18px_rgba(30,64,140,.6)]">
          <button
            type="button"
            (click)="modeReservation.set('classique')"
            class="rounded-full px-5 py-2 transition-all duration-300 {{ modeReservation() === 'classique' ? 'bg-[linear-gradient(120deg,#12306b,#2957cc_60%,#4f86f7)] text-white shadow' : 'text-ink-500 hover:text-ink-900' }}">
            Option A · Réservation classique
          </button>
          <button
            type="button"
            (click)="modeReservation.set('waitlist')"
            class="rounded-full px-5 py-2 transition-all duration-300 flex items-center justify-center gap-2 {{ modeReservation() === 'waitlist' ? 'bg-[linear-gradient(120deg,#12306b,#2957cc_60%,#4f86f7)] text-white shadow' : 'text-ink-500 hover:text-ink-900' }}">
            <span>Option B · Ma liste d’attente</span>
            @if (waitlistNonLues() > 0) {
              <span class="rounded-full bg-amber-400 px-2 py-0.5 text-[11px] font-extrabold text-ink-950">{{ waitlistNonLues() }}</span>
            }
          </button>
        </div>
      </div>

      @if (modeReservation() === 'waitlist') {
        <mv-waitlist-patient
          [praticiens]="praticiensWaitlist()"
          [analysesEnAttente]="analysesEnAttente()"
          (rdvConfirme)="rafraichir()" />
      } @else {

      <!-- Messages de confirmation ou erreur -->
      @if (confirmation()) {
        <div class="enter rounded-2xl bg-emerald-50 border border-emerald-200 p-5 flex items-start gap-3.5 shadow-sm">
          <div class="grid h-10 w-10 shrink-0 place-items-center rounded-xl bg-emerald-100 text-emerald-700">
            <mv-icon name="check" [size]="20" [stroke]="3" />
          </div>
          <div class="flex-1">
            <p class="font-bold text-emerald-900 text-base">Rendez-vous confirmé avec succès !</p>
            <p class="text-sm text-emerald-700 mt-0.5">{{ confirmation() }}</p>
            <p class="text-xs text-emerald-600 mt-1">L'accès à votre dossier médical a été automatiquement accordé au praticien.</p>
          </div>
          <button (click)="confirmation.set(null)" class="text-emerald-500 hover:text-emerald-700 text-sm">
            <mv-icon name="x" [size]="16" />
          </button>
        </div>
      }

      @if (erreur()) {
        <div class="enter rounded-2xl bg-rose-50 border border-rose-200 p-4 flex items-center gap-3 text-rose-700 text-sm">
          <mv-icon name="alert" [size]="18" /> {{ erreur() }}
        </div>
      }

      <!-- Formulaire de Prise de Rendez-vous par étapes -->
      <div class="card p-6 lg:p-8">
        <h3 class="font-display text-2xl text-ink-900 mb-6 flex items-center gap-3">
          <span class="grid h-8 w-8 place-items-center rounded-xl bg-aqua-50 text-aqua-600 text-sm font-bold">1</span>
          Prendre un nouveau rendez-vous
        </h3>

        <!-- Étape 1 : Choisir le praticien ou laboratoire -->
        <div class="mb-6">
          <label class="block text-sm font-bold text-ink-800 mb-2">Choisir un médecin ou un laboratoire :</label>
          <div class="grid gap-3 sm:grid-cols-2">
            @for (p of praticiens; track p.id) {
              <div
                (click)="selectionnerPraticien(p)"
                class="cursor-pointer rounded-2xl border-2 p-4 transition-all flex items-center gap-3.5 {{ praticienChoisi()?.id === p.id ? 'border-teal-500 bg-teal-50/40 shadow-sm ring-2 ring-teal-400/20' : 'border-ink-100 hover:border-ink-200 bg-white' }}">
                <div class="grid h-12 w-12 shrink-0 place-items-center rounded-xl {{ p.type === 'MEDECIN' ? 'bg-aqua-100 text-aqua-700' : 'bg-violet-100 text-violet-700' }}">
                  <mv-icon [name]="p.icon" [size]="22" />
                </div>
                <div class="flex-1">
                  <div class="flex items-center justify-between">
                    <p class="font-bold text-ink-900 text-sm">{{ p.nom }}</p>
                    <span class="chip text-[11px] {{ p.type === 'MEDECIN' ? 'bg-aqua-50 text-aqua-700' : 'bg-violet-50 text-violet-700' }}">
                      {{ p.type }}
                    </span>
                  </div>
                  <p class="text-xs text-ink-500 mt-0.5">{{ p.specialite }} · {{ p.adresse }}</p>
                </div>
              </div>
            }
          </div>
        </div>

        <!-- Étape 2 : Consulter les créneaux disponibles et en choisir un -->
        @if (praticienChoisi(); as praticien) {
          <div class="mb-6 enter">
            <div class="flex items-center justify-between mb-2">
              <label class="block text-sm font-bold text-ink-800">
                Créneaux disponibles avec {{ praticien.nom }} :
              </label>
              @if (chargementCreneaux()) {
                <span class="text-xs text-ink-400 flex items-center gap-1.5">
                  <span class="h-3 w-3 animate-spin rounded-full border-2 border-teal-500 border-t-transparent"></span>
                  Recherche des disponibilités…
                </span>
              }
            </div>

            @if (creneauxLibres().length === 0 && !chargementCreneaux()) {
              <div class="rounded-xl border border-dashed border-ink-200 p-6 text-center text-ink-400 text-sm">
                Aucun créneau libre pour le moment. Veuillez réessayer plus tard ou choisir un autre professionnel.
              </div>
            } @else {
              <div class="grid gap-2 sm:grid-cols-3 lg:grid-cols-4">
                @for (c of creneauxLibres(); track c.id) {
                  <button
                    type="button"
                    (click)="creneauChoisi.set(c)"
                    class="rounded-xl border-2 p-3 text-left transition-all cursor-pointer {{ creneauChoisi()?.id === c.id ? 'border-teal-600 bg-teal-500 text-white shadow-md' : 'border-ink-100 bg-white hover:border-teal-300 hover:bg-teal-50/30' }}">
                    <p class="text-xs font-semibold {{ creneauChoisi()?.id === c.id ? 'text-teal-100' : 'text-ink-400' }}">
                      {{ formaterJour(c.dateDebut) }}
                    </p>
                    <p class="font-bold text-base mt-0.5 {{ creneauChoisi()?.id === c.id ? 'text-white' : 'text-ink-900' }}">
                      {{ formaterHeure(c.dateDebut) }} – {{ formaterHeure(c.dateFin) }}
                    </p>
                  </button>
                }
              </div>
            }
          </div>
        }

        <!-- Étape 3 : Saisie du motif et validation -->
        @if (creneauChoisi(); as creneau) {
          <form class="space-y-4 pt-4 border-t border-ink-100 enter" (ngSubmit)="confirmerReservation()">
            <div class="rounded-xl bg-teal-50/60 border border-teal-100 p-4 flex items-center gap-3">
              <mv-icon name="calendar" [size]="20" class="text-teal-600 shrink-0" />
              <p class="text-sm text-teal-900">
                Créneau sélectionné : <strong>{{ formaterDateComplete(creneau.dateDebut) }}</strong> avec <strong>{{ praticienChoisi()?.nom }}</strong>
              </p>
            </div>

            <div class="grid gap-4 sm:grid-cols-2">
              <label class="block">
                <span class="mb-1 block text-sm font-semibold text-ink-700">Motif de votre consultation *</span>
                <input
                  class="field"
                  placeholder="Ex : Consultation générale, toux, contrôle annuel…"
                  [(ngModel)]="motif"
                  name="motif"
                  required />
              </label>

              <!-- Si laboratoire : sélection de l'analyse prescrite -->
              @if (praticienChoisi()?.type === 'LABORANTIN') {
                <label class="block enter">
                  <span class="mb-1 block text-sm font-semibold text-ink-700">Analyse prescrite (Ordonnance médicale) *</span>
                  <select class="field" [(ngModel)]="analyseId" name="analyse" required>
                    <option [ngValue]="null">-- Choisir votre prescription médicale --</option>
                    @for (a of analysesEnAttente(); track a.id) {
                      <option [ngValue]="a.id">Analyse #{{ a.id }} · {{ a.typeAnalyse }} · Prescrite par {{ a.medecinId }}</option>
                    }
                  </select>
                  @if (analysesEnAttente().length === 0) {
                    <span class="mt-1 block text-xs text-amber-700">Aucune analyse en attente : votre médecin doit d'abord en demander une en consultation.</span>
                  }
                </label>
              } @else {
                <label class="block">
                  <span class="mb-1 block text-sm font-semibold text-ink-700">Description ou précision (facultatif)</span>
                  <input
                    class="field"
                    placeholder="Remarques éventuelles pour le médecin"
                    [(ngModel)]="description"
                    name="description" />
                </label>
              }
            </div>

            <button
              type="submit"
              [disabled]="envoi()"
              class="btn btn-primary shine py-3.5 px-8 text-sm mt-2 w-full sm:w-auto">
              @if (envoi()) {
                <mv-icon name="refresh" [size]="16" class="animate-spin" /> Enregistrement en cours…
              } @else {
                <mv-icon name="check" [size]="16" /> Confirmer ma réservation
              }
            </button>
          </form>
        }
      </div>
      }

      <!-- Section : Mes Rendez-vous & Annulation -->
      <div class="card p-6 lg:p-8">
        <div class="flex items-center justify-between mb-6">
          <div>
            <h3 class="font-display text-2xl text-ink-900">Mes Rendez-vous</h3>
            <p class="text-sm text-ink-400">Consultez l'historique et gérez vos rendez-vous médicaux</p>
          </div>
          <span class="chip bg-ink-50 text-ink-600 text-xs font-semibold">
            {{ mesRdv().length }} rendez-vous au total
          </span>
        </div>

        @if (chargement()) {
          <div class="space-y-3">
            @for (i of [1,2,3]; track i) {
              <div class="h-20 rounded-2xl bg-[linear-gradient(90deg,#eef3f9_0%,#f8fafd_50%,#eef3f9_100%)] bg-[length:200%_100%] animate-shimmer"></div>
            }
          </div>
        } @else if (mesRdv().length === 0) {
          <div class="py-12 text-center text-ink-400 text-sm">
            Vous n'avez aucun rendez-vous pour le moment. Utilisez le formulaire ci-dessus pour réserver votre première consultation !
          </div>
        } @else {
          <div class="space-y-3">
            @for (r of mesRdv(); track r.id) {
              <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-4 rounded-2xl border border-ink-100 bg-white p-5 transition hover:border-teal-200 hover:shadow-sm">
                <div class="flex items-center gap-4">
                  <div class="grid h-12 w-12 shrink-0 place-items-center rounded-2xl {{ tonStatutBg(r.statut) }}">
                    <mv-icon [name]="r.typeProfessionnel === 'LABORANTIN' ? 'flask' : 'stethoscope'" [size]="22" />
                  </div>
                  <div>
                    <div class="flex items-center gap-2">
                      <p class="font-bold text-ink-900 text-base">
                        {{ formaterDateComplete(r.dateDebut) }}
                      </p>
                      <span class="chip text-xs {{ tonStatutChip(r.statut) }}">{{ r.statut }}</span>
                    </div>
                    <p class="text-sm text-ink-600 mt-0.5">
                      <strong>{{ r.professionnelId === 'labo-biolab' ? 'Laboratoire BioLab' : 'Dr Karim Trabelsi' }}</strong>
                      · Motif : {{ r.motif }}
                    </p>
                    @if (r.analyseId) {
                      <p class="text-xs text-violet-600 mt-0.5 font-medium">
                        🔬 Prescription médicale d'analyse #{{ r.analyseId }} associée
                      </p>
                    }
                    @if (r.reprogrammeDepuisId) {
                      <p class="text-xs text-aqua-700 mt-0.5 font-medium">
                        ↺ Reprogrammé depuis le rendez-vous #{{ r.reprogrammeDepuisId }}
                      </p>
                    }
                    @if (r.statut === 'REPROGRAMME' && r.nouveauRendezVousId) {
                      <p class="text-xs text-ink-500 mt-0.5">
                        Remplacé par le nouveau rendez-vous confirmé #{{ r.nouveauRendezVousId }}
                      </p>
                    }
                    @if (r.statut === 'A_REPROGRAMMER') {
                      <p class="text-xs text-amber-800 mt-1 font-semibold">
                        ⚠️ Le praticien est indisponible sur ce créneau : veuillez choisir un nouveau créneau{{ r.reprogrammationRefusee ? ' (alternatives précédemment déclinées)' : '' }}.
                      </p>
                    }
                  </div>
                </div>

                <div class="flex flex-wrap items-center gap-2">
                  @if (r.statut === 'A_REPROGRAMMER') {
                    <button
                      type="button"
                      (click)="ouvrirReprogrammation(r)"
                      class="btn btn-primary shine px-4 py-2 text-xs font-semibold">
                      <mv-icon name="calendar" [size]="14" /> Choisir un nouveau créneau
                    </button>
                    <button
                      type="button"
                      (click)="declinerReprogrammation(r.id)"
                      class="btn btn-soft px-3.5 py-2 text-xs text-ink-600">
                      Décliner
                    </button>
                  }
                  @if (r.statut === 'CONFIRME' || r.statut === 'A_REPROGRAMMER') {
                    <button
                      type="button"
                      (click)="annulerRdv(r.id)"
                      class="btn btn-soft text-rose-600 hover:bg-rose-50 px-4 py-2.5 text-xs font-semibold">
                      <mv-icon name="x" [size]="14" /> Annuler ce rendez-vous
                    </button>
                  }
                </div>
              </div>
            }
          </div>
        }
      </div>

      <!-- Modale de reprogrammation (créneaux alternatifs) -->
      @if (rdvAReprogrammer(); as rdv) {
        <div class="fixed inset-0 z-50 grid place-items-center bg-ink-950/50 backdrop-blur-sm p-4" (click)="rdvAReprogrammer.set(null)">
          <div class="card w-full max-w-2xl p-6 shadow-2xl enter space-y-4" (click)="$event.stopPropagation()">
            <div class="flex items-start justify-between gap-3">
              <div>
                <span class="chip bg-amber-100 text-amber-900 text-xs font-bold">Reprogrammation #{{ rdv.id }}</span>
                <h3 class="mt-1 font-display text-2xl text-ink-900">Choisir un nouveau créneau disponible</h3>
                <p class="text-xs text-ink-500">
                  Rendez-vous initial : {{ formaterDateComplete(rdv.dateDebut) }} · {{ rdv.motif }}
                </p>
              </div>
              <button type="button" (click)="rdvAReprogrammer.set(null)" class="text-ink-400 hover:text-ink-800">
                <mv-icon name="x" [size]="18" />
              </button>
            </div>

            @if (chargementAlternatifs()) {
              <div class="py-8 text-center text-xs text-ink-400">Recherche des créneaux alternatifs disponibles…</div>
            } @else if (creneauxAlternatifs().length === 0) {
              <div class="rounded-2xl border border-dashed border-ink-200 p-6 text-center text-sm text-ink-500">
                Aucun créneau alternatif disponible pour le moment. Vous pouvez rejoindre la Smart Waitlist ou réessayer plus tard.
              </div>
            } @else {
              <div class="grid gap-2 sm:grid-cols-3 max-h-72 overflow-y-auto pr-1">
                @for (c of creneauxAlternatifs(); track c.id) {
                  <button
                    type="button"
                    (click)="confirmerReprogrammation(c.id)"
                    [disabled]="envoi()"
                    class="rounded-xl border border-ink-100 bg-white p-3 text-left hover:border-teal-500 hover:bg-teal-50/40 transition">
                    <p class="text-xs text-ink-400 font-semibold">{{ formaterJour(c.dateDebut) }}</p>
                    <p class="font-bold text-sm text-ink-900 mt-0.5">{{ formaterHeure(c.dateDebut) }} – {{ formaterHeure(c.dateFin) }}</p>
                  </button>
                }
              </div>
            }
          </div>
        </div>
      }

    </div>
  `
})
export class EspacePatientComponent {
  protected auth = inject(AuthService);
  protected api = inject(RendezvousService);
  protected notifService = inject(NotificationService);
  protected waitlistNonLues = computed(() =>
    this.notifService.notifications().filter(n => n.categorie === 'WAITLIST' && !n.lue).length
  );
  private indispoApi = inject(IndisponibiliteService);

  protected modeReservation = signal<'classique' | 'waitlist'>('classique');
  protected rdvAReprogrammer = signal<RendezVous | null>(null);
  protected creneauxAlternatifs = signal<Creneau[]>([]);
  protected chargementAlternatifs = signal(false);

  protected praticiens: PraticienOption[] = [
    {
      id: 'medecin-karim',
      nom: 'Dr Karim Trabelsi',
      specialite: 'Médecin Généraliste',
      type: 'MEDECIN',
      adresse: '12 rue de Marseille, Tunis',
      icon: 'stethoscope'
    },
    {
      id: 'labo-biolab',
      nom: 'Laboratoire BioLab',
      specialite: 'Analyses médicales & Prélèvements',
      type: 'LABORANTIN',
      adresse: '5 avenue Habib Bourguiba, Ariana',
      icon: 'flask'
    }
  ];

  protected praticiensWaitlist = computed<ProfessionnelOption[]>(() =>
    this.praticiens.map(p => ({ id: p.id, nom: p.nom, type: p.type, etablissement: p.nom, ville: p.adresse }))
  );

  protected praticienChoisi = signal<PraticienOption | null>(null);
  protected creneauxLibres = signal<Creneau[]>([]);
  protected creneauChoisi = signal<Creneau | null>(null);
  protected chargementCreneaux = signal(false);

  protected motif = '';
  protected description = '';
  protected analyseId: number | null = null;
  protected envoi = signal(false);
  protected confirmation = signal<string | null>(null);
  protected erreur = signal<string | null>(null);

  // Analyses du patient encore EN_ATTENTE (analyse-service) : les seules réservables au laboratoire
  private analyses = inject(AnalyseService);
  protected analysesEnAttente = signal<Analyse[]>([]);

  protected mesRdv = signal<RendezVous[]>([]);
  protected chargement = signal(true);

  constructor() {
    this.api.professionnelsRdv().subscribe(profs => {
      if (profs.length > 0) {
        this.praticiens = profs.map(p => ({
          id: p.id,
          nom: p.nom,
          specialite: p.type === 'MEDECIN' ? 'Médecin' : 'Laboratoire d’analyses',
          type: p.type,
          adresse: p.ville || 'Tunisie',
          icon: p.type === 'MEDECIN' ? 'stethoscope' : 'flask'
        }));
        this.selectionnerPraticien(this.praticiens[0]);
      }
    });
    this.rafraichir();
    // Sélectionner Dr Karim par défaut pour une prise en main immédiate
    this.selectionnerPraticien(this.praticiens[0]);
  }

  selectionnerPraticien(p: PraticienOption) {
    this.praticienChoisi.set(p);
    this.creneauChoisi.set(null);
    this.chargementCreneaux.set(true);

    this.api.creneauxLibres(p.id).subscribe(creneaux => {
      this.creneauxLibres.set(creneaux);
      this.chargementCreneaux.set(false);
    });
  }

  confirmerReservation() {
    const creneau = this.creneauChoisi();
    const praticien = this.praticienChoisi();
    const patientId = this.auth.id();

    if (!creneau || !patientId || !this.motif.trim()) {
      this.erreur.set('Veuillez renseigner le motif de votre consultation.');
      return;
    }

    if (praticien?.type === 'LABORANTIN' && !this.analyseId) {
      this.erreur.set('Veuillez sélectionner l\'analyse prescrite par votre médecin pour réserver au laboratoire.');
      return;
    }

    this.erreur.set(null);
    this.envoi.set(true);

    this.api.reserver({
      creneauId: creneau.id,
      patientId: patientId,
      motif: this.motif.trim(),
      analyseId: this.analyseId
    }).subscribe({
      next: rdv => {
        this.confirmation.set(`Rendez-vous réservé le ${this.formaterDateComplete(rdv.dateDebut)}.`);
        this.envoi.set(false);
        this.motif = '';
        this.description = '';
        this.analyseId = null;
        this.creneauChoisi.set(null);
        this.rafraichir();
        if (praticien) this.selectionnerPraticien(praticien);
      },
      error: (e: { error?: { detail?: string } }) => {
        // Message du serveur (Problem Details) : créneau déjà réservé, analyse non EN_ATTENTE, service indisponible…
        this.erreur.set(e?.error?.detail ?? 'Impossible de confirmer ce rendez-vous. Le créneau est peut-être déjà réservé.');
        this.envoi.set(false);
      }
    });
  }

  annulerRdv(id: number) {
    this.api.annuler(id).subscribe({
      next: () => {
        this.confirmation.set(`Le rendez-vous #${id} a été annulé avec succès.`);
        this.rafraichir();
        const p = this.praticienChoisi();
        if (p) this.selectionnerPraticien(p);
      },
      error: () => this.erreur.set('Impossible d\'annuler ce rendez-vous.')
    });
  }

  rafraichir() {
    const patientId = this.auth.id();
    if (!patientId) return;

    this.chargement.set(true);
    this.analyses.duPatient(patientId).subscribe({
      next: liste => this.analysesEnAttente.set(liste.filter(a => a.statut === 'EN_ATTENTE')),
      error: () => this.analysesEnAttente.set([])
    });
    this.api.parPatient(patientId).subscribe(rdvs => {
      this.mesRdv.set(rdvs);
      this.chargement.set(false);
    });
  }

  ouvrirReprogrammation(rdv: RendezVous) {
    this.rdvAReprogrammer.set(rdv);
    this.chargementAlternatifs.set(true);
    this.indispoApi.creneauxAlternatifs(rdv.id).subscribe({
      next: liste => {
        this.creneauxAlternatifs.set(liste);
        this.chargementAlternatifs.set(false);
      },
      error: () => {
        this.creneauxAlternatifs.set([]);
        this.chargementAlternatifs.set(false);
      }
    });
  }

  confirmerReprogrammation(nouveauCreneauId: number) {
    const rdv = this.rdvAReprogrammer();
    if (!rdv) return;
    this.envoi.set(true);
    this.indispoApi.reprogrammer(rdv.id, nouveauCreneauId).subscribe({
      next: nouveau => {
        this.envoi.set(false);
        this.rdvAReprogrammer.set(null);
        this.confirmation.set(`Rendez-vous #${rdv.id} reprogrammé avec succès pour le ${this.formaterDateComplete(nouveau.dateDebut)} !`);
        this.rafraichir();
      },
      error: (e: { error?: { detail?: string } }) => {
        this.envoi.set(false);
        this.erreur.set(e?.error?.detail || 'Impossible de reprogrammer sur ce créneau.');
      }
    });
  }

  declinerReprogrammation(id: number) {
    this.indispoApi.refuserReprogrammation(id).subscribe({
      next: () => {
        this.confirmation.set(`Votre refus des alternatives pour le rendez-vous #${id} a été enregistré ; le rendez-vous est conservé.`);
        this.rafraichir();
      },
      error: () => this.erreur.set('Impossible d’enregistrer le refus.')
    });
  }

  protected formaterJour(d: string) {
    if (!d) return '';
    return new Date(d).toLocaleDateString('fr-FR', { weekday: 'short', day: 'numeric', month: 'short' });
  }

  protected formaterHeure(d: string) {
    if (!d) return '';
    return new Date(d).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
  }

  protected formaterDateComplete(d: string) {
    if (!d) return '';
    return new Date(d).toLocaleDateString('fr-FR', { weekday: 'long', day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit' });
  }

  protected tonStatutBg(s: string) {
    if (s === 'CONFIRME') return 'bg-emerald-50 text-emerald-600';
    if (s === 'A_REPROGRAMMER') return 'bg-amber-50 text-amber-700';
    if (s === 'ANNULE') return 'bg-rose-50 text-rose-600';
    return 'bg-slate-100 text-slate-600';
  }

  protected tonStatutChip(s: string) {
    if (s === 'CONFIRME') return 'bg-emerald-100 text-emerald-800';
    if (s === 'A_REPROGRAMMER') return 'bg-amber-100 text-amber-800';
    if (s === 'REPROGRAMME') return 'bg-indigo-100 text-indigo-700';
    if (s === 'ANNULE') return 'bg-rose-100 text-rose-800';
    return 'bg-slate-100 text-slate-700';
  }
}
