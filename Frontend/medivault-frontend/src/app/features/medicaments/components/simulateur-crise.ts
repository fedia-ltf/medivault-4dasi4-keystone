import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { catchError, forkJoin, of } from 'rxjs';
import { Icon } from '../../../shared/icon';

// ---------------------------------------------------------------------------
// SIMULATEUR DE CRISE (administrateur) : un bouton rond en bas à droite ouvre un panneau,
// comme un assistant de messagerie. Pas d'entrée en plus dans le menu latéral.
//   1. choisir un scénario (hausse de la demande, fermeture d'une pharmacie, baisse du stock) ;
//   2. le back calcule qui va manquer et propose une redistribution des quotas (rien n'est encore appliqué) ;
//   3. Approuver (les quotas changent, chaque pharmacie est prévenue) ou Rejeter.
// API : /api/simulations (medicament-service, par la Gateway).
// ---------------------------------------------------------------------------

type TypeScenario = 'HAUSSE_DEMANDE' | 'FERMETURE_PHARMACIE' | 'BAISSE_STOCK';
type Statut = 'PROPOSEE' | 'APPROUVEE' | 'REJETEE';
type Categorie = 'STUPEFIANT' | 'PSYCHOTROPE' | 'ABORTIF';

interface Resume {
  id: number; type: TypeScenario; description: string; pharmacieId?: string; mois: string; statut: Statut; origine: string;
  dateCreation: string; creePar: string; dateDecision?: string; decidePar?: string;
  quotaTotal: number; demandeTotale: number; ruptureAvant: number; ruptureApres: number;
  manqueAvant: number; manqueApres: number; quotasModifies: number;
}
interface Ligne {
  attributionId: number; pharmacieId: string; medicamentId: number; medicamentNom: string; quotaActuel: number;
  vendu: number; demandePrevue: number; quotaPropose: number; variation: number; manqueAvant: number; manqueApres: number; fermee: boolean;
}
interface Detail { resume: Resume; remarques: string[]; lignes: Ligne[]; }
interface Medicament { id: number; nomCommercial: string; categorie: Categorie; retire?: boolean; }
interface Compte { id: string; nom: string; prenom: string; nomEtablissement?: string; ville?: string; }

/** Couleur de chaque famille (même code que le reste du service) */
const sansAccents = (t: string) => t.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().trim();

const FAMILLES: { cle: Categorie; nom: string; couleur: string }[] = [
  { cle: 'STUPEFIANT', nom: 'Stupéfiants', couleur: '#2957cc' },
  { cle: 'PSYCHOTROPE', nom: 'Psychotropes', couleur: '#12a594' },
  { cle: 'ABORTIF', nom: 'Abortifs', couleur: '#38a8e8' }
];

const SCENARIOS: { type: TypeScenario; titre: string; aide: string; icone: string }[] = [
  { type: 'HAUSSE_DEMANDE', titre: 'Hausse de la demande', aide: 'Épidémie, pénurie ailleurs…', icone: 'activity' },
  { type: 'FERMETURE_PHARMACIE', titre: 'Pharmacie fermée', aide: 'Ses patients vont ailleurs', icone: 'octagon' },
  { type: 'BAISSE_STOCK', titre: 'Baisse du stock', aide: 'Retard du fournisseur', icone: 'layers' }
];

@Component({
  selector: 'mv-simulateur-crise',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, Icon],
  template: `
    <!-- Bouton flottant -->
    <button type="button" (click)="basculer()"
            class="fixed bottom-6 right-6 z-[60] grid h-14 w-14 place-items-center rounded-full text-white transition-all duration-300 ease-out-expo hover:scale-105 focus:outline-none focus-visible:ring-4 focus-visible:ring-aqua-300
                   bg-[linear-gradient(135deg,#5b8df5,#2957cc)] shadow-[0_18px_40px_-12px_rgba(41,87,204,.75)]"
            [attr.aria-expanded]="ouvert()" aria-label="Simulateur de crise" title="Simulateur de crise">
      <mv-icon [name]="ouvert() ? 'x' : 'zap'" [size]="24" />
      @if (!ouvert() && enAttente() > 0) {
        <span class="absolute -right-1 -top-1 grid h-6 min-w-6 place-items-center rounded-full bg-rose-500 px-1.5 text-xs font-bold text-white ring-2 ring-white">
          {{ enAttente() }}
        </span>
      }
    </button>

    @if (ouvert()) {
      <section role="dialog" aria-label="Simulateur de crise"
               class="fixed bottom-24 right-4 z-[60] flex max-h-[min(78vh,760px)] w-[min(440px,calc(100vw-2rem))] flex-col overflow-hidden rounded-3xl border border-white/70 bg-white/95 text-ink-900 backdrop-blur-xl
                      shadow-[0_1px_2px_rgba(10,26,42,.05),0_30px_80px_-20px_rgba(18,48,107,.45)] ring-1 ring-ink-100/80 animate-[mvPanneau_.35s_cubic-bezier(.16,1,.3,1)]">
        <!-- En-tête -->
        <header class="flex items-center gap-3 bg-[linear-gradient(135deg,#2957cc,#12a594)] px-5 py-4 text-white">
          <span class="grid h-10 w-10 place-items-center rounded-2xl bg-white/15"><mv-icon name="zap" [size]="20" /></span>
          <div class="min-w-0 flex-1">
            <p class="text-sm font-bold leading-tight">Simulateur de crise</p>
            <p class="text-xs text-white/80">Tester un scénario avant de toucher aux quotas</p>
          </div>
          <button type="button" (click)="ouvert.set(false)" class="rounded-full p-1.5 hover:bg-white/15" aria-label="Fermer"><mv-icon name="x" [size]="18" /></button>
        </header>

        <!-- Onglets -->
        <nav class="flex gap-1 border-b border-ink-100 px-3 pt-2 text-sm font-semibold">
          <button type="button" (click)="onglet.set('nouveau')"
                  [class]="'rounded-t-xl px-3 py-2 ' + (onglet() === 'nouveau' ? 'bg-aqua-50 text-aqua-700' : 'text-ink-500 hover:text-ink-800')">Nouveau scénario</button>
          <button type="button" (click)="ouvrirHistorique()"
                  [class]="'rounded-t-xl px-3 py-2 ' + (onglet() === 'historique' ? 'bg-aqua-50 text-aqua-700' : 'text-ink-500 hover:text-ink-800')">
            Historique @if (enAttente() > 0) { <span class="ml-1 rounded-full bg-rose-100 px-1.5 text-xs text-rose-700">{{ enAttente() }}</span> }
          </button>
        </nav>

        <div class="flex-1 overflow-y-auto px-5 py-4">
          @if (erreur()) {
            <p class="mb-3 flex items-start gap-2 rounded-2xl bg-rose-50 px-3 py-2.5 text-sm text-rose-800"><mv-icon name="alert" [size]="16" /> {{ erreur() }}</p>
          }

          @if (detail(); as d) {
            <!-- Résultat d'une simulation -->
            <button type="button" (click)="detail.set(null)" class="mb-3 inline-flex items-center gap-1 text-xs font-semibold text-aqua-700 hover:underline">
              <mv-icon name="chevron-left" [size]="14" /> {{ onglet() === 'historique' ? 'Retour à l’historique' : 'Nouveau scénario' }}
            </button>
            <div class="flex items-start justify-between gap-3">
              <p class="text-sm font-semibold text-ink-900">{{ titre(d.resume) }}</p>
              <span [class]="'shrink-0 rounded-full px-2.5 py-0.5 text-xs font-bold ' + tonStatut(d.resume.statut)">{{ libelleStatut(d.resume.statut) }}</span>
            </div>
            <p class="mt-1 text-xs text-ink-500">
              {{ d.resume.origine === 'AUTOMATIQUE' ? 'Proposée automatiquement (compte désactivé)' : 'Demandée par ' + d.resume.creePar }} · {{ date(d.resume.dateCreation) }}
              @if (d.resume.decidePar) { · décidée par {{ d.resume.decidePar }} }
            </p>

            <div class="mt-4 grid grid-cols-3 gap-2 text-center">
              <div class="rounded-2xl bg-ink-50 p-3">
                <p class="text-[11px] font-semibold uppercase tracking-wide text-ink-500">Ruptures</p>
                <p class="mt-1 text-lg font-bold"><span class="text-rose-600">{{ d.resume.ruptureAvant }}</span> <span class="text-ink-300">→</span> <span [class]="d.resume.ruptureApres ? 'text-rose-600' : 'text-emerald-600'">{{ d.resume.ruptureApres }}</span></p>
              </div>
              <div class="rounded-2xl bg-ink-50 p-3">
                <p class="text-[11px] font-semibold uppercase tracking-wide text-ink-500">Boîtes manquantes</p>
                <p class="mt-1 text-lg font-bold"><span class="text-rose-600">{{ d.resume.manqueAvant }}</span> <span class="text-ink-300">→</span> <span [class]="d.resume.manqueApres ? 'text-rose-600' : 'text-emerald-600'">{{ d.resume.manqueApres }}</span></p>
              </div>
              <div class="rounded-2xl bg-ink-50 p-3">
                <p class="text-[11px] font-semibold uppercase tracking-wide text-ink-500">Quotas modifiés</p>
                <p class="mt-1 text-lg font-bold text-aqua-700">{{ d.resume.quotasModifies }}</p>
              </div>
            </div>

            @if (d.remarques.length) {
              <ul class="mt-3 space-y-1.5">
                @for (r of d.remarques; track $index) {
                  <li class="flex gap-2 rounded-xl bg-sky-50 px-3 py-2 text-xs text-sky-900"><mv-icon name="info" [size]="14" /> <span>{{ r }}</span></li>
                }
              </ul>
            }

            <div class="mt-4 overflow-hidden rounded-2xl border border-ink-100">
              <table class="w-full text-left text-xs">
                <thead class="bg-ink-50 text-[11px] uppercase tracking-wide text-ink-500">
                  <tr><th class="px-3 py-2">Pharmacie</th><th class="px-2 py-2 text-right">Demande</th><th class="px-3 py-2 text-right">Quota</th></tr>
                </thead>
                <tbody>
                  @for (l of d.lignes; track l.attributionId) {
                    <tr class="border-t border-ink-100">
                      <td class="px-3 py-2">
                        <p class="font-semibold text-ink-900">{{ nomPharmacie(l.pharmacieId) }}
                          @if (l.fermee) { <span class="ml-1 rounded-full bg-ink-100 px-1.5 py-0.5 text-[10px] font-bold text-ink-600">fermée</span> }
                        </p>
                        <p class="text-ink-500">{{ l.medicamentNom }} · {{ l.vendu }} vendue(s)</p>
                      </td>
                      <td class="px-2 py-2 text-right" [class.text-rose-600]="l.manqueAvant > 0">{{ l.demandePrevue }}</td>
                      <td class="px-3 py-2 text-right font-semibold whitespace-nowrap">
                        {{ l.quotaActuel }} <span class="text-ink-300">→</span> {{ l.quotaPropose }}
                        @if (l.variation !== 0) {
                          <span [class]="'ml-1 rounded-full px-1.5 py-0.5 text-[10px] font-bold ' + (l.variation > 0 ? 'bg-emerald-50 text-emerald-700' : 'bg-rose-50 text-rose-700')">{{ l.variation > 0 ? '+' : '' }}{{ l.variation }}</span>
                        }
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>

            @if (d.resume.statut === 'PROPOSEE') {
              <div class="sticky bottom-0 -mx-5 mt-4 flex gap-2 border-t border-ink-100 bg-white/95 px-5 py-3">
                <button type="button" (click)="decider(d.resume.id, 'rejeter')" [disabled]="occupe()"
                        class="flex-1 rounded-2xl border border-ink-200 px-4 py-2.5 text-sm font-semibold text-ink-700 hover:bg-ink-50 disabled:opacity-50">Rejeter</button>
                <button type="button" (click)="decider(d.resume.id, 'approuver')" [disabled]="occupe() || d.resume.quotasModifies === 0"
                        class="flex-1 rounded-2xl bg-[linear-gradient(135deg,#2dd4bf,#0d9488)] px-4 py-2.5 text-sm font-bold text-white shadow-[0_10px_24px_-10px_rgba(13,148,136,.9)] disabled:opacity-50">
                  Approuver et appliquer
                </button>
              </div>
            } @else if (message()) {
              <p class="mt-4 flex items-center gap-2 rounded-2xl bg-emerald-50 px-3 py-2.5 text-sm text-emerald-800"><mv-icon name="check" [size]="16" /> {{ message() }}</p>
            }
          } @else if (onglet() === 'nouveau') {
            <!-- Formulaire du scénario -->
            <p class="text-xs font-semibold uppercase tracking-wide text-ink-500">1 · Le scénario</p>
            <div class="mt-2 grid grid-cols-3 gap-2">
              @for (s of scenarios; track s.type) {
                <button type="button" (click)="choisirType(s.type)"
                        [class]="'rounded-2xl border p-3 text-left transition ' + (type() === s.type ? 'border-aqua-400 bg-aqua-50 ring-2 ring-aqua-200' : 'border-ink-100 hover:border-aqua-200')">
                  <mv-icon [name]="s.icone" [size]="18" class="text-aqua-600" />
                  <p class="mt-1.5 text-xs font-bold leading-tight text-ink-900">{{ s.titre }}</p>
                  <p class="mt-0.5 text-[11px] leading-tight text-ink-500">{{ s.aide }}</p>
                </button>
              }
            </div>

            <p class="mt-5 text-xs font-semibold uppercase tracking-wide text-ink-500">2 · Les paramètres</p>
            @if (type() === 'FERMETURE_PHARMACIE') {
              <!-- pharmacie qui ferme : liste avec recherche -->
              <div class="mt-2 rounded-2xl border border-ink-100 bg-white p-3">
                <div class="flex items-center justify-between gap-2">
                  <p class="text-sm font-semibold text-ink-800">Pharmacie qui ferme</p>
                  <span class="text-[11px] text-ink-400">{{ pharmaciesFiltrees().length }} / {{ pharmacies().length }}</span>
                </div>
                <label class="relative mt-2 block">
                  <mv-icon name="search" [size]="14" class="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-ink-300" />
                  <input [ngModel]="cherchePharmacie()" (ngModelChange)="cherchePharmacie.set($event)" placeholder="Nom ou ville…"
                         class="w-full rounded-xl border border-ink-100 bg-ink-50/50 py-2 pl-9 pr-3 text-sm outline-none focus:border-aqua-300 focus:bg-white" />
                </label>
                <ul class="mt-2 max-h-52 space-y-1 overflow-y-auto pr-1">
                  @for (p of pharmaciesFiltrees(); track p.id) {
                    <li>
                      <button type="button" (click)="pharmacieId.set(p.id)"
                              [class]="'flex w-full items-center gap-3 rounded-xl px-2.5 py-2 text-left transition ' + (pharmacieId() === p.id ? 'bg-[#eef3ff] ring-1 ring-[#2957cc]/40' : 'hover:bg-ink-50')">
                        <span [class]="'grid h-8 w-8 shrink-0 place-items-center rounded-full text-[11px] font-bold ' + (pharmacieId() === p.id ? 'bg-[#2957cc] text-white' : 'bg-aqua-50 text-aqua-700')">{{ initiales(p.nom) }}</span>
                        <span class="min-w-0 flex-1">
                          <span class="block truncate text-sm font-semibold text-ink-900">{{ p.nom }}</span>
                          @if (p.ville) { <span class="flex items-center gap-1 text-[11px] text-ink-400"><mv-icon name="map-pin" [size]="11" /> {{ p.ville }}</span> }
                        </span>
                        <span [class]="'grid h-5 w-5 shrink-0 place-items-center rounded-full border-2 transition ' + (pharmacieId() === p.id ? 'border-[#2957cc] bg-[#2957cc] text-white' : 'border-ink-200')">
                          @if (pharmacieId() === p.id) { <mv-icon name="check" [size]="11" [stroke]="3" /> }
                        </span>
                      </button>
                    </li>
                  } @empty {
                    <li class="py-4 text-center text-xs text-ink-400">Aucune pharmacie ne correspond.</li>
                  }
                </ul>
              </div>
            } @else {
              <!-- intensité : grand chiffre, piste colorée, raccourcis -->
              <div class="mt-2 rounded-2xl border border-ink-100 bg-white p-4">
                <div class="flex items-end justify-between gap-3">
                  <div>
                    <p class="text-xs font-semibold text-ink-500">{{ type() === 'HAUSSE_DEMANDE' ? 'La demande augmente de' : 'Le stock baisse de' }}</p>
                    <p class="mt-1 flex items-baseline gap-1 font-display leading-none text-[#12306b]">
                      <span class="text-5xl">{{ type() === 'HAUSSE_DEMANDE' ? '+' : '−' }}{{ pourcentage() }}</span><span class="text-2xl">%</span>
                    </p>
                  </div>
                  <span [class]="'rounded-full px-2.5 py-1 text-[11px] font-bold ' + intensite().ton">{{ intensite().libelle }}</span>
                </div>
                <div class="relative mt-4 h-6">
                  <div class="absolute inset-x-0 top-1/2 h-2 -translate-y-1/2 rounded-full bg-ink-100"></div>
                  <div class="absolute left-0 top-1/2 h-2 -translate-y-1/2 rounded-full bg-[linear-gradient(90deg,#12a594,#2957cc_60%,#12306b)]" [style.width.%]="remplissage()"></div>
                  <div class="pointer-events-none absolute top-1/2 h-6 w-6 -translate-x-1/2 -translate-y-1/2 rounded-full border-[3px] border-white bg-[#2957cc] shadow-[0_4px_14px_-2px_rgba(41,87,204,.7)]" [style.left.%]="remplissage()"></div>
                  <input type="range" [min]="1" [max]="maxPourcentage()" [ngModel]="pourcentage()" (ngModelChange)="pourcentage.set(+$event)"
                         aria-label="Pourcentage" class="absolute inset-0 h-full w-full cursor-pointer opacity-0" />
                </div>
                <div class="mt-1 flex justify-between text-[10px] font-medium text-ink-300"><span>1 %</span><span>{{ maxPourcentage() / 2 }} %</span><span>{{ maxPourcentage() }} %</span></div>
                <div class="mt-3 flex flex-wrap gap-1.5">
                  @for (v of raccourcis(); track v) {
                    <button type="button" (click)="pourcentage.set(v)"
                            [class]="'rounded-full px-3 py-1 text-xs font-bold transition ' + (pourcentage() === v ? 'bg-[#12306b] text-white' : 'bg-ink-50 text-ink-600 hover:bg-ink-100')">
                      {{ type() === 'HAUSSE_DEMANDE' ? '+' : '−' }}{{ v }} %
                    </button>
                  }
                </div>
              </div>
            }

            <!-- médicaments concernés : tous, une famille, ou un médicament -->
            <div class="mt-3 rounded-2xl border border-ink-100 bg-white p-3">
              <p class="text-sm font-semibold text-ink-800">Médicaments concernés</p>
              <div class="mt-2 grid grid-cols-2 gap-1.5">
                <button type="button" (click)="perimetre.set('')"
                        [class]="'flex items-center gap-2 rounded-xl px-3 py-2 text-left text-xs font-bold transition ' + (perimetre() === '' ? 'bg-[#12306b] text-white' : 'bg-ink-50 text-ink-600 hover:bg-ink-100')">
                  <mv-icon name="layers" [size]="14" /> Tous
                </button>
                @for (f of familles; track f.cle) {
                  <button type="button" (click)="perimetre.set('cat:' + f.cle)"
                          [class]="'flex items-center gap-2 rounded-xl px-3 py-2 text-left text-xs font-bold transition ' + (perimetre() === 'cat:' + f.cle ? 'text-white' : 'bg-ink-50 text-ink-600 hover:bg-ink-100')"
                          [style.background]="perimetre() === 'cat:' + f.cle ? f.couleur : null">
                    <span class="h-2.5 w-2.5 rounded-full ring-2 ring-white/70" [style.background]="f.couleur"></span> {{ f.nom }}
                  </button>
                }
              </div>
              <button type="button" (click)="choixMedicament.set(!choixMedicament())"
                      [class]="'mt-1.5 flex w-full items-center justify-between rounded-xl px-3 py-2 text-xs font-bold transition ' + (perimetre().startsWith('med:') ? 'bg-[#eef3ff] text-[#12306b] ring-1 ring-[#2957cc]/40' : 'bg-ink-50 text-ink-600 hover:bg-ink-100')">
                <span class="flex items-center gap-2"><mv-icon name="pill" [size]="14" /> {{ medicamentChoisi()?.nomCommercial ?? 'Un seul médicament…' }}</span>
                <mv-icon [name]="choixMedicament() ? 'chevron-up' : 'chevron-down'" [size]="14" />
              </button>
              @if (choixMedicament()) {
                <label class="relative mt-2 block">
                  <mv-icon name="search" [size]="14" class="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-ink-300" />
                  <input [ngModel]="chercheMedicament()" (ngModelChange)="chercheMedicament.set($event)" placeholder="Nom du médicament…"
                         class="w-full rounded-xl border border-ink-100 bg-ink-50/50 py-2 pl-9 pr-3 text-sm outline-none focus:border-aqua-300 focus:bg-white" />
                </label>
                <ul class="mt-1.5 max-h-44 space-y-0.5 overflow-y-auto pr-1">
                  @for (m of medicamentsFiltres(); track m.id) {
                    <li>
                      <button type="button" (click)="perimetre.set('med:' + m.id); choixMedicament.set(false)"
                              [class]="'flex w-full items-center gap-2.5 rounded-lg px-2.5 py-1.5 text-left text-sm transition ' + (perimetre() === 'med:' + m.id ? 'bg-[#eef3ff] font-semibold text-[#12306b]' : 'text-ink-700 hover:bg-ink-50')">
                        <span class="h-2 w-2 shrink-0 rounded-full" [style.background]="couleur(m.categorie)"></span>
                        <span class="flex-1 truncate">{{ m.nomCommercial }}</span>
                        @if (perimetre() === 'med:' + m.id) { <mv-icon name="check" [size]="13" /> }
                      </button>
                    </li>
                  } @empty {
                    <li class="py-3 text-center text-xs text-ink-400">Aucun médicament ne correspond.</li>
                  }
                </ul>
              }
            </div>

            <button type="button" (click)="simuler()" [disabled]="occupe() || !formulaireValide()"
                    class="mt-5 flex w-full items-center justify-center gap-2 rounded-2xl bg-[linear-gradient(135deg,#5b8df5,#2957cc)] px-4 py-3 text-sm font-bold text-white shadow-[0_12px_28px_-12px_rgba(41,87,204,.9)] disabled:opacity-50">
              <mv-icon [name]="occupe() ? 'refresh' : 'sparkles'" [size]="16" /> {{ occupe() ? 'Calcul en cours…' : 'Simuler' }}
            </button>
            <p class="mt-2 text-center text-[11px] text-ink-400">Aucun quota n’est modifié tant que vous n’approuvez pas.</p>
          } @else {
            <!-- Historique -->
            @if (!historique().length) {
              <p class="py-8 text-center text-sm text-ink-500">Aucune simulation pour l’instant.</p>
            }
            <ul class="space-y-2">
              @for (h of historique(); track h.id) {
                <li>
                  <button type="button" (click)="ouvrir(h.id)" class="w-full rounded-2xl border border-ink-100 p-3 text-left hover:border-aqua-200 hover:bg-aqua-50/40">
                    <div class="flex items-start justify-between gap-2">
                      <p class="text-sm font-semibold text-ink-900">{{ titre(h) }}</p>
                      <span [class]="'shrink-0 rounded-full px-2 py-0.5 text-[11px] font-bold ' + tonStatut(h.statut)">{{ libelleStatut(h.statut) }}</span>
                    </div>
                    <p class="mt-1 text-xs text-ink-500">
                      {{ date(h.dateCreation) }} · {{ h.origine === 'AUTOMATIQUE' ? 'automatique' : h.creePar }} ·
                      manque {{ h.manqueAvant }} → {{ h.manqueApres }} · {{ h.quotasModifies }} quota(s)
                    </p>
                  </button>
                </li>
              }
            </ul>
          }
        </div>
      </section>
    }
  `,
  styles: [`@keyframes mvPanneau { from { opacity: 0; transform: translateY(14px) scale(.97); } to { opacity: 1; transform: none; } }`]
})
export class SimulateurCrise implements OnInit {
  private http = inject(HttpClient);

  protected readonly scenarios = SCENARIOS;
  protected ouvert = signal(false);
  protected onglet = signal<'nouveau' | 'historique'>('nouveau');
  protected occupe = signal(false);
  protected erreur = signal<string | null>(null);
  protected message = signal<string | null>(null);
  protected enAttente = signal(0);

  protected type = signal<TypeScenario>('HAUSSE_DEMANDE');
  protected choisirType(t: TypeScenario) { this.type.set(t); if (this.pourcentage() > this.maxPourcentage()) this.pourcentage.set(this.maxPourcentage()); }
  protected pourcentage = signal(30);
  protected perimetre = signal('');
  protected pharmacieId = signal('');

  protected medicaments = signal<Medicament[]>([]);
  protected pharmacies = signal<{ id: string; nom: string; ville?: string }[]>([]);
  protected historique = signal<Resume[]>([]);
  protected detail = signal<Detail | null>(null);
  private charge = false;

  protected formulaireValide = computed(() => this.type() !== 'FERMETURE_PHARMACIE' || !!this.pharmacieId());

  // ---------- présentation des paramètres ----------
  protected readonly familles = FAMILLES;
  protected cherchePharmacie = signal('');
  protected chercheMedicament = signal('');
  protected choixMedicament = signal(false);
  protected maxPourcentage = computed(() => (this.type() === 'HAUSSE_DEMANDE' ? 200 : 90));
  protected remplissage = computed(() => ((Math.min(this.pourcentage(), this.maxPourcentage()) - 1) / (this.maxPourcentage() - 1)) * 100);
  protected raccourcis = computed(() => (this.type() === 'HAUSSE_DEMANDE' ? [10, 25, 50, 100, 150] : [10, 25, 50, 75]));
  protected intensite = computed(() => {
    const r = this.pourcentage() / this.maxPourcentage();
    return r < .2 ? { libelle: 'Légère', ton: 'bg-emerald-50 text-emerald-700' }
      : r < .5 ? { libelle: 'Marquée', ton: 'bg-sky-50 text-sky-700' }
      : { libelle: 'Critique', ton: 'bg-rose-50 text-rose-700' };
  });
  protected pharmaciesFiltrees = computed(() => {
    const q = sansAccents(this.cherchePharmacie());
    return this.pharmacies().filter(p => !q || sansAccents(`${p.nom} ${p.ville ?? ''}`).includes(q));
  });
  protected medicamentsFiltres = computed(() => {
    const q = sansAccents(this.chercheMedicament());
    return this.medicaments().filter(m => !q || sansAccents(m.nomCommercial).includes(q));
  });
  protected medicamentChoisi = computed(() => {
    const p = this.perimetre();
    return p.startsWith('med:') ? this.medicaments().find(m => m.id === +p.slice(4)) ?? null : null;
  });
  protected couleur(c: Categorie) { return FAMILLES.find(f => f.cle === c)?.couleur ?? '#94a3b8'; }
  protected initiales(nom: string) {
    return nom.replace(/^pharmacie\s+(de\s+la\s+|du\s+|des\s+|de\s+)?/i, '').split(/\s+/).slice(0, 2).map(m => m[0]).join('').toUpperCase();
  }

  ngOnInit() {
    this.rafraichirCompteur();
  }

  protected basculer() {
    this.ouvert.update(o => !o);
    if (this.ouvert()) {
      this.erreur.set(null);
      this.rafraichirCompteur();
      if (!this.charge) this.chargerListes();
      if (this.enAttente() > 0 && !this.detail()) this.ouvrirHistorique();
    }
  }

  private chargerListes() {
    forkJoin({
      m: this.http.get<Medicament[]>('/api/medicaments-sensibles').pipe(catchError(() => of([] as Medicament[]))),
      p: this.http.get<Compte[]>('/api/professionnels', { params: { type: 'PHARMACIEN' } }).pipe(catchError(() => of([] as Compte[])))
    }).subscribe(({ m, p }) => {
      this.charge = true;
      this.medicaments.set(m.filter(x => !x.retire));
      this.pharmacies.set(p.map(c => ({ id: c.id, nom: c.nomEtablissement || `${c.prenom ?? ''} ${c.nom ?? ''}`.trim() || c.id, ville: c.ville })));
    });
  }

  private rafraichirCompteur() {
    this.http.get<{ enAttente: number }>('/api/simulations/en-attente').pipe(catchError(() => of({ enAttente: 0 })))
      .subscribe(r => this.enAttente.set(r.enAttente));
  }

  protected ouvrirHistorique() {
    this.onglet.set('historique');
    this.detail.set(null);
    this.http.get<Resume[]>('/api/simulations').subscribe({
      next: l => this.historique.set(l),
      error: e => this.erreur.set(this.texteErreur(e))
    });
  }

  protected ouvrir(id: number) {
    this.message.set(null);
    this.http.get<Detail>(`/api/simulations/${id}`).subscribe({
      next: d => this.detail.set(d),
      error: e => this.erreur.set(this.texteErreur(e))
    });
  }

  protected simuler() {
    const p = this.perimetre();
    const corps = {
      type: this.type(),
      pourcentage: this.type() === 'FERMETURE_PHARMACIE' ? null : this.pourcentage(),
      pharmacieId: this.type() === 'FERMETURE_PHARMACIE' ? this.pharmacieId() : null,
      categorie: p.startsWith('cat:') ? p.slice(4) : null,
      medicamentId: p.startsWith('med:') ? Number(p.slice(4)) : null
    };
    this.occupe.set(true);
    this.erreur.set(null);
    this.message.set(null);
    this.http.post<Detail>('/api/simulations', corps).subscribe({
      next: d => { this.occupe.set(false); this.detail.set(d); this.rafraichirCompteur(); },
      error: e => { this.occupe.set(false); this.erreur.set(this.texteErreur(e)); }
    });
  }

  protected decider(id: number, action: 'approuver' | 'rejeter') {
    this.occupe.set(true);
    this.erreur.set(null);
    this.http.post<Detail>(`/api/simulations/${id}/${action}`, {}).subscribe({
      next: d => {
        this.occupe.set(false);
        this.detail.set(d);
        this.message.set(action === 'approuver'
          ? `Quotas appliqués : ${d.resume.quotasModifies} pharmacie(s) prévenue(s) par notification.`
          : 'Proposition rejetée : aucun quota n’a changé.');
        this.rafraichirCompteur();
        if (this.onglet() === 'historique') this.http.get<Resume[]>('/api/simulations').subscribe(l => this.historique.set(l));
      },
      error: e => { this.occupe.set(false); this.erreur.set(this.texteErreur(e)); }
    });
  }

  /** La description du back, avec le nom de la pharmacie au lieu de son identifiant */
  protected titre(r: Resume) {
    return r.pharmacieId ? r.description.split(r.pharmacieId).join(this.nomPharmacie(r.pharmacieId)) : r.description;
  }

  protected nomPharmacie(id: string) {
    return this.pharmacies().find(p => p.id === id)?.nom ?? `Pharmacie ${id}`;
  }

  protected libelleStatut(s: Statut) {
    return { PROPOSEE: 'En attente', APPROUVEE: 'Appliquée', REJETEE: 'Rejetée' }[s];
  }

  protected tonStatut(s: Statut) {
    return s === 'PROPOSEE' ? 'bg-sky-100 text-sky-800' : s === 'APPROUVEE' ? 'bg-emerald-100 text-emerald-800' : 'bg-ink-100 text-ink-600';
  }

  protected date(iso: string) {
    return new Date(iso).toLocaleString('fr-FR', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
  }

  private texteErreur(e: HttpErrorResponse) {
    if (e.status === 0) return 'Le serveur ne répond pas (Gateway ou medicament-service arrêté).';
    if (e.status === 403) return 'Le simulateur est réservé à l’administrateur.';
    return e.error?.detail ?? 'Une erreur est survenue.';
  }
}
