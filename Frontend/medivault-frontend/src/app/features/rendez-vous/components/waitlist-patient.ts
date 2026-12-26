import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Icon } from '../../../shared/icon';
import { AuthService } from '../../../core/auth.service';
import { NotificationService } from '../../../core/notification.service';
import { Analyse } from '../../analyses/models/analyse.model';
import {
  CreneauIndisponible,
  DemandeAttente,
  DemandeAttenteRequest,
  JourSemaine,
  PreferenceMoment,
  ProfessionnelOption
} from '../models/rendezvous.model';
import { WaitlistService } from '../services/waitlist.service';

const JOURS_SEMAINE: { code: JourSemaine; court: string; label: string }[] = [
  { code: 'MONDAY', court: 'Lun', label: 'Lundi' },
  { code: 'TUESDAY', court: 'Mar', label: 'Mardi' },
  { code: 'WEDNESDAY', court: 'Mer', label: 'Mercredi' },
  { code: 'THURSDAY', court: 'Jeu', label: 'Jeudi' },
  { code: 'FRIDAY', court: 'Ven', label: 'Vendredi' },
  { code: 'SATURDAY', court: 'Sam', label: 'Samedi' }
];

const JOURS_PAR_INDEX_JS: Record<number, JourSemaine> = {
  1: 'MONDAY',
  2: 'TUESDAY',
  3: 'WEDNESDAY',
  4: 'THURSDAY',
  5: 'FRIDAY',
  6: 'SATURDAY'
};

/** Heures fixes par pas strict de 30 minutes (07:00 -> 19:00), hors pause 12h00-14h00. */
function genererHeuresPas30(): string[] {
  const res: string[] = [];
  for (let min = 7 * 60; min <= 19 * 60; min += 30) {
    if (min > 12 * 60 && min < 14 * 60) {
      continue;
    }
    const h = Math.floor(min / 60);
    const m = min % 60;
    res.push(`${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`);
  }
  return res;
}

const HEURES_PAS_30 = genererHeuresPas30();
const HEURES_DEBUT_PAS_30 = HEURES_PAS_30.filter(h => h !== '12:00' && h !== '19:00');

@Component({
  selector: 'mv-waitlist-patient',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, Icon],
  template: `
    <div class="space-y-6">

      <!-- Retours utilisateur -->
      @if (messageSucces()) {
        <div class="enter rounded-2xl bg-emerald-50 border border-emerald-200 p-4 flex items-center justify-between gap-3 text-emerald-800 text-sm">
          <div class="flex items-center gap-3">
            <mv-icon name="check" [size]="18" />
            <span>{{ messageSucces() }}</span>
          </div>
          <button type="button" (click)="messageSucces.set(null)" class="text-emerald-600 hover:text-emerald-900">
            <mv-icon name="x" [size]="16" />
          </button>
        </div>
      }

      @if (messageErreur()) {
        <div class="enter rounded-2xl bg-rose-50 border border-rose-200 p-4 flex items-center justify-between gap-3 text-rose-800 text-sm">
          <div class="flex items-center gap-3">
            <mv-icon name="alert" [size]="18" />
            <span>{{ messageErreur() }}</span>
          </div>
          <button type="button" (click)="messageErreur.set(null)" class="text-rose-600 hover:text-rose-900">
            <mv-icon name="x" [size]="16" />
          </button>
        </div>
      }

      <!-- Propositions de rendez-vous actives (avec compte à rebours) -->
      @if (propositionsActives().length > 0) {
        <div class="space-y-3 enter">
          @for (d of propositionsActives(); track d.id) {
            <div class="rounded-3xl border-2 border-amber-300 bg-gradient-to-r from-amber-50 via-white to-teal-50/40 p-6 shadow-md">
              <div class="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
                <div class="space-y-2">
                  <div class="flex flex-wrap items-center gap-2">
                    <span class="chip bg-amber-100 text-amber-900 text-xs font-extrabold uppercase tracking-wider">
                      Proposition de rendez-vous
                    </span>
                    <span class="chip bg-ink-900 text-white font-mono text-xs">
                      <mv-icon name="clock" [size]="13" />
                      Expire dans {{ compteARebours(d.dateExpirationProposition) }}
                    </span>
                  </div>
                  <h3 class="font-display text-2xl text-ink-900">
                    Créneau disponible avec {{ nomPraticien(d.professionnelId) }}
                  </h3>
                  @if (d.propositionActive; as prop) {
                    <p class="text-sm font-semibold text-ink-800">
                      📅 {{ formaterDateHeure(prop.dateDebutCreneau) }} – {{ formaterHeure(prop.dateFinCreneau) }}
                      · Motif : <span class="font-normal text-ink-600">{{ d.motif }}</span>
                    </p>
                  }
                  <p class="text-xs text-ink-500">
                    Si vous refusez ou dépassez le délai, le créneau sera proposé au patient suivant mais votre demande restera active (EN_ATTENTE).
                  </p>
                </div>

                <div class="flex flex-wrap items-center gap-2 shrink-0">
                  <button
                    type="button"
                    (click)="accepter(d)"
                    [disabled]="actionEnCoursId() === d.id || estExpiree(d.dateExpirationProposition)"
                    class="btn btn-primary shine px-5 py-2.5 text-xs">
                    <mv-icon name="check" [size]="15" /> Accepter et confirmer
                  </button>
                  <button
                    type="button"
                    (click)="refuser(d)"
                    [disabled]="actionEnCoursId() === d.id"
                    class="btn btn-soft px-4 py-2.5 text-xs text-rose-700 border-rose-200 hover:bg-rose-50">
                    <mv-icon name="x" [size]="15" /> Refuser
                  </button>
                </div>
              </div>
            </div>
          }
        </div>
      }

      <!-- Formulaire d'inscription / modification Smart Waitlist -->
      <div class="card p-6 lg:p-8">
        <div class="flex flex-wrap items-center justify-between gap-3 mb-6">
          <div>
            <span class="chip bg-indigo-50 text-indigo-700 text-xs font-bold uppercase tracking-wider">
              Option B · Smart Waitlist
            </span>
            <h3 class="mt-1 font-display text-2xl text-ink-900">
              {{ demandeEnEdition() ? 'Modifier ma demande #' + demandeEnEdition()!.id : 'Rejoindre la liste d’attente intelligente' }}
            </h3>
            <p class="text-sm text-ink-500">
              Seuls les créneaux non disponibles (pas de 30 minutes) sont affichés : les dates/créneaux déjà libres restent dans l’Option A.
            </p>
          </div>
          @if (demandeEnEdition()) {
            <button type="button" (click)="annulerEdition()" class="btn btn-soft px-4 py-2 text-xs">
              <mv-icon name="x" [size]="14" /> Annuler la modification
            </button>
          }
        </div>

        <form (ngSubmit)="soumettre()" class="space-y-5">
          <div class="grid gap-4 sm:grid-cols-2">
            <label class="block">
              <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Professionnel souhaité *</span>
              <select class="field text-sm" [(ngModel)]="formProfessionnelId" name="wlProf" required (ngModelChange)="onPraticienOuPeriodeChange()">
                @for (p of praticiens(); track p.id) {
                  <option [value]="p.id">{{ p.nom }} ({{ p.type === 'MEDECIN' ? 'Médecin' : 'Laboratoire' }})</option>
                }
              </select>
            </label>

            <label class="block">
              <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Motif du rendez-vous *</span>
              <input
                type="text"
                class="field text-sm"
                placeholder="Ex : Consultation de suivi, bilan sanguin…"
                [(ngModel)]="formMotif"
                name="wlMotif"
                required />
            </label>
          </div>

          @if (praticienSelectionne()?.type === 'LABORANTIN') {
            <label class="block enter">
              <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Analyse prescrite (EN_ATTENTE) *</span>
              <select class="field text-sm" [(ngModel)]="formAnalyseId" name="wlAnalyse" required>
                <option [ngValue]="null">-- Sélectionner une prescription médicale --</option>
                @for (a of analysesEnAttente(); track a.id) {
                  <option [ngValue]="a.id">Analyse #{{ a.id }} · {{ a.typeAnalyse }} ({{ a.medecinId }})</option>
                }
              </select>
              @if (analysesEnAttente().length === 0) {
                <span class="mt-1 block text-xs text-amber-700">Aucune analyse EN_ATTENTE trouvée pour votre dossier.</span>
              }
            </label>
          }

          <!-- Période souhaitée + Heures au pas fixe de 30 minutes -->
          <div class="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <label class="block">
              <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Date début souhaitée *</span>
              <input type="date" class="field text-sm" [(ngModel)]="formDateDebut" name="wlDateDebut" required (ngModelChange)="onPraticienOuPeriodeChange()" />
            </label>
            <label class="block">
              <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Date fin souhaitée *</span>
              <input type="date" class="field text-sm" [(ngModel)]="formDateFin" name="wlDateFin" required (ngModelChange)="onPraticienOuPeriodeChange()" />
            </label>
            <label class="block">
              <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Heure début (pas 30 min) *</span>
              <select class="field text-sm" [(ngModel)]="formHeureDebut" name="wlHeureDebut" required (ngModelChange)="onHeureDebutChange()">
                @for (h of heuresDebutOptions; track h) {
                  <option [value]="h">{{ h }}</option>
                }
              </select>
            </label>
            <label class="block">
              <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Heure fin (pas 30 min) *</span>
              <select class="field text-sm" [(ngModel)]="formHeureFin" name="wlHeureFin" required>
                @for (h of heuresFinOptions(); track h) {
                  <option [value]="h">{{ h }}</option>
                }
              </select>
            </label>
          </div>

          <!-- Sélecteur visuel : uniquement les dates & créneaux PAS disponibles (pas = 30 min) -->
          <div class="rounded-2xl border border-ink-100 bg-ink-50/40 p-4 space-y-3">
            <div class="flex flex-wrap items-center justify-between gap-2">
              <div>
                <p class="text-xs font-bold uppercase tracking-wider text-ink-700">
                  Créneaux non disponibles (pas de 30 minutes)
                </p>
                <p class="text-xs text-ink-400">
                  Les dates et tranches déjà disponibles ne sont pas affichées. Cliquez sur un ou plusieurs créneaux pour pré-remplir vos horaires.
                </p>
              </div>
              @if (chargementIndisponibles()) {
                <span class="text-xs text-ink-400 flex items-center gap-1.5">
                  <mv-icon name="refresh" [size]="13" class="animate-spin" /> Chargement…
                </span>
              }
            </div>

            @if (datesIndisponibles().length === 0 && !chargementIndisponibles()) {
              <div class="rounded-xl border border-dashed border-emerald-200 bg-emerald-50/50 p-4 text-center text-xs text-emerald-800">
                Tous les créneaux de cette période sont déjà disponibles en Option A (réservation classique). Vous pouvez tout de même enregistrer votre demande d’attente.
              </div>
            } @else if (datesIndisponibles().length > 0) {
              <!-- Dates contenant au moins 1 créneau non disponible -->
              <div class="flex flex-wrap gap-2">
                @for (g of datesIndisponibles(); track g.date) {
                  <button
                    type="button"
                    (click)="dateSelectionnee.set(g.date)"
                    class="rounded-xl border px-3 py-1.5 text-xs font-semibold transition {{ dateActive() === g.date ? 'border-indigo-600 bg-indigo-600 text-white shadow-sm' : 'border-ink-200 bg-white text-ink-700 hover:border-indigo-400' }}">
                    {{ formaterJourDate(g.date) }} ({{ g.slots.length }})
                  </button>
                }
              </div>

              <!-- Tranches de 30 minutes non disponibles pour la date sélectionnée -->
              <div class="grid gap-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-6 pt-1">
                @for (s of slotsPourDateActive(); track s.dateDebut) {
                  <button
                    type="button"
                    (click)="selectionnerSlotIndisponible(s)"
                    class="rounded-xl border p-2.5 text-left transition cursor-pointer {{ estSlotSelectionne(s) ? 'border-indigo-600 bg-indigo-600 text-white shadow' : 'border-ink-200 bg-white hover:border-indigo-400' }}">
                    <p class="font-bold text-xs {{ estSlotSelectionne(s) ? 'text-white' : 'text-ink-900' }}">
                      {{ formaterHeure(s.dateDebut) }} – {{ formaterHeure(s.dateFin) }}
                    </p>
                    <p class="mt-0.5 text-[10px] font-semibold {{ estSlotSelectionne(s) ? 'text-indigo-100' : (s.raison === 'OCCUPE' ? 'text-amber-700' : 'text-ink-400') }}">
                      {{ s.raison === 'OCCUPE' ? 'Occupé (RDV pris)' : 'Non ouvert' }}
                    </p>
                  </button>
                }
              </div>
            }
          </div>

          <!-- Jours préférés + préférence moment -->
          <div class="grid gap-4 lg:grid-cols-12 items-start">
            <div class="lg:col-span-8">
              <span class="mb-2 block text-xs font-bold uppercase tracking-wider text-ink-600">
                Jours préférés (laisser vide = tous les jours)
              </span>
              <div class="flex flex-wrap gap-2">
                @for (j of jours; track j.code) {
                  <button
                    type="button"
                    (click)="basculerJour(j.code)"
                    class="rounded-xl border px-3.5 py-2 text-xs font-semibold transition {{ jourSelectionne(j.code) ? 'border-aqua-600 bg-aqua-600 text-white shadow-sm' : 'border-ink-200 bg-white text-ink-600 hover:border-aqua-400' }}">
                    {{ j.label }}
                  </button>
                }
              </div>
            </div>

            <div class="lg:col-span-4">
              <span class="mb-2 block text-xs font-bold uppercase tracking-wider text-ink-600">Moment préféré</span>
              <div class="grid grid-cols-3 gap-1.5 rounded-xl bg-ink-50 p-1">
                @for (m of [['INDIFFERENT', 'Peu importe'], ['MATIN', 'Matin'], ['APRES_MIDI', 'Après-midi']]; track m[0]) {
                  <button
                    type="button"
                    (click)="appliquerMoment($any(m[0]))"
                    class="rounded-lg px-2 py-1.5 text-xs font-semibold transition {{ formMoment === m[0] ? 'bg-white text-ink-900 shadow-sm' : 'text-ink-500 hover:text-ink-800' }}">
                    {{ m[1] }}
                  </button>
                }
              </div>
            </div>
          </div>

          <div class="flex flex-wrap items-center justify-between gap-3 pt-2 border-t border-ink-100">
            <p class="text-xs text-ink-400">
              Ordre d’attribution FIFO équitable · Pas fixe de 30 minutes · Pause professionnels 12h00 – 14h00 exclue · Délai 15 min.
            </p>
            <button type="submit" [disabled]="envoi()" class="btn btn-primary shine px-6 py-3 text-xs">
              @if (envoi()) {
                <mv-icon name="refresh" [size]="15" class="animate-spin" /> Enregistrement…
              } @else {
                <mv-icon name="sparkles" [size]="15" />
                {{ demandeEnEdition() ? 'Mettre à jour ma demande' : 'Rejoindre la liste d’attente' }}
              }
            </button>
          </div>
        </form>
      </div>

      <!-- Liste des demandes du patient -->
      <div class="card p-6 lg:p-8">
        <div class="flex flex-wrap items-center justify-between gap-3 mb-6">
          <div>
            <h3 class="font-display text-2xl text-ink-900">Ma liste d’attente</h3>
            <p class="text-sm text-ink-400">Suivez vos demandes en surveillance, vos propositions reçues et vos anciennes réponses.</p>
          </div>
          <button type="button" (click)="charger()" class="btn btn-soft px-4 py-2 text-xs">
            <mv-icon name="refresh" [size]="14" [class.animate-spin]="chargement()" /> Actualiser
          </button>
        </div>

        @if (chargement()) {
          <div class="space-y-3">
            @for (i of [1,2]; track i) {
              <div class="h-24 rounded-2xl bg-[linear-gradient(90deg,#eef3f9_0%,#f8fafd_50%,#eef3f9_100%)] bg-[length:200%_100%] animate-shimmer"></div>
            }
          </div>
        } @else if (demandes().length === 0) {
          <div class="rounded-2xl border border-dashed border-ink-200 py-10 text-center text-ink-400 text-sm">
            Vous n’avez aucune demande en liste d’attente pour le moment.
          </div>
        } @else {
          <div class="space-y-3">
            @for (d of demandes(); track d.id) {
              <div class="rounded-2xl border border-ink-100 bg-white p-5 transition hover:border-aqua-200">
                <div class="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
                  <div class="space-y-1.5">
                    <div class="flex flex-wrap items-center gap-2">
                      <span class="font-mono text-xs font-bold text-ink-500">#{{ d.id }}</span>
                      <span class="chip text-xs {{ tonStatut(d.statut) }}">{{ libelleStatut(d.statut) }}</span>
                      <span class="font-bold text-ink-900 text-sm">{{ nomPraticien(d.professionnelId) }}</span>
                      @if (d.analyseId) {
                        <span class="chip bg-violet-50 text-violet-700 text-[11px]">Analyse #{{ d.analyseId }}</span>
                      }
                    </div>
                    <p class="text-sm text-ink-700">
                      <strong>Période :</strong> {{ d.dateDebutSouhaitee }} → {{ d.dateFinSouhaitee }}
                      · <strong>Horaires :</strong> {{ d.heureDebut.slice(0,5) }} – {{ d.heureFin.slice(0,5) }}
                      @if (d.preferenceMoment !== 'INDIFFERENT') {
                        <span>({{ d.preferenceMoment === 'MATIN' ? 'Matin' : 'Après-midi' }})</span>
                      }
                    </p>
                    <p class="text-xs text-ink-500">
                      <strong>Jours :</strong> {{ formaterJours(d.joursPreferes) }} · <strong>Motif :</strong> {{ d.motif }}
                    </p>
                    @if (d.propositions.length > 0) {
                      <div class="flex flex-wrap gap-1.5 pt-1">
                        @for (p of d.propositions; track p.id) {
                          <span class="chip text-[11px] {{ tonStatut(p.statut) }}">
                            Proposition {{ formaterDateHeure(p.dateDebutCreneau) }} : {{ p.statut }}
                          </span>
                        }
                      </div>
                    }
                  </div>

                  <div class="flex flex-wrap items-center gap-2 shrink-0">
                    @if (d.statut === 'EN_ATTENTE') {
                      <button type="button" (click)="ouvrirEdition(d)" class="btn btn-soft px-3.5 py-2 text-xs">
                        <mv-icon name="edit" [size]="14" /> Modifier
                      </button>
                    }
                    @if (d.statut === 'EN_ATTENTE' || d.statut === 'PROPOSE') {
                      <button type="button" (click)="demanderAnnulation(d)" class="btn btn-soft px-3.5 py-2 text-xs text-rose-600 hover:bg-rose-50">
                        <mv-icon name="trash" [size]="14" /> Annuler la demande
                      </button>
                    }
                  </div>
                </div>
              </div>
            }
          </div>
        }
      </div>

      <!-- Modale de confirmation d'annulation (sans confirm() natif) -->
      @if (demandeAAnnuler(); as cible) {
        <div class="fixed inset-0 z-50 grid place-items-center bg-ink-950/50 backdrop-blur-sm p-4" (click)="demandeAAnnuler.set(null)">
          <div class="card w-full max-w-md p-6 shadow-2xl enter" (click)="$event.stopPropagation()">
            <div class="flex items-start gap-3">
              <div class="grid h-10 w-10 shrink-0 place-items-center rounded-xl bg-rose-100 text-rose-600">
                <mv-icon name="alert" [size]="20" />
              </div>
              <div>
                <h3 class="font-display text-2xl text-ink-900">Annuler la demande #{{ cible.id }} ?</h3>
                <p class="mt-1 text-sm text-ink-600">
                  Cette demande passera définitivement au statut ANNULEE et ne recevra plus de propositions.
                </p>
              </div>
            </div>
            <div class="mt-5 flex justify-end gap-2">
              <button type="button" (click)="demandeAAnnuler.set(null)" class="btn btn-soft px-4 py-2 text-xs">Retour</button>
              <button type="button" (click)="confirmerAnnulation()" class="btn bg-rose-600 hover:bg-rose-700 text-white px-4 py-2 text-xs">
                Confirmer l’annulation
              </button>
            </div>
          </div>
        </div>
      }

    </div>
  `
})
export class WaitlistPatientComponent {
  private auth = inject(AuthService);
  private waitlist = inject(WaitlistService);

  praticiens = input.required<ProfessionnelOption[]>();
  analysesEnAttente = input<Analyse[]>([]);
  rdvConfirme = output<void>();

  protected readonly jours = JOURS_SEMAINE;
  protected readonly heuresDebutOptions = HEURES_DEBUT_PAS_30;

  protected demandes = signal<DemandeAttente[]>([]);
  protected creneauxIndisponibles = signal<CreneauIndisponible[]>([]);
  protected dateSelectionnee = signal<string>('');
  protected slotsSelectionnes = signal<string[]>([]);

  protected chargement = signal(true);
  protected chargementIndisponibles = signal(false);
  protected envoi = signal(false);
  protected actionEnCoursId = signal<number | null>(null);
  protected messageSucces = signal<string | null>(null);
  protected messageErreur = signal<string | null>(null);

  protected demandeEnEdition = signal<DemandeAttente | null>(null);
  protected demandeAAnnuler = signal<DemandeAttente | null>(null);
  protected maintenantMs = signal(Date.now());

  // Champs formulaire (alignés sur pas de 30 min)
  protected formProfessionnelId = 'medecin-karim';
  protected formDateDebut = new Date().toISOString().slice(0, 10);
  protected formDateFin = new Date(Date.now() + 14 * 86400000).toISOString().slice(0, 10);
  protected formJours: JourSemaine[] = ['WEDNESDAY', 'THURSDAY'];
  protected formHeureDebut = '14:00';
  protected formHeureFin = '18:00';
  protected formMoment: PreferenceMoment = 'APRES_MIDI';
  protected formMotif = '';
  protected formAnalyseId: number | null = null;

  protected propositionsActives = computed(() =>
    this.demandes().filter(d => d.statut === 'PROPOSE')
  );

  protected praticienSelectionne = computed(() =>
    this.praticiens().find(p => p.id === this.formProfessionnelId) ?? null
  );

  protected datesIndisponibles = computed(() => {
    const map = new Map<string, CreneauIndisponible[]>();
    for (const c of this.creneauxIndisponibles()) {
      const liste = map.get(c.date) ?? [];
      liste.push(c);
      map.set(c.date, liste);
    }
    return [...map.entries()].map(([date, slots]) => ({ date, slots }));
  });

  protected dateActive = computed(() => {
    const choisie = this.dateSelectionnee();
    const groupes = this.datesIndisponibles();
    if (groupes.some(g => g.date === choisie)) return choisie;
    return groupes[0]?.date ?? '';
  });

  protected slotsPourDateActive = computed(() => {
    const d = this.dateActive();
    return this.datesIndisponibles().find(g => g.date === d)?.slots ?? [];
  });

  protected notifService = inject(NotificationService);
  private dernierNotifIdTraite: number | null = null;

  constructor() {
    this.charger();
    this.chargerIndisponibles();
    const timer = setInterval(() => this.maintenantMs.set(Date.now()), 1000);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));

    // Réagit aux notifications Smart Waitlist diffusées par le flux SSE central (notification-service)
    effect(() => {
      const notif = this.notifService.derniereNotification();
      if (notif && notif.categorie === 'WAITLIST' && notif.id !== this.dernierNotifIdTraite) {
        this.dernierNotifIdTraite = notif.id;
        this.messageSucces.set(notif.message);
        this.charger();
        this.chargerIndisponibles();
      }
    });
  }

  protected heuresFinOptions() {
    return HEURES_PAS_30.filter(h => h > this.formHeureDebut);
  }

  protected onHeureDebutChange() {
    if (this.formHeureFin <= this.formHeureDebut) {
      const suivant = HEURES_PAS_30.find(h => h > this.formHeureDebut);
      this.formHeureFin = suivant ?? '19:00';
    }
  }

  charger() {
    const patientId = this.auth.id();
    if (!patientId) return;

    this.chargement.set(true);
    this.waitlist.demandesPatient(patientId).subscribe({
      next: liste => {
        this.demandes.set(liste);
        this.chargement.set(false);
      },
      error: () => {
        this.chargement.set(false);
        this.messageErreur.set('Impossible de charger votre liste d’attente.');
      }
    });
  }

  chargerIndisponibles() {
    if (!this.formProfessionnelId) return;
    this.chargementIndisponibles.set(true);
    this.waitlist.creneauxIndisponibles(this.formProfessionnelId, this.formDateDebut, this.formDateFin).subscribe({
      next: liste => {
        this.creneauxIndisponibles.set(liste);
        this.chargementIndisponibles.set(false);
      },
      error: () => {
        this.creneauxIndisponibles.set([]);
        this.chargementIndisponibles.set(false);
      }
    });
  }

  onPraticienOuPeriodeChange() {
    if (this.praticienSelectionne()?.type !== 'LABORANTIN') {
      this.formAnalyseId = null;
    }
    this.slotsSelectionnes.set([]);
    this.chargerIndisponibles();
  }

  protected estSlotSelectionne(s: CreneauIndisponible) {
    return this.slotsSelectionnes().includes(s.dateDebut);
  }

  protected selectionnerSlotIndisponible(s: CreneauIndisponible) {
    const cle = s.dateDebut;
    const actuels = this.slotsSelectionnes();
    const maj = actuels.includes(cle) ? actuels.filter(x => x !== cle) : [...actuels, cle];
    this.slotsSelectionnes.set(maj);

    const choisis = this.creneauxIndisponibles().filter(c => maj.includes(c.dateDebut));
    if (choisis.length === 0) return;

    const debuts = choisis.map(c => c.dateDebut.slice(11, 16)).sort();
    const fins = choisis.map(c => c.dateFin.slice(11, 16)).sort();
    this.formHeureDebut = debuts[0];
    this.formHeureFin = fins[fins.length - 1];
    this.formMoment = this.formHeureFin <= '12:30'
      ? 'MATIN'
      : (this.formHeureDebut >= '12:30' ? 'APRES_MIDI' : 'INDIFFERENT');

    const joursSet = new Set<JourSemaine>();
    for (const c of choisis) {
      const jourJs = new Date(c.date + 'T00:00:00').getDay();
      const j = JOURS_PAR_INDEX_JS[jourJs];
      if (j) joursSet.add(j);
    }
    if (joursSet.size > 0) {
      this.formJours = [...joursSet];
    }
  }

  jourSelectionne(code: JourSemaine) {
    return this.formJours.includes(code);
  }

  basculerJour(code: JourSemaine) {
    this.formJours = this.jourSelectionne(code)
      ? this.formJours.filter(j => j !== code)
      : [...this.formJours, code];
  }

  appliquerMoment(m: PreferenceMoment) {
    this.formMoment = m;
    if (m === 'MATIN') {
      this.formHeureDebut = '08:00';
      this.formHeureFin = '12:00';
    } else if (m === 'APRES_MIDI') {
      this.formHeureDebut = '14:00';
      this.formHeureFin = '18:00';
    }
  }

  soumettre() {
    const patientId = this.auth.id();
    const prat = this.praticienSelectionne() ?? this.praticiens()[0];
    if (!patientId || !prat || !this.formMotif.trim()) {
      this.messageErreur.set('Veuillez choisir un professionnel et indiquer le motif.');
      return;
    }
    if (prat.type === 'LABORANTIN' && !this.formAnalyseId) {
      this.messageErreur.set('Veuillez sélectionner une analyse EN_ATTENTE pour le laboratoire.');
      return;
    }

    const req: DemandeAttenteRequest = {
      patientId,
      professionnelId: prat.id,
      typeProfessionnel: prat.type,
      dateDebutSouhaitee: this.formDateDebut,
      dateFinSouhaitee: this.formDateFin,
      joursPreferes: this.formJours,
      heureDebut: this.formHeureDebut.length === 5 ? `${this.formHeureDebut}:00` : this.formHeureDebut,
      heureFin: this.formHeureFin.length === 5 ? `${this.formHeureFin}:00` : this.formHeureFin,
      preferenceMoment: this.formMoment,
      motif: this.formMotif.trim(),
      analyseId: prat.type === 'LABORANTIN' ? this.formAnalyseId : null
    };

    this.envoi.set(true);
    this.messageSucces.set(null);
    this.messageErreur.set(null);

    const edition = this.demandeEnEdition();
    const obs = edition ? this.waitlist.modifier(edition.id, req) : this.waitlist.rejoindre(req);

    obs.subscribe({
      next: d => {
        this.envoi.set(false);
        this.demandeEnEdition.set(null);
        this.formMotif = '';
        this.formAnalyseId = null;
        this.slotsSelectionnes.set([]);
        this.messageSucces.set(edition
          ? `Demande #${d.id} mise à jour avec vos nouvelles préférences.`
          : `Demande #${d.id} enregistrée ! Nous vous préviendrons dès qu’un créneau compatible se libère.`);
        this.charger();
      },
      error: (e: { error?: { detail?: string; message?: string } }) => {
        this.envoi.set(false);
        this.messageErreur.set(e?.error?.detail || e?.error?.message || 'Impossible d’enregistrer cette demande.');
      }
    });
  }

  ouvrirEdition(d: DemandeAttente) {
    this.demandeEnEdition.set(d);
    this.formProfessionnelId = d.professionnelId;
    this.formDateDebut = d.dateDebutSouhaitee;
    this.formDateFin = d.dateFinSouhaitee;
    this.formJours = [...(d.joursPreferes ?? [])];
    this.formHeureDebut = d.heureDebut.slice(0, 5);
    this.formHeureFin = d.heureFin.slice(0, 5);
    this.formMoment = d.preferenceMoment;
    this.formMotif = d.motif;
    this.formAnalyseId = d.analyseId ?? null;
    this.chargerIndisponibles();
  }

  annulerEdition() {
    this.demandeEnEdition.set(null);
    this.formMotif = '';
  }

  demanderAnnulation(d: DemandeAttente) {
    this.demandeAAnnuler.set(d);
  }

  confirmerAnnulation() {
    const cible = this.demandeAAnnuler();
    if (!cible) return;
    this.demandeAAnnuler.set(null);
    this.actionEnCoursId.set(cible.id);
    this.waitlist.annuler(cible.id).subscribe({
      next: () => {
        this.actionEnCoursId.set(null);
        this.messageSucces.set(`Demande #${cible.id} annulée définitivement.`);
        this.charger();
      },
      error: (e: { error?: { detail?: string } }) => {
        this.actionEnCoursId.set(null);
        this.messageErreur.set(e?.error?.detail || 'Impossible d’annuler la demande.');
      }
    });
  }

  accepter(d: DemandeAttente) {
    this.actionEnCoursId.set(d.id);
    this.messageSucces.set(null);
    this.messageErreur.set(null);
    this.waitlist.accepter(d.id).subscribe({
      next: rdv => {
        this.actionEnCoursId.set(null);
        this.messageSucces.set(`Rendez-vous #${rdv.id} confirmé le ${this.formaterDateHeure(rdv.dateDebut)} !`);
        this.charger();
        this.chargerIndisponibles();
        this.rdvConfirme.emit();
      },
      error: (e: { error?: { detail?: string } }) => {
        this.actionEnCoursId.set(null);
        this.messageErreur.set(e?.error?.detail || 'Impossible d’accepter cette proposition (expirée ou créneau déjà réservé).');
        this.charger();
      }
    });
  }

  refuser(d: DemandeAttente) {
    this.actionEnCoursId.set(d.id);
    this.messageSucces.set(null);
    this.messageErreur.set(null);
    this.waitlist.refuser(d.id).subscribe({
      next: () => {
        this.actionEnCoursId.set(null);
        this.messageSucces.set('Proposition refusée. Votre demande reste EN_ATTENTE pour les prochains créneaux compatibles.');
        this.charger();
        this.chargerIndisponibles();
      },
      error: (e: { error?: { detail?: string } }) => {
        this.actionEnCoursId.set(null);
        this.messageErreur.set(e?.error?.detail || 'Impossible de refuser cette proposition.');
      }
    });
  }

  protected nomPraticien(id: string) {
    return this.praticiens().find(p => p.id === id)?.nom ?? id;
  }

  protected estExpiree(dateExp?: string | null) {
    return !dateExp || new Date(dateExp).getTime() <= this.maintenantMs();
  }

  protected compteARebours(dateExp?: string | null) {
    if (!dateExp) return '00:00';
    const diffSec = Math.max(0, Math.floor((new Date(dateExp).getTime() - this.maintenantMs()) / 1000));
    const min = Math.floor(diffSec / 60);
    const sec = diffSec % 60;
    return `${String(min).padStart(2, '0')}:${String(sec).padStart(2, '0')}`;
  }

  protected formaterJours(jours: JourSemaine[]) {
    if (!jours || jours.length === 0) return 'Tous les jours';
    return jours.map(j => JOURS_SEMAINE.find(x => x.code === j)?.court ?? j).join(', ');
  }

  protected formaterJourDate(d: string) {
    return new Date(d + 'T00:00:00').toLocaleDateString('fr-FR', { weekday: 'short', day: '2-digit', month: 'short' });
  }

  protected formaterHeure(d: string) {
    if (!d) return '';
    return new Date(d).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
  }

  protected formaterDateHeure(d: string) {
    if (!d) return '';
    return new Date(d).toLocaleDateString('fr-FR', { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
  }

  protected libelleStatut(s: string) {
    const labels: Record<string, string> = {
      EN_ATTENTE: 'En attente',
      PROPOSE: 'Proposition active',
      ACCEPTEE: 'Confirmée',
      REFUSEE: 'Refusée',
      EXPIREE: 'Expirée',
      ANNULEE: 'Annulée',
      TERMINEE: 'Terminée'
    };
    return labels[s] ?? s;
  }

  protected tonStatut(s: string) {
    switch (s) {
      case 'PROPOSE': return 'bg-amber-100 text-amber-800';
      case 'EN_ATTENTE': return 'bg-indigo-100 text-indigo-800';
      case 'ACCEPTEE':
      case 'TERMINEE': return 'bg-emerald-100 text-emerald-800';
      case 'REFUSEE':
      case 'ANNULEE': return 'bg-rose-100 text-rose-700';
      default: return 'bg-slate-100 text-slate-600';
    }
  }
}
