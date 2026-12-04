import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Icon } from '../../../shared/icon';
import {
  Creneau,
  Indisponibilite,
  IndisponibiliteRequest,
  RendezVous
} from '../models/rendezvous.model';
import { IndisponibiliteService } from '../services/indisponibilite.service';
import { RendezvousService } from '../services/rendezvous.service';

type ModeBlocage = 'PLAGE' | 'JOURNEE' | 'PERIODE';

const MOTIFS_STANDARDS = [
  'Congé',
  'Réunion',
  'Urgence personnelle ou professionnelle',
  'Formation',
  'Absence exceptionnelle',
  'Indisponibilité temporaire'
];

// Composant réutilisable « Gérer mes disponibilités » pour MEDECIN et LABORANTIN :
// - Calendrier visuel 7 jours avec codes couleur (Dispo, RDV confirmé, Indisponibilité, À reprogrammer)
// - Sélection directe depuis le calendrier pour pré-remplir une indisponibilité
// - Création / modification / annulation + modale de confirmation des RDV impactés
@Component({
  selector: 'mv-gestion-disponibilites',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, Icon],
  template: `
    <div class="space-y-6 enter">

      <!-- Messages de retour -->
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

      <!-- 1. Calendrier professionnel visuel -->
      <div class="card p-6">
        <div class="flex flex-col lg:flex-row lg:items-center justify-between gap-4 mb-5">
          <div>
            <h3 class="font-display text-2xl text-ink-900">Calendrier professionnel (7 jours)</h3>
            <p class="text-xs text-ink-500">
              Cliquez sur un jour ou un créneau du calendrier pour pré-remplir directement une indisponibilité ci-dessous.
            </p>
          </div>
          <div class="flex flex-wrap items-center gap-2">
            <button type="button" (click)="decalerSemaine(-7)" class="btn btn-soft px-3 py-1.5 text-xs">
              <mv-icon name="chevron-left" [size]="14" /> Semaine préc.
            </button>
            <button type="button" (click)="revenirAujourdhui()" class="btn btn-soft px-3 py-1.5 text-xs">
              Aujourd’hui
            </button>
            <button type="button" (click)="decalerSemaine(7)" class="btn btn-soft px-3 py-1.5 text-xs">
              Semaine suiv. <mv-icon name="chevron-right" [size]="14" />
            </button>
            <button type="button" (click)="charger()" class="btn btn-soft px-3 py-1.5 text-xs">
              <mv-icon name="refresh" [size]="14" [class.animate-spin]="chargement()" />
            </button>
          </div>
        </div>

        <!-- Légende couleurs -->
        <div class="flex flex-wrap items-center gap-3 mb-4 text-xs">
          <span class="chip bg-aqua-50 text-aqua-700 border border-aqua-200">● Créneau disponible</span>
          <span class="chip bg-emerald-50 text-emerald-700 border border-emerald-200">● RDV confirmé</span>
          <span class="chip bg-amber-50 text-amber-800 border border-amber-200">● RDV à reprogrammer</span>
          <span class="chip bg-rose-50 text-rose-700 border border-rose-200">● Indisponible / bloqué</span>
        </div>

        <div class="grid gap-3 sm:grid-cols-2 lg:grid-cols-7">
          @for (jour of calendrierSemaine(); track jour.date) {
            <div class="rounded-2xl border p-3 flex flex-col gap-2 {{ jour.indispos.length > 0 ? 'border-rose-200 bg-rose-50/20' : 'border-ink-100 bg-white' }}">
              <button
                type="button"
                (click)="selectionnerJourDepuisCalendrier(jour.date)"
                title="Cliquer pour bloquer cette journée"
                class="text-left pb-2 border-b border-ink-100 hover:text-aqua-700 transition">
                <p class="text-xs font-bold uppercase tracking-wider text-ink-400">{{ jour.jourCourt }}</p>
                <p class="font-display text-xl text-ink-900">{{ jour.jourNum }}</p>
              </button>

              <!-- Indisponibilités actives du jour -->
              @for (ind of jour.indispos; track ind.id) {
                <div class="rounded-lg bg-rose-100/90 border border-rose-200 px-2 py-1.5 text-[11px] text-rose-900">
                  <p class="font-bold truncate">{{ ind.motif }}</p>
                  <p class="font-mono text-[10px]">
                    {{ formaterHeure(ind.dateDebut) }} – {{ formaterHeure(ind.dateFin) }}
                  </p>
                </div>
              }

              <!-- Éléments du jour (RDV & créneaux) -->
              <div class="space-y-1.5 max-h-56 overflow-y-auto pr-0.5">
                @for (item of jour.items; track item.cle) {
                  <button
                    type="button"
                    (click)="selectionnerPlageDepuisCalendrier(jour.date, item.debut, item.fin)"
                    class="w-full text-left rounded-lg border px-2 py-1.5 text-[11px] transition {{ item.classe }}">
                    <p class="font-bold">{{ item.heure }}</p>
                    <p class="truncate text-[10px]">{{ item.libelle }}</p>
                  </button>
                } @empty {
                  @if (jour.indispos.length === 0) {
                    <p class="text-[11px] text-ink-300 py-3 text-center">Aucun créneau</p>
                  }
                }
              </div>
            </div>
          }
        </div>
      </div>

      <!-- 2. Formulaire « Déclarer / Modifier une indisponibilité » -->
      <div class="card p-6 lg:p-8">
        <div class="flex flex-wrap items-center justify-between gap-3 mb-5">
          <div>
            <span class="chip bg-rose-100 text-rose-800 text-xs font-bold uppercase tracking-wider">
              Smart Availability Management
            </span>
            <h3 class="mt-1 font-display text-2xl text-ink-900">
              Gérer mes disponibilités — Bloquer une période
            </h3>
          </div>
        </div>

        <!-- Sélecteur du mode de blocage -->
        <div class="inline-flex flex-wrap rounded-2xl bg-ink-50 p-1 gap-1 mb-5">
          @for (m of [['PLAGE', 'Plage horaire précise'], ['JOURNEE', 'Journée entière'], ['PERIODE', 'Plusieurs jours consécutifs']]; track m[0]) {
            <button
              type="button"
              (click)="changerMode($any(m[0]))"
              class="rounded-xl px-4 py-2 text-xs font-bold transition {{ mode() === m[0] ? 'bg-white text-ink-900 shadow-sm' : 'text-ink-500 hover:text-ink-800' }}">
              {{ m[1] }}
            </button>
          }
        </div>

        <form (ngSubmit)="demanderValidationBlocage()" class="space-y-4">
          <div class="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <label class="block">
              <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">
                {{ mode() === 'PERIODE' ? 'Date début *' : 'Date *' }}
              </span>
              <input type="date" class="field text-sm" [(ngModel)]="formDateDebut" name="indDateDebut" required />
            </label>

            @if (mode() === 'PERIODE') {
              <label class="block">
                <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Date fin *</span>
                <input type="date" class="field text-sm" [(ngModel)]="formDateFin" name="indDateFin" required />
              </label>
            }

            @if (mode() === 'PLAGE') {
              <label class="block">
                <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Heure début *</span>
                <input type="time" class="field text-sm" [(ngModel)]="formHeureDebut" name="indHeureDebut" required />
              </label>
              <label class="block">
                <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Heure fin *</span>
                <input type="time" class="field text-sm" [(ngModel)]="formHeureFin" name="indHeureFin" required />
              </label>
            }

            <label class="block {{ mode() === 'JOURNEE' ? 'sm:col-span-2' : '' }}">
              <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Motif *</span>
              <select class="field text-sm" [(ngModel)]="formMotifType" name="indMotifType">
                @for (m of motifsStandards; track m) {
                  <option [value]="m">{{ m }}</option>
                }
                <option value="AUTRE">Autre motif…</option>
              </select>
            </label>
          </div>

          @if (formMotifType === 'AUTRE') {
            <label class="block">
              <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Préciser le motif *</span>
              <input type="text" class="field text-sm" [(ngModel)]="formMotifAutre" name="indMotifAutre" placeholder="Ex : Congrès médical à Sousse" required />
            </label>
          }

          @if (messageErreur()) {
            <div class="rounded-xl bg-rose-50 border border-rose-200 px-3.5 py-2.5 text-xs text-rose-800 flex items-center gap-2">
              <mv-icon name="alert" [size]="15" />
              <span>{{ messageErreur() }}</span>
            </div>
          }

          <div class="flex flex-wrap items-center justify-between gap-3 pt-2 border-t border-ink-100">
            <p class="text-xs text-ink-400">
              Si des rendez-vous confirmés se trouvent sur cette période, vous pourrez les vérifier avant de confirmer.
            </p>
            <button type="submit" [disabled]="envoi()" class="btn bg-rose-600 hover:bg-rose-700 text-white shine px-6 py-3 text-xs">
              @if (envoi()) {
                <mv-icon name="refresh" [size]="15" class="animate-spin" /> Vérification…
              } @else {
                <mv-icon name="lock" [size]="15" />
                Bloquer cette période
              }
            </button>
          </div>
        </form>
      </div>

      <!-- 3. Liste des indisponibilités actives & historique -->
      <div class="card p-6">
        <div class="flex items-center justify-between mb-4">
          <div>
            <h3 class="font-display text-2xl text-ink-900">Mes indisponibilités</h3>
            <p class="text-xs text-ink-400">Historique complet : actives, passées/terminées et annulées.</p>
          </div>
          <span class="chip bg-ink-50 text-ink-700 text-xs">{{ indisponibilites().length }} au total</span>
        </div>

        @if (messageSucces()) {
          <div class="mb-4 rounded-xl bg-emerald-50 border border-emerald-200 px-3.5 py-2.5 text-xs text-emerald-800 flex items-center gap-2">
            <mv-icon name="check" [size]="15" />
            <span>{{ messageSucces() }}</span>
          </div>
        }

        @if (indisponibilites().length === 0) {
          <div class="rounded-2xl border border-dashed border-ink-200 py-10 text-center text-ink-400 text-sm">
            Aucune indisponibilité enregistrée.
          </div>
        } @else {
          <div class="space-y-3">
            @for (ind of indisponibilites(); track ind.id) {
              <div class="rounded-2xl border border-ink-100 bg-white p-4 flex flex-col lg:flex-row lg:items-center justify-between gap-4">
                <div class="space-y-1">
                  <div class="flex flex-wrap items-center gap-2">
                    <span class="font-mono text-xs font-bold text-ink-400">#{{ ind.id }}</span>
                    <span class="chip text-xs {{ tonStatut(ind.statut) }}">{{ ind.statut }}</span>
                    <span class="font-bold text-ink-900 text-sm">{{ ind.motif }}</span>
                  </div>
                  <p class="text-xs text-ink-600">
                    Du <strong>{{ formaterDateHeure(ind.dateDebut) }}</strong> au <strong>{{ formaterDateHeure(ind.dateFin) }}</strong>
                    · {{ ind.nombreCreneauxBloques }} créneau(x) bloqué(s) · {{ ind.nombreRendezVousImpactes }} RDV impacté(s)
                  </p>
                </div>

                @if (ind.statut === 'ACTIVE' && estFuture(ind.dateFin)) {
                  <div class="flex flex-wrap items-center gap-2 shrink-0">
                    <button type="button" (click)="ouvrirEdition(ind)" class="btn btn-soft px-3.5 py-2 text-xs">
                      <mv-icon name="edit" [size]="14" /> Modifier
                    </button>
                    <button type="button" (click)="indisponibiliteAAnnuler.set(ind)" class="btn btn-soft px-3.5 py-2 text-xs text-emerald-700 hover:bg-emerald-50">
                      <mv-icon name="check" [size]="14" /> Annuler & libérer
                    </button>
                  </div>
                }
              </div>
            }
          </div>
        }
      </div>

      <!-- Modale d'édition d'une indisponibilité -->
      @if (editionIndisponibilite(); as cible) {
        <div class="fixed inset-0 z-50 grid place-items-center bg-ink-950/50 backdrop-blur-sm p-4" (click)="annulerEdition()">
          <div class="card w-full max-w-xl p-6 shadow-2xl enter space-y-4" (click)="$event.stopPropagation()">
            <div class="flex items-start justify-between gap-3 border-b border-ink-100 pb-3">
              <div class="flex items-center gap-3">
                <div class="grid h-10 w-10 shrink-0 place-items-center rounded-xl bg-amber-100 text-amber-700">
                  <mv-icon name="edit" [size]="18" />
                </div>
                <div>
                  <h3 class="font-display text-2xl text-ink-900">Modifier l’indisponibilité #{{ cible.id }}</h3>
                  <p class="text-xs text-ink-500">Ajustez le type, les dates/horaires ou le motif de cette indisponibilité.</p>
                </div>
              </div>
              <button type="button" (click)="annulerEdition()" class="text-ink-400 hover:text-ink-800">
                <mv-icon name="x" [size]="18" />
              </button>
            </div>

            <div class="inline-flex flex-wrap rounded-2xl bg-ink-50 p-1 gap-1">
              @for (m of [['PLAGE', 'Plage horaire'], ['JOURNEE', 'Journée entière'], ['PERIODE', 'Plusieurs jours']]; track m[0]) {
                <button
                  type="button"
                  (click)="changerEditMode($any(m[0]))"
                  class="rounded-xl px-3.5 py-1.5 text-xs font-bold transition {{ editMode() === m[0] ? 'bg-white text-ink-900 shadow-sm' : 'text-ink-500 hover:text-ink-800' }}">
                  {{ m[1] }}
                </button>
              }
            </div>

            <form (ngSubmit)="soumettreModification()" class="space-y-4">
              <div class="grid gap-3 sm:grid-cols-2">
                <label class="block">
                  <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">
                    {{ editMode() === 'PERIODE' ? 'Date début *' : 'Date *' }}
                  </span>
                  <input type="date" class="field text-sm" [(ngModel)]="editDateDebut" name="editIndDateDebut" required />
                </label>

                @if (editMode() === 'PERIODE') {
                  <label class="block">
                    <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Date fin *</span>
                    <input type="date" class="field text-sm" [(ngModel)]="editDateFin" name="editIndDateFin" required />
                  </label>
                }

                @if (editMode() === 'PLAGE') {
                  <label class="block">
                    <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Heure début *</span>
                    <input type="time" class="field text-sm" [(ngModel)]="editHeureDebut" name="editIndHeureDebut" required />
                  </label>
                  <label class="block">
                    <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Heure fin *</span>
                    <input type="time" class="field text-sm" [(ngModel)]="editHeureFin" name="editIndHeureFin" required />
                  </label>
                }

                <label class="block {{ editMode() === 'JOURNEE' ? '' : 'sm:col-span-2' }}">
                  <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Motif *</span>
                  <select class="field text-sm" [(ngModel)]="editMotifType" name="editIndMotifType">
                    @for (m of motifsStandards; track m) {
                      <option [value]="m">{{ m }}</option>
                    }
                    <option value="AUTRE">Autre motif…</option>
                  </select>
                </label>
              </div>

              @if (editMotifType === 'AUTRE') {
                <label class="block">
                  <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Préciser le motif *</span>
                  <input type="text" class="field text-sm" [(ngModel)]="editMotifAutre" name="editIndMotifAutre" required />
                </label>
              }

              @if (editErreur()) {
                <div class="rounded-xl bg-rose-50 border border-rose-200 px-3.5 py-2.5 text-xs text-rose-800 flex items-center gap-2">
                  <mv-icon name="alert" [size]="15" />
                  <span>{{ editErreur() }}</span>
                </div>
              }

              <div class="flex justify-end gap-2 pt-3 border-t border-ink-100">
                <button type="button" (click)="annulerEdition()" class="btn btn-soft px-4 py-2 text-xs">Annuler</button>
                <button type="submit" [disabled]="envoi()" class="btn btn-primary px-5 py-2 text-xs flex items-center gap-2">
                  @if (envoi()) {
                    <mv-icon name="refresh" [size]="14" class="animate-spin" /> Enregistrement…
                  } @else {
                    <mv-icon name="check" [size]="14" /> Enregistrer les modifications
                  }
                </button>
              </div>
            </form>
          </div>
        </div>
      }

      <!-- Modale de confirmation lorsque des RDV confirmés sont impactés -->
      @if (impactEnAttente(); as pending) {
        <div class="fixed inset-0 z-50 grid place-items-center bg-ink-950/50 backdrop-blur-sm p-4" (click)="impactEnAttente.set(null)">
          <div class="card w-full max-w-lg p-6 shadow-2xl enter space-y-4" (click)="$event.stopPropagation()">
            <div class="flex items-start gap-3">
              <div class="grid h-11 w-11 shrink-0 place-items-center rounded-2xl bg-amber-100 text-amber-700">
                <mv-icon name="alert" [size]="22" />
              </div>
              <div>
                <h3 class="font-display text-2xl text-ink-900">
                  {{ pending.impactes.length }} rendez-vous confirmé(s) impacté(s)
                </h3>
                <p class="mt-1 text-sm text-ink-600">
                  Ces rendez-vous ne seront pas supprimés : ils passeront au statut <strong>A_REPROGRAMMER</strong> et les patients recevront une notification pour choisir un nouveau créneau.
                </p>
              </div>
            </div>

            <div class="max-h-56 overflow-y-auto space-y-2 rounded-2xl bg-ink-50 p-3">
              @for (r of pending.impactes; track r.id) {
                <div class="rounded-xl bg-white border border-ink-100 p-3 text-xs flex items-center justify-between gap-2">
                  <div>
                    <p class="font-bold text-ink-900">#{{ r.id }} · Patient {{ r.patientId }}</p>
                    <p class="text-ink-500">{{ r.motif }}</p>
                  </div>
                  <span class="font-mono font-semibold text-amber-700">{{ formaterDateHeure(r.dateDebut) }}</span>
                </div>
              }
            </div>

            <div class="flex justify-end gap-2 pt-2 border-t border-ink-100">
              <button type="button" (click)="impactEnAttente.set(null)" class="btn btn-soft px-4 py-2 text-xs">Annuler</button>
              <button type="button" (click)="confirmerAvecImpact()" [disabled]="envoi()" class="btn bg-amber-600 hover:bg-amber-700 text-white px-5 py-2 text-xs">
                Confirmer et notifier les patients
              </button>
            </div>
          </div>
        </div>
      }

      <!-- Modale d'annulation d'indisponibilité -->
      @if (indisponibiliteAAnnuler(); as cible) {
        <div class="fixed inset-0 z-50 grid place-items-center bg-ink-950/50 backdrop-blur-sm p-4" (click)="indisponibiliteAAnnuler.set(null)">
          <div class="card w-full max-w-md p-6 shadow-2xl enter space-y-4" (click)="$event.stopPropagation()">
            <div class="flex items-start gap-3">
              <div class="grid h-10 w-10 shrink-0 place-items-center rounded-xl bg-emerald-100 text-emerald-700">
                <mv-icon name="calendar" [size]="20" />
              </div>
              <div>
                <h3 class="font-display text-2xl text-ink-900">Annuler l’indisponibilité #{{ cible.id }} ?</h3>
                <p class="mt-1 text-sm text-ink-600">
                  Les créneaux libérés redeviendront disponibles et seront automatiquement proposés aux patients compatibles en Smart Waitlist.
                </p>
              </div>
            </div>
            <div class="flex justify-end gap-2">
              <button type="button" (click)="indisponibiliteAAnnuler.set(null)" class="btn btn-soft px-4 py-2 text-xs">Retour</button>
              <button type="button" (click)="confirmerAnnulation()" class="btn btn-primary px-5 py-2 text-xs">
                Confirmer l’annulation
              </button>
            </div>
          </div>
        </div>
      }

    </div>
  `
})
export class GestionDisponibilitesComponent {
  private indispoApi = inject(IndisponibiliteService);
  private rdvApi = inject(RendezvousService);

  professionnelId = input.required<string>();
  typeProfessionnel = input.required<'MEDECIN' | 'LABORANTIN'>();
  changement = output<void>();

  protected readonly motifsStandards = MOTIFS_STANDARDS;

  protected indisponibilites = signal<Indisponibilite[]>([]);
  protected creneaux = signal<Creneau[]>([]);
  protected rdvs = signal<RendezVous[]>([]);
  protected chargement = signal(true);
  protected envoi = signal(false);

  protected messageSucces = signal<string | null>(null);
  protected messageErreur = signal<string | null>(null);

  protected mode = signal<ModeBlocage>('PLAGE');
  protected editionIndisponibilite = signal<Indisponibilite | null>(null);
  protected editMode = signal<ModeBlocage>('PLAGE');
  protected editErreur = signal<string | null>(null);
  protected debutSemaine = signal<Date>(this.debutDuJour(new Date()));
  protected impactEnAttente = signal<{ idEdit: number | null; request: IndisponibiliteRequest; impactes: RendezVous[] } | null>(null);
  protected indisponibiliteAAnnuler = signal<Indisponibilite | null>(null);

  // Formulaire de création
  protected formDateDebut = new Date(Date.now() + 86400000).toISOString().slice(0, 10);
  protected formDateFin = new Date(Date.now() + 3 * 86400000).toISOString().slice(0, 10);
  protected formHeureDebut = '14:00';
  protected formHeureFin = '17:00';
  protected formMotifType = 'Réunion';
  protected formMotifAutre = '';

  // Formulaire de modification (modale)
  protected editDateDebut = '';
  protected editDateFin = '';
  protected editHeureDebut = '14:00';
  protected editHeureFin = '17:00';
  protected editMotifType = 'Réunion';
  protected editMotifAutre = '';

  protected calendrierSemaine = computed(() => {
    const base = this.debutSemaine();
    const jours: {
      date: string;
      jourCourt: string;
      jourNum: string;
      indispos: Indisponibilite[];
      items: { cle: string; heure: string; debut: string; fin: string; libelle: string; classe: string }[];
    }[] = [];

    const indisposActives = this.indisponibilites().filter(i => i.statut === 'ACTIVE');

    for (let i = 0; i < 7; i++) {
      const d = new Date(base.getTime() + i * 86400000);
      const iso = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
      const debutJour = `${iso}T00:00:00`;
      const finJour = `${iso}T23:59:59`;

      const indDuJour = indisposActives.filter(ind => ind.dateDebut <= finJour && ind.dateFin >= debutJour);

      const items: { cle: string; heure: string; debut: string; fin: string; libelle: string; classe: string }[] = [];
      const rdvsDuJour = this.rdvs().filter(r => r.dateDebut?.startsWith(iso) && r.statut !== 'ANNULE' && r.statut !== 'REPROGRAMME');
      const creneauIdsAvecRdv = new Set(rdvsDuJour.map(r => r.creneauId));

      for (const r of rdvsDuJour) {
        const estAReprog = r.statut === 'A_REPROGRAMMER';
        items.push({
          cle: `rdv-${r.id}`,
          heure: `${this.formaterHeure(r.dateDebut)} – ${this.formaterHeure(r.dateFin)}`,
          debut: this.formaterHeure(r.dateDebut),
          fin: this.formaterHeure(r.dateFin),
          libelle: estAReprog ? `À reprogrammer · ${r.patientId}` : `RDV · ${r.patientId}`,
          classe: estAReprog
            ? 'bg-amber-50 border-amber-300 text-amber-900'
            : 'bg-emerald-50 border-emerald-200 text-emerald-900'
        });
      }

      for (const c of this.creneaux()) {
        if (!c.dateDebut.startsWith(iso) || creneauIdsAvecRdv.has(c.id)) continue;
        const bloque = Boolean(c.bloque);
        items.push({
          cle: `cr-${c.id}`,
          heure: `${this.formaterHeure(c.dateDebut)} – ${this.formaterHeure(c.dateFin)}`,
          debut: this.formaterHeure(c.dateDebut),
          fin: this.formaterHeure(c.dateFin),
          libelle: bloque ? 'Bloqué' : (c.libre ? 'Disponible' : 'Proposé (Waitlist)'),
          classe: bloque
            ? 'bg-rose-50 border-rose-200 text-rose-800'
            : (c.libre ? 'bg-aqua-50/60 border-aqua-200 text-aqua-900' : 'bg-indigo-50 border-indigo-200 text-indigo-800')
        });
      }

      items.sort((a, b) => a.heure.localeCompare(b.heure));
      jours.push({
        date: iso,
        jourCourt: d.toLocaleDateString('fr-FR', { weekday: 'short' }),
        jourNum: d.toLocaleDateString('fr-FR', { day: '2-digit', month: 'short' }),
        indispos: indDuJour,
        items
      });
    }
    return jours;
  });

  constructor() {
    effect(() => {
      if (this.professionnelId()) {
        this.charger();
      }
    });
  }

  charger() {
    const id = this.professionnelId();
    if (!id) return;
    this.chargement.set(true);

    this.indispoApi.parProfessionnel(id).subscribe({
      next: l => {
        this.indisponibilites.set(l);
        this.chargement.set(false);
      },
      error: () => this.chargement.set(false)
    });

    this.indispoApi.calendrierProfessionnel(id).subscribe({
      next: c => this.creneaux.set(c),
      error: () => void 0
    });

    this.rdvApi.parProfessionnel(id).subscribe(r => this.rdvs.set(r));
  }

  changerMode(m: ModeBlocage) {
    this.mode.set(m);
    if (m === 'PERIODE' && this.formDateFin < this.formDateDebut) {
      this.formDateFin = this.formDateDebut;
    }
  }

  selectionnerJourDepuisCalendrier(dateIso: string) {
    this.mode.set('JOURNEE');
    this.formDateDebut = dateIso;
    this.formDateFin = dateIso;
    this.messageSucces.set(`Journée du ${dateIso} sélectionnée dans le formulaire.`);
  }

  selectionnerPlageDepuisCalendrier(dateIso: string, heureDebut: string, heureFin: string) {
    this.mode.set('PLAGE');
    this.formDateDebut = dateIso;
    this.formHeureDebut = heureDebut;
    this.formHeureFin = heureFin;
  }

  decalerSemaine(jours: number) {
    this.debutSemaine.update(d => new Date(d.getTime() + jours * 86400000));
  }

  revenirAujourdhui() {
    this.debutSemaine.set(this.debutDuJour(new Date()));
  }

  demanderValidationBlocage() {
    const req = this.construireRequete(
      this.mode(), this.formDateDebut, this.formDateFin, this.formHeureDebut, this.formHeureFin,
      this.formMotifType, this.formMotifAutre, true, msg => this.messageErreur.set(msg));
    if (!req) return;

    this.envoi.set(true);
    this.messageSucces.set(null);
    this.messageErreur.set(null);

    this.indispoApi.apercuImpactes(req.professionnelId, req.dateDebut, req.dateFin).subscribe({
      next: impactes => {
        if (impactes.length > 0) {
          this.envoi.set(false);
          this.impactEnAttente.set({ idEdit: null, request: req, impactes });
        } else {
          this.enregistrer(req, null);
        }
      },
      error: (e: { error?: { detail?: string } }) => {
        this.envoi.set(false);
        this.messageErreur.set(e?.error?.detail || 'Période invalide.');
      }
    });
  }

  soumettreModification() {
    const cible = this.editionIndisponibilite();
    if (!cible) return;
    this.editErreur.set(null);

    const req = this.construireRequete(
      this.editMode(), this.editDateDebut, this.editDateFin, this.editHeureDebut, this.editHeureFin,
      this.editMotifType, this.editMotifAutre, true, msg => this.editErreur.set(msg));
    if (!req) return;

    this.envoi.set(true);
    this.messageSucces.set(null);
    this.messageErreur.set(null);

    this.indispoApi.apercuImpactes(req.professionnelId, req.dateDebut, req.dateFin).subscribe({
      next: impactes => {
        if (impactes.length > 0) {
          this.envoi.set(false);
          this.editionIndisponibilite.set(null);
          this.impactEnAttente.set({ idEdit: cible.id, request: req, impactes });
        } else {
          this.enregistrer(req, cible.id);
        }
      },
      error: (e: { error?: { detail?: string; message?: string } }) => {
        this.envoi.set(false);
        this.editErreur.set(e?.error?.detail || e?.error?.message || 'Période invalide.');
      }
    });
  }

  confirmerAvecImpact() {
    const pending = this.impactEnAttente();
    if (!pending) return;
    this.impactEnAttente.set(null);
    this.enregistrer({ ...pending.request, confirmerImpact: true }, pending.idEdit);
  }

  private enregistrer(req: IndisponibiliteRequest, idEdit: number | null) {
    this.envoi.set(true);
    const appel = idEdit ? this.indispoApi.modifier(idEdit, req) : this.indispoApi.creer(req);

    appel.subscribe({
      next: res => {
        this.envoi.set(false);
        this.editionIndisponibilite.set(null);
        this.messageSucces.set(idEdit
          ? `Indisponibilité #${res.id} mise à jour (${res.nombreCreneauxBloques} créneau(x) bloqué(s)).`
          : `Indisponibilité #${res.id} enregistrée (${res.nombreCreneauxBloques} créneau(x) bloqué(s), ${res.nombreRendezVousImpactes} RDV marqué(s) à reprogrammer).`);
        this.charger();
        this.changement.emit();
      },
      error: (e: { error?: { detail?: string; message?: string } }) => {
        this.envoi.set(false);
        const msg = e?.error?.detail || e?.error?.message || 'Impossible d’enregistrer cette indisponibilité.';
        if (idEdit && this.editionIndisponibilite()) {
          this.editErreur.set(msg);
        } else {
          this.messageErreur.set(msg);
        }
      }
    });
  }

  changerEditMode(m: ModeBlocage) {
    this.editMode.set(m);
    if (m === 'PERIODE' && this.editDateFin < this.editDateDebut) {
      this.editDateFin = this.editDateDebut;
    }
  }

  ouvrirEdition(ind: Indisponibilite) {
    this.editErreur.set(null);
    this.editDateDebut = ind.dateDebut.slice(0, 10);
    this.editDateFin = ind.dateFin.slice(0, 10);
    this.editHeureDebut = ind.dateDebut.slice(11, 16);
    this.editHeureFin = ind.dateFin.slice(11, 16);

    if (this.editDateDebut !== this.editDateFin) {
      this.editMode.set('PERIODE');
    } else if (this.editHeureDebut === '00:00' && this.editHeureFin >= '23:59') {
      this.editMode.set('JOURNEE');
    } else {
      this.editMode.set('PLAGE');
    }

    if (this.motifsStandards.includes(ind.motif)) {
      this.editMotifType = ind.motif;
      this.editMotifAutre = '';
    } else {
      this.editMotifType = 'AUTRE';
      this.editMotifAutre = ind.motif;
    }

    this.editionIndisponibilite.set(ind);
  }

  annulerEdition() {
    this.editionIndisponibilite.set(null);
    this.editErreur.set(null);
  }

  confirmerAnnulation() {
    const cible = this.indisponibiliteAAnnuler();
    if (!cible) return;
    this.indisponibiliteAAnnuler.set(null);
    this.indispoApi.annuler(cible.id).subscribe({
      next: () => {
        this.messageSucces.set(`Indisponibilité #${cible.id} annulée : les créneaux ont été libérés.`);
        this.charger();
        this.changement.emit();
      },
      error: (e: { error?: { detail?: string } }) => {
        this.messageErreur.set(e?.error?.detail || 'Impossible d’annuler cette indisponibilité.');
      }
    });
  }

  private construireRequete(
    modeActif: ModeBlocage,
    dateDeb: string,
    dateF: string,
    hDeb: string,
    hFin: string,
    motifType: string,
    motifAutre: string,
    confirmerImpact: boolean,
    onErreur: (msg: string) => void
  ): IndisponibiliteRequest | null {
    const motif = motifType === 'AUTRE' ? motifAutre.trim() : motifType;
    if (!motif) {
      onErreur('Veuillez préciser le motif de votre indisponibilité.');
      return null;
    }

    let dateDebut = '';
    let dateFin = '';
    if (modeActif === 'JOURNEE') {
      dateDebut = `${dateDeb}T00:00:00`;
      dateFin = `${dateDeb}T23:59:00`;
    } else if (modeActif === 'PERIODE') {
      dateDebut = `${dateDeb}T00:00:00`;
      dateFin = `${dateF}T23:59:00`;
    } else {
      dateDebut = `${dateDeb}T${hDeb}:00`;
      dateFin = `${dateDeb}T${hFin}:00`;
    }

    if (new Date(dateFin) <= new Date(dateDebut)) {
      onErreur('La date/heure de fin doit être postérieure au début.');
      return null;
    }

    return {
      professionnelId: this.professionnelId(),
      typeProfessionnel: this.typeProfessionnel(),
      dateDebut,
      dateFin,
      motif,
      confirmerImpact
    };
  }

  private debutDuJour(d: Date) {
    return new Date(d.getFullYear(), d.getMonth(), d.getDate());
  }

  protected estFuture(d: string) {
    return new Date(d).getTime() > Date.now();
  }

  protected formaterHeure(d: string) {
    if (!d) return '';
    return new Date(d).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
  }

  protected formaterDateHeure(d: string) {
    if (!d) return '';
    return new Date(d).toLocaleDateString('fr-FR', { weekday: 'short', day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit' });
  }

  protected tonStatut(s: string) {
    return s === 'ACTIVE'
      ? 'bg-rose-100 text-rose-800'
      : s === 'ANNULEE'
        ? 'bg-slate-100 text-slate-600'
        : 'bg-emerald-100 text-emerald-800';
  }
}
