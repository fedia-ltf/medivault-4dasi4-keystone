import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { catchError, forkJoin, of } from 'rxjs';
import { Icon } from '../../../shared/icon';
import { RendezvousService } from '../services/rendezvous.service';
import { Creneau, CreneauRequest, ProfessionnelOption, RendezVous } from '../models/rendezvous.model';

type OngletAdmin = 'rdv' | 'creneaux';
type FiltreStatut = 'TOUS' | 'CONFIRME' | 'TERMINE' | 'ANNULE';
type FiltreType = 'TOUS' | 'MEDECIN' | 'LABORANTIN';

interface ConfirmationAction {
  type: 'annuler-rdv' | 'supprimer-rdv' | 'supprimer-creneau';
  id: number;
  titre: string;
  description: string;
  libelleConfirmer: string;
  ton: 'ambre' | 'rose';
}

// Espace dédié au rôle ADMIN dans le module Rendez-vous :
// - Supervision globale de tous les rendez-vous (filtres, recherche, annulation, suppression)
// - Gestion des créneaux de chaque praticien (ajout, modification, suppression, génération 7j)
@Component({
  selector: 'mv-espace-admin',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, Icon],
  template: `
    <div class="space-y-6">

      <!-- Bandeau Supervision Admin -->
      <div class="card p-6 bg-gradient-to-r from-rose-500/10 via-aqua-500/5 to-transparent border-rose-200/60">
        <div class="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
          <div class="flex items-center gap-4">
            <div class="grid h-14 w-14 shrink-0 place-items-center rounded-2xl bg-ink-900 text-white shadow-md">
              <mv-icon name="shield" [size]="26" />
            </div>
            <div>
              <div class="flex flex-wrap items-center gap-2">
                <span class="chip bg-rose-100 text-rose-800 text-xs font-bold uppercase tracking-wider">
                  Supervision Administrateur
                </span>
                @if (api.enLigne() === true) {
                  <span class="chip bg-emerald-100 text-emerald-700 text-xs font-semibold">API en ligne</span>
                } @else if (api.enLigne() === false) {
                  <span class="chip bg-amber-100 text-amber-800 text-xs font-semibold">Mode hors ligne (démo)</span>
                }
              </div>
              <h2 class="mt-1 font-display text-3xl text-ink-900">Pilotage des Rendez-vous & Créneaux</h2>
              <p class="text-sm text-ink-500">
                Supervisez les réservations patients, gérez les plages horaires des médecins/laboratoires et les événements RabbitMQ.
              </p>
            </div>
          </div>

          <div class="flex flex-wrap items-center gap-2">
            <button (click)="chargerTout()" class="btn btn-soft px-4 py-2.5 text-xs">
              <mv-icon name="refresh" [size]="15" [class.animate-spin]="chargement()" /> Actualiser
            </button>
          </div>
        </div>
      </div>

      <!-- Messages de retour -->
      @if (messageSucces()) {
        <div class="enter rounded-2xl bg-emerald-50 border border-emerald-200 p-4 flex items-center justify-between gap-3 text-emerald-800 text-sm">
          <div class="flex items-center gap-3">
            <mv-icon name="check" [size]="18" />
            <span>{{ messageSucces() }}</span>
          </div>
          <button (click)="messageSucces.set(null)" class="text-emerald-600 hover:text-emerald-900">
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
          <button (click)="messageErreur.set(null)" class="text-rose-600 hover:text-rose-900">
            <mv-icon name="x" [size]="16" />
          </button>
        </div>
      }

      <!-- Indicateurs clés (KPIs) -->
      <div class="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <div class="card p-5">
          <div class="flex items-center justify-between">
            <p class="text-xs font-bold uppercase tracking-wider text-ink-400">Total rendez-vous</p>
            <span class="grid h-9 w-9 place-items-center rounded-xl bg-aqua-50 text-aqua-600">
              <mv-icon name="calendar" [size]="18" />
            </span>
          </div>
          <p class="mt-3 font-display text-4xl text-ink-900">{{ listeRdv().length }}</p>
          <p class="mt-1 text-xs text-ink-400">
            {{ stats().medecins }} médecin · {{ stats().labos }} laboratoire
          </p>
        </div>

        <div class="card p-5">
          <div class="flex items-center justify-between">
            <p class="text-xs font-bold uppercase tracking-wider text-ink-400">Confirmés</p>
            <span class="grid h-9 w-9 place-items-center rounded-xl bg-emerald-50 text-emerald-600">
              <mv-icon name="check" [size]="18" />
            </span>
          </div>
          <p class="mt-3 font-display text-4xl text-emerald-600">{{ stats().confirmes }}</p>
          <p class="mt-1 text-xs text-ink-400">Réservations actives</p>
        </div>

        <div class="card p-5">
          <div class="flex items-center justify-between">
            <p class="text-xs font-bold uppercase tracking-wider text-ink-400">Honorés / Terminés</p>
            <span class="grid h-9 w-9 place-items-center rounded-xl bg-teal-50 text-teal-600">
              <mv-icon name="activity" [size]="18" />
            </span>
          </div>
          <p class="mt-3 font-display text-4xl text-teal-600">{{ stats().termines }}</p>
          <p class="mt-1 text-xs text-ink-400">Clôturés après consultation</p>
        </div>

        <div class="card p-5">
          <div class="flex items-center justify-between">
            <p class="text-xs font-bold uppercase tracking-wider text-ink-400">Annulés</p>
            <span class="grid h-9 w-9 place-items-center rounded-xl bg-rose-50 text-rose-600">
              <mv-icon name="x" [size]="18" />
            </span>
          </div>
          <p class="mt-3 font-display text-4xl text-rose-600">{{ stats().annules }}</p>
          <p class="mt-1 text-xs text-ink-400">Créneaux libérés</p>
        </div>
      </div>

      <!-- Navigation par onglets -->
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div class="inline-grid grid-cols-2 rounded-full bg-white p-1 text-sm font-bold shadow-[0_10px_24px_-18px_rgba(30,64,140,.6)]">
          <button
            type="button"
            (click)="onglet.set('rdv')"
            class="rounded-full px-5 py-2 transition-all duration-300 {{ onglet() === 'rdv' ? 'bg-[linear-gradient(120deg,#12306b,#2957cc_60%,#4f86f7)] text-white shadow' : 'text-ink-500 hover:text-ink-900' }}">
            Rendez-vous ({{ rdvFiltres().length }})
          </button>
          <button
            type="button"
            (click)="onglet.set('creneaux')"
            class="rounded-full px-5 py-2 transition-all duration-300 {{ onglet() === 'creneaux' ? 'bg-[linear-gradient(120deg,#12306b,#2957cc_60%,#4f86f7)] text-white shadow' : 'text-ink-500 hover:text-ink-900' }}">
            Créneaux par praticien ({{ creneauxLibres().length }})
          </button>
        </div>
      </div>

      <!-- ================= ONGLET 1 : SUPERVISION DES RENDEZ-VOUS ================= -->
      @if (onglet() === 'rdv') {
        <div class="card p-6 enter">
          <div class="flex flex-col lg:flex-row lg:items-center justify-between gap-4 mb-6">
            <div>
              <h3 class="font-display text-2xl text-ink-900">Tous les rendez-vous</h3>
              <p class="text-sm text-ink-400">Filtrez par statut, type de professionnel ou patient, et intervenez si besoin.</p>
            </div>
            @if (aDesFiltresActifs()) {
              <button type="button" (click)="reinitialiserFiltres()" class="btn btn-soft px-3.5 py-2 text-xs self-start">
                <mv-icon name="x" [size]="14" /> Réinitialiser les filtres
              </button>
            }
          </div>

          <!-- Barre de filtres -->
          <div class="grid gap-3 md:grid-cols-12 mb-6">
            <label class="relative md:col-span-5">
              <mv-icon name="search" [size]="16" class="pointer-events-none absolute left-3.5 top-1/2 -translate-y-1/2 text-ink-300" />
              <input
                type="text"
                class="field py-2.5 pl-10 text-sm"
                placeholder="Rechercher patient, praticien, motif, #id…"
                [ngModel]="recherche()"
                (ngModelChange)="recherche.set($event)" />
            </label>

            <select
              class="field py-2.5 text-sm md:col-span-2"
              [ngModel]="filtreStatut()"
              (ngModelChange)="filtreStatut.set($event)">
              <option value="TOUS">Tous statuts</option>
              <option value="CONFIRME">Confirmés</option>
              <option value="TERMINE">Terminés</option>
              <option value="ANNULE">Annulés</option>
            </select>

            <select
              class="field py-2.5 text-sm md:col-span-2"
              [ngModel]="filtreType()"
              (ngModelChange)="filtreType.set($event)">
              <option value="TOUS">Tous types</option>
              <option value="MEDECIN">Médecins</option>
              <option value="LABORANTIN">Laboratoires</option>
            </select>

            <select
              class="field py-2.5 text-sm md:col-span-3"
              [ngModel]="filtrePraticien()"
              (ngModelChange)="filtrePraticien.set($event)">
              <option value="">Tous les praticiens</option>
              @for (p of praticiens(); track p.id) {
                <option [value]="p.id">{{ p.nom }}</option>
              }
            </select>
          </div>

          @if (chargement()) {
            <div class="space-y-2.5">
              @for (i of [1,2,3,4]; track i) {
                <div class="h-16 rounded-xl bg-[linear-gradient(90deg,#eef3f9_0%,#f8fafd_50%,#eef3f9_100%)] bg-[length:200%_100%] animate-shimmer"></div>
              }
            </div>
          } @else if (rdvFiltres().length === 0) {
            <div class="rounded-2xl border border-dashed border-ink-200 py-12 text-center text-ink-400 text-sm">
              Aucun rendez-vous ne correspond aux critères sélectionnés.
            </div>
          } @else {
            <div class="overflow-x-auto">
              <table class="w-full min-w-[780px] text-sm text-left">
                <thead>
                  <tr class="border-b border-ink-100 text-xs font-bold text-ink-400 uppercase tracking-wider">
                    <th class="py-3 px-3">ID</th>
                    <th class="py-3 px-3">Patient</th>
                    <th class="py-3 px-3">Praticien</th>
                    <th class="py-3 px-3">Date & Horaire</th>
                    <th class="py-3 px-3">Motif</th>
                    <th class="py-3 px-3">Statut</th>
                    <th class="py-3 px-3 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  @for (r of rdvFiltres(); track r.id) {
                    <tr class="border-b border-ink-50 hover:bg-aqua-50/30 transition">
                      <td class="py-3.5 px-3 font-mono text-xs font-bold text-ink-600">#{{ r.id }}</td>
                      <td class="py-3.5 px-3">
                        <p class="font-semibold text-ink-900">{{ nomAffiche(r.patientId) }}</p>
                        @if (nomAffiche(r.patientId) !== r.patientId) {
                          <p class="font-mono text-[11px] text-ink-400">{{ r.patientId }}</p>
                        }
                      </td>
                      <td class="py-3.5 px-3">
                        <div class="flex items-center gap-2">
                          <span class="grid h-7 w-7 shrink-0 place-items-center rounded-lg {{ r.typeProfessionnel === 'LABORANTIN' ? 'bg-violet-50 text-violet-600' : 'bg-aqua-50 text-aqua-600' }}">
                            <mv-icon [name]="r.typeProfessionnel === 'LABORANTIN' ? 'flask' : 'stethoscope'" [size]="14" />
                          </span>
                          <div>
                            <p class="font-medium text-ink-800">{{ nomAffiche(r.professionnelId) }}</p>
                            <p class="text-[11px] text-ink-400">{{ r.typeProfessionnel }}</p>
                          </div>
                        </div>
                      </td>
                      <td class="py-3.5 px-3 text-xs text-ink-600">
                        <p class="font-semibold text-ink-800">{{ formaterDate(r.dateDebut) }}</p>
                        <p class="text-ink-400">{{ formaterHeure(r.dateDebut) }} – {{ formaterHeure(r.dateFin) }}</p>
                      </td>
                      <td class="py-3.5 px-3 max-w-[220px]">
                        <p class="text-ink-700 truncate" [title]="r.motif">{{ r.motif }}</p>
                        @if (r.analyseId) {
                          <span class="chip bg-violet-50 text-violet-700 text-[11px] mt-1">Analyse #{{ r.analyseId }}</span>
                        }
                      </td>
                      <td class="py-3.5 px-3">
                        <span class="chip text-xs {{ tonStatut(r.statut) }}">{{ r.statut }}</span>
                      </td>
                      <td class="py-3.5 px-3">
                        <div class="flex justify-end gap-1.5">
                          @if (r.statut === 'CONFIRME') {
                            <button
                              type="button"
                              (click)="demanderAnnulationRdv(r)"
                              title="Annuler le rendez-vous"
                              class="btn btn-soft px-3 py-1.5 text-xs text-amber-700 hover:bg-amber-50 border-amber-200">
                              <mv-icon name="x" [size]="13" /> Annuler
                            </button>
                          }
                          <button
                            type="button"
                            (click)="demanderSuppressionRdv(r)"
                            title="Supprimer définitivement"
                            class="grid h-8 w-8 place-items-center rounded-xl bg-rose-50 text-rose-600 hover:bg-rose-600 hover:text-white transition">
                            <mv-icon name="trash" [size]="14" />
                          </button>
                        </div>
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        </div>
      }

      <!-- ================= ONGLET 2 : GESTION DES CRÉNEAUX PAR PRATICIEN ================= -->
      @if (onglet() === 'creneaux') {
        <div class="card p-6 enter space-y-6">
          <div class="flex flex-col lg:flex-row lg:items-end justify-between gap-4">
            <div class="grid gap-3 sm:grid-cols-2 flex-1 max-w-2xl">
              <label class="block">
                <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-500">Praticien ou laboratoire</span>
                <select
                  class="field py-2.5 text-sm"
                  [ngModel]="praticienActifId()"
                  (ngModelChange)="changerPraticien($event)">
                  @for (p of praticiens(); track p.id) {
                    <option [value]="p.id">{{ p.nom }} ({{ p.type }})</option>
                  }
                </select>
              </label>

              <label class="block">
                <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-500">Filtrer par date (optionnel)</span>
                <div class="flex gap-2">
                  <input
                    type="date"
                    class="field py-2.5 text-sm flex-1"
                    [ngModel]="filtreDateCreneau()"
                    (ngModelChange)="changerDateCreneau($event)" />
                  @if (filtreDateCreneau()) {
                    <button type="button" (click)="changerDateCreneau('')" class="btn btn-soft px-3 text-xs" title="Effacer la date">
                      <mv-icon name="x" [size]="14" />
                    </button>
                  }
                </div>
              </label>
            </div>

            <div class="flex flex-wrap items-center gap-2">
              <button
                type="button"
                (click)="ouvrirAjoutCreneau()"
                [disabled]="!praticienActif()"
                class="btn btn-primary shine px-4 py-2.5 text-xs">
                <mv-icon name="plus" [size]="15" /> Ajouter un créneau
              </button>
              <button
                type="button"
                (click)="genererSemaine()"
                [disabled]="!praticienActif() || generationEnCours()"
                class="btn btn-soft px-4 py-2.5 text-xs">
                @if (generationEnCours()) {
                  <mv-icon name="refresh" [size]="15" class="animate-spin" /> Génération…
                } @else {
                  <mv-icon name="sparkles" [size]="15" /> Générer semaine (7j)
                }
              </button>
            </div>
          </div>

          @if (chargementCreneaux()) {
            <div class="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
              @for (i of [1,2,3]; track i) {
                <div class="h-24 rounded-2xl bg-[linear-gradient(90deg,#eef3f9_0%,#f8fafd_50%,#eef3f9_100%)] bg-[length:200%_100%] animate-shimmer"></div>
              }
            </div>
          } @else if (creneauxLibres().length === 0) {
            <div class="rounded-2xl border border-dashed border-ink-200 py-12 text-center text-ink-400 text-sm">
              Aucun créneau libre pour ce praticien{{ filtreDateCreneau() ? ' à cette date' : '' }}.
              Cliquez sur « Ajouter un créneau » ou « Générer semaine (7j) ».
            </div>
          } @else {
            <div class="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
              @for (c of creneauxLibres(); track c.id) {
                <div class="rounded-2xl border border-ink-100 bg-white p-4 hover:border-aqua-300 hover:shadow-sm transition flex items-start justify-between gap-3">
                  <div>
                    <div class="flex items-center gap-2">
                      <span class="chip bg-emerald-50 text-emerald-700 text-[11px]">Libre</span>
                      <span class="font-mono text-[11px] text-ink-400">#{{ c.id }}</span>
                    </div>
                    <p class="mt-2 font-semibold text-ink-900 text-sm capitalize">{{ formaterJourLong(c.dateDebut) }}</p>
                    <p class="mt-0.5 flex items-center gap-1.5 text-sm font-bold text-aqua-700">
                      <mv-icon name="clock" [size]="14" />
                      {{ formaterHeure(c.dateDebut) }} – {{ formaterHeure(c.dateFin) }}
                    </p>
                  </div>
                  <div class="flex flex-col gap-1.5">
                    <button
                      type="button"
                      (click)="ouvrirEditionCreneau(c)"
                      title="Modifier"
                      class="grid h-8 w-8 place-items-center rounded-xl bg-aqua-50 text-aqua-700 hover:bg-aqua-600 hover:text-white transition">
                      <mv-icon name="edit" [size]="14" />
                    </button>
                    <button
                      type="button"
                      (click)="demanderSuppressionCreneau(c)"
                      title="Supprimer"
                      class="grid h-8 w-8 place-items-center rounded-xl bg-rose-50 text-rose-600 hover:bg-rose-600 hover:text-white transition">
                      <mv-icon name="trash" [size]="14" />
                    </button>
                  </div>
                </div>
              }
            </div>
          }
        </div>
      }

      <!-- ================= MODALE AJOUT / ÉDITION CRÉNEAU ================= -->
      @if (modaleCreneauOuverte()) {
        <div class="fixed inset-0 z-50 grid place-items-center bg-ink-950/50 backdrop-blur-sm p-4" (click)="fermerModaleCreneau()">
          <div class="card w-full max-w-lg p-6 shadow-2xl enter" (click)="$event.stopPropagation()">
            <div class="flex items-center justify-between mb-4">
              <div>
                <h3 class="font-display text-2xl text-ink-900">
                  {{ creneauEnEdition() ? 'Modifier le créneau #' + creneauEnEdition()!.id : 'Ajouter un créneau' }}
                </h3>
                <p class="text-xs text-ink-400 mt-0.5">Praticien : {{ praticienActif()?.nom }}</p>
              </div>
              <button type="button" (click)="fermerModaleCreneau()" class="text-ink-400 hover:text-ink-800">
                <mv-icon name="x" [size]="18" />
              </button>
            </div>

            <form (ngSubmit)="enregistrerCreneau()" class="space-y-4">
              <div class="grid gap-3 sm:grid-cols-3">
                <label class="block">
                  <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Date *</span>
                  <input type="date" class="field text-sm" [(ngModel)]="formDate" name="formDate" required />
                </label>
                <label class="block">
                  <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Début *</span>
                  <input type="time" class="field text-sm" [(ngModel)]="formDebut" name="formDebut" required />
                </label>
                <label class="block">
                  <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-600">Fin *</span>
                  <input type="time" class="field text-sm" [(ngModel)]="formFin" name="formFin" required />
                </label>
              </div>

              <div class="flex flex-wrap items-center gap-2 text-xs">
                <span class="text-ink-400">Raccourcis :</span>
                <button type="button" (click)="appliquerPreset('09:00', '09:30')" class="rounded-lg border border-ink-200 px-2.5 py-1 hover:border-aqua-500">09:00–09:30</button>
                <button type="button" (click)="appliquerPreset('10:00', '10:30')" class="rounded-lg border border-ink-200 px-2.5 py-1 hover:border-aqua-500">10:00–10:30</button>
                <button type="button" (click)="appliquerPreset('14:00', '14:30')" class="rounded-lg border border-ink-200 px-2.5 py-1 hover:border-aqua-500">14:00–14:30</button>
              </div>

              @if (erreurModale()) {
                <p class="rounded-xl bg-rose-50 border border-rose-200 px-3.5 py-2.5 text-xs text-rose-700">{{ erreurModale() }}</p>
              }

              <div class="flex justify-end gap-2 pt-2">
                <button type="button" (click)="fermerModaleCreneau()" class="btn btn-soft px-4 py-2 text-xs">Annuler</button>
                <button type="submit" [disabled]="actionEnCours()" class="btn btn-primary px-5 py-2 text-xs">
                  @if (actionEnCours()) { Enregistrement… } @else { Enregistrer }
                </button>
              </div>
            </form>
          </div>
        </div>
      }

      <!-- ================= MODALE DE CONFIRMATION ================= -->
      @if (confirmationEnAttente(); as conf) {
        <div class="fixed inset-0 z-50 grid place-items-center bg-ink-950/50 backdrop-blur-sm p-4" (click)="confirmationEnAttente.set(null)">
          <div class="card w-full max-w-md p-6 shadow-2xl enter" (click)="$event.stopPropagation()">
            <div class="flex items-start gap-3.5">
              <div class="grid h-11 w-11 shrink-0 place-items-center rounded-2xl {{ conf.ton === 'rose' ? 'bg-rose-100 text-rose-600' : 'bg-amber-100 text-amber-700' }}">
                <mv-icon name="alert" [size]="22" />
              </div>
              <div>
                <h3 class="font-display text-2xl text-ink-900">{{ conf.titre }}</h3>
                <p class="mt-1 text-sm text-ink-600">{{ conf.description }}</p>
              </div>
            </div>

            <div class="mt-6 flex justify-end gap-2">
              <button type="button" (click)="confirmationEnAttente.set(null)" class="btn btn-soft px-4 py-2 text-xs">
                Retour
              </button>
              <button
                type="button"
                (click)="executerConfirmation()"
                [disabled]="actionEnCours()"
                class="btn px-5 py-2 text-xs text-white {{ conf.ton === 'rose' ? 'bg-rose-600 hover:bg-rose-700' : 'bg-amber-600 hover:bg-amber-700' }}">
                @if (actionEnCours()) { Traitement… } @else { {{ conf.libelleConfirmer }} }
              </button>
            </div>
          </div>
        </div>
      }

    </div>
  `
})
export class EspaceAdminComponent {
  protected api = inject(RendezvousService);

  protected onglet = signal<OngletAdmin>('rdv');
  protected listeRdv = signal<RendezVous[]>([]);
  protected praticiens = signal<ProfessionnelOption[]>([]);
  protected noms = signal<Record<string, string>>({});

  protected chargement = signal(true);
  protected chargementCreneaux = signal(false);
  protected generationEnCours = signal(false);
  protected actionEnCours = signal(false);

  protected messageSucces = signal<string | null>(null);
  protected messageErreur = signal<string | null>(null);

  // Filtres onglet Rendez-vous
  protected recherche = signal('');
  protected filtreStatut = signal<FiltreStatut>('TOUS');
  protected filtreType = signal<FiltreType>('TOUS');
  protected filtrePraticien = signal('');

  // État onglet Créneaux
  protected praticienActifId = signal('');
  protected filtreDateCreneau = signal('');
  protected creneauxLibres = signal<Creneau[]>([]);

  // Modales
  protected modaleCreneauOuverte = signal(false);
  protected creneauEnEdition = signal<Creneau | null>(null);
  protected erreurModale = signal<string | null>(null);
  protected formDate = '';
  protected formDebut = '09:00';
  protected formFin = '09:30';
  protected confirmationEnAttente = signal<ConfirmationAction | null>(null);

  protected praticienActif = computed(() =>
    this.praticiens().find(p => p.id === this.praticienActifId()) ?? null
  );

  protected stats = computed(() => {
    const l = this.listeRdv();
    return {
      confirmes: l.filter(r => r.statut === 'CONFIRME').length,
      termines: l.filter(r => r.statut === 'TERMINE').length,
      annules: l.filter(r => r.statut === 'ANNULE').length,
      medecins: l.filter(r => r.typeProfessionnel === 'MEDECIN').length,
      labos: l.filter(r => r.typeProfessionnel === 'LABORANTIN').length
    };
  });

  protected aDesFiltresActifs = computed(() =>
    Boolean(this.recherche().trim() || this.filtreStatut() !== 'TOUS' || this.filtreType() !== 'TOUS' || this.filtrePraticien())
  );

  protected rdvFiltres = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    const statut = this.filtreStatut();
    const type = this.filtreType();
    const prat = this.filtrePraticien();

    return [...this.listeRdv()]
      .filter(r => statut === 'TOUS' || r.statut === statut)
      .filter(r => type === 'TOUS' || r.typeProfessionnel === type)
      .filter(r => !prat || r.professionnelId === prat)
      .filter(r => {
        if (!q) return true;
        const patient = this.nomAffiche(r.patientId).toLowerCase();
        const praticien = this.nomAffiche(r.professionnelId).toLowerCase();
        return (
          `#${r.id}`.includes(q) ||
          r.patientId.toLowerCase().includes(q) ||
          patient.includes(q) ||
          r.professionnelId.toLowerCase().includes(q) ||
          praticien.includes(q) ||
          (r.motif ?? '').toLowerCase().includes(q)
        );
      })
      .sort((a, b) => (b.dateDebut ?? '').localeCompare(a.dateDebut ?? '') || b.id - a.id);
  });

  constructor() {
    this.chargerTout();
  }

  chargerTout() {
    this.chargement.set(true);
    forkJoin({
      rdvs: this.api.tousLesRendezVous(),
      profs: this.api.professionnelsRdv()
    }).subscribe(({ rdvs, profs }) => {
      this.listeRdv.set(rdvs);
      this.praticiens.set(profs);

      const carte: Record<string, string> = { ...this.noms() };
      profs.forEach(p => { carte[p.id] = p.nom; });
      this.noms.set(carte);

      if (!this.praticienActifId() && profs.length > 0) {
        this.praticienActifId.set(profs[0].id);
      }

      this.resoudreNomsManquants(rdvs);
      this.chargement.set(false);
      if (this.praticienActifId()) {
        this.chargerCreneaux();
      }
    });
  }

  private resoudreNomsManquants(rdvs: RendezVous[]) {
    const ids = new Set<string>();
    rdvs.forEach(r => {
      if (r.patientId) ids.add(r.patientId);
      if (r.professionnelId) ids.add(r.professionnelId);
    });
    const inconnus = [...ids].filter(id => !this.noms()[id]);
    if (inconnus.length === 0) return;

    forkJoin(
      inconnus.map(id => this.api.nomUtilisateur(id).pipe(catchError(() => of(id))))
    ).subscribe(resolus => {
      const maj: Record<string, string> = { ...this.noms() };
      inconnus.forEach((id, i) => { maj[id] = resolus[i]; });
      this.noms.set(maj);
    });
  }

  reinitialiserFiltres() {
    this.recherche.set('');
    this.filtreStatut.set('TOUS');
    this.filtreType.set('TOUS');
    this.filtrePraticien.set('');
  }

  changerPraticien(id: string) {
    this.praticienActifId.set(id);
    this.chargerCreneaux();
  }

  changerDateCreneau(date: string) {
    this.filtreDateCreneau.set(date);
    this.chargerCreneaux();
  }

  chargerCreneaux() {
    const id = this.praticienActifId();
    if (!id) return;
    this.chargementCreneaux.set(true);
    this.api.creneauxLibres(id, this.filtreDateCreneau() || undefined).subscribe(liste => {
      this.creneauxLibres.set([...liste].sort((a, b) => a.dateDebut.localeCompare(b.dateDebut)));
      this.chargementCreneaux.set(false);
    });
  }

  // ─── Actions Rendez-vous ────────────────────────────────
  demanderAnnulationRdv(r: RendezVous) {
    this.confirmationEnAttente.set({
      type: 'annuler-rdv',
      id: r.id,
      titre: `Annuler le rendez-vous #${r.id} ?`,
      description: `Le rendez-vous de ${this.nomAffiche(r.patientId)} avec ${this.nomAffiche(r.professionnelId)} passera à ANNULE. L'événement RendezVousAnnule libérera le créneau et retirera l'accès associé.`,
      libelleConfirmer: 'Confirmer l’annulation',
      ton: 'ambre'
    });
  }

  demanderSuppressionRdv(r: RendezVous) {
    this.confirmationEnAttente.set({
      type: 'supprimer-rdv',
      id: r.id,
      titre: `Supprimer le rendez-vous #${r.id} ?`,
      description: `Cette action supprime définitivement le rendez-vous de ${this.nomAffiche(r.patientId)} (${r.statut}) et détache son créneau.`,
      libelleConfirmer: 'Supprimer définitivement',
      ton: 'rose'
    });
  }

  // ─── Actions Créneaux ───────────────────────────────────
  ouvrirAjoutCreneau() {
    this.creneauEnEdition.set(null);
    this.erreurModale.set(null);
    this.formDate = this.filtreDateCreneau() || new Date(Date.now() + 86400000).toISOString().slice(0, 10);
    this.formDebut = '09:00';
    this.formFin = '09:30';
    this.modaleCreneauOuverte.set(true);
  }

  ouvrirEditionCreneau(c: Creneau) {
    this.creneauEnEdition.set(c);
    this.erreurModale.set(null);
    const d = new Date(c.dateDebut);
    const df = new Date(c.dateFin);
    this.formDate = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
    this.formDebut = `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
    this.formFin = `${String(df.getHours()).padStart(2, '0')}:${String(df.getMinutes()).padStart(2, '0')}`;
    this.modaleCreneauOuverte.set(true);
  }

  fermerModaleCreneau() {
    this.modaleCreneauOuverte.set(false);
    this.creneauEnEdition.set(null);
  }

  appliquerPreset(debut: string, fin: string) {
    this.formDebut = debut;
    this.formFin = fin;
  }

  enregistrerCreneau() {
    const prat = this.praticienActif();
    if (!prat || !this.formDate || !this.formDebut || !this.formFin) {
      this.erreurModale.set('Veuillez renseigner la date et les heures.');
      return;
    }
    const dateDebut = `${this.formDate}T${this.formDebut}:00`;
    const dateFin = `${this.formDate}T${this.formFin}:00`;
    if (new Date(dateDebut) >= new Date(dateFin)) {
      this.erreurModale.set("L'heure de fin doit être postérieure à l'heure de début.");
      return;
    }
    if (this.formDebut < '14:00' && this.formFin > '12:00') {
      this.erreurModale.set('Les créneaux entre 12h00 et 14h00 ne sont pas disponibles (pause des professionnels).');
      return;
    }

    this.actionEnCours.set(true);
    this.erreurModale.set(null);
    const req: CreneauRequest = {
      professionnelId: prat.id,
      typeProfessionnel: prat.type,
      dateDebut,
      dateFin
    };
    const edition = this.creneauEnEdition();
    const appel = edition ? this.api.modifierCreneau(edition.id, req) : this.api.creerCreneau(req);

    appel.subscribe({
      next: () => {
        this.actionEnCours.set(false);
        this.fermerModaleCreneau();
        this.messageSucces.set(edition
          ? `Créneau #${edition.id} modifié (${this.formDebut} – ${this.formFin}).`
          : `Créneau ajouté pour ${prat.nom} le ${this.formDate} (${this.formDebut} – ${this.formFin}).`);
        this.chargerCreneaux();
      },
      error: (err) => {
        this.actionEnCours.set(false);
        this.erreurModale.set(err?.error?.message || 'Impossible d’enregistrer ce créneau.');
      }
    });
  }

  demanderSuppressionCreneau(c: Creneau) {
    this.confirmationEnAttente.set({
      type: 'supprimer-creneau',
      id: c.id,
      titre: `Supprimer le créneau #${c.id} ?`,
      description: `Le créneau libre du ${this.formaterJourLong(c.dateDebut)} (${this.formaterHeure(c.dateDebut)} – ${this.formaterHeure(c.dateFin)}) sera supprimé.`,
      libelleConfirmer: 'Supprimer le créneau',
      ton: 'rose'
    });
  }

  genererSemaine() {
    const prat = this.praticienActif();
    if (!prat) return;
    this.generationEnCours.set(true);
    this.messageSucces.set(null);
    this.messageErreur.set(null);

    this.api.genererCreneaux(prat.id).subscribe({
      next: (nouveaux) => {
        this.generationEnCours.set(false);
        this.messageSucces.set(`${nouveaux.length} créneaux générés sur 7 jours pour ${prat.nom}.`);
        this.chargerCreneaux();
      },
      error: () => {
        this.generationEnCours.set(false);
        this.messageErreur.set('Impossible de générer les créneaux pour ce praticien.');
      }
    });
  }

  executerConfirmation() {
    const conf = this.confirmationEnAttente();
    if (!conf) return;
    this.actionEnCours.set(true);
    this.messageSucces.set(null);
    this.messageErreur.set(null);

    const terminer = (msg: string, reloadCreneaux: boolean) => {
      this.actionEnCours.set(false);
      this.confirmationEnAttente.set(null);
      this.messageSucces.set(msg);
      if (reloadCreneaux) this.chargerCreneaux();
      else this.chargerTout();
    };

    const echouer = (err: { error?: { message?: string }; message?: string }) => {
      this.actionEnCours.set(false);
      this.confirmationEnAttente.set(null);
      this.messageErreur.set(err?.error?.message || err?.message || "L'opération a échoué.");
    };

    if (conf.type === 'annuler-rdv') {
      this.api.annuler(conf.id).subscribe({
        next: () => terminer(`Rendez-vous #${conf.id} annulé.`, false),
        error: echouer
      });
    } else if (conf.type === 'supprimer-rdv') {
      this.api.supprimer(conf.id).subscribe({
        next: () => terminer(`Rendez-vous #${conf.id} supprimé.`, false),
        error: echouer
      });
    } else {
      this.api.supprimerCreneau(conf.id).subscribe({
        next: () => terminer(`Créneau #${conf.id} supprimé.`, true),
        error: echouer
      });
    }
  }

  protected nomAffiche(id: string) {
    return id ? (this.noms()[id] ?? id) : '-';
  }

  protected formaterDate(d: string) {
    if (!d) return '-';
    return new Date(d).toLocaleDateString('fr-FR', { day: '2-digit', month: '2-digit', year: 'numeric' });
  }

  protected formaterJourLong(d: string) {
    if (!d) return '-';
    return new Date(d).toLocaleDateString('fr-FR', { weekday: 'long', day: 'numeric', month: 'long' });
  }

  protected formaterHeure(d: string) {
    if (!d) return '-';
    return new Date(d).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
  }

  protected tonStatut(s: string) {
    return s === 'CONFIRME'
      ? 'bg-emerald-100 text-emerald-700'
      : s === 'ANNULE'
        ? 'bg-rose-100 text-rose-700'
        : 'bg-teal-100 text-teal-700';
  }
}
