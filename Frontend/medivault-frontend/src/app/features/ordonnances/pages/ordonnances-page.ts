import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { DatePipe } from '@angular/common';
import { forkJoin } from 'rxjs';
import { FormsModule } from '@angular/forms';
import { Icon } from '../../../shared/icon';
import { AuthService } from '../../../core/auth.service';
import { PatientMedecin, PatientsService, initiales } from '../../../core/patients.service';
import { LigneOrdonnance, Ordonnance, OrdonnanceRequest } from '../models/ordonnance.model';
import { OrdonnanceService } from '../services/ordonnance.service';
import { OrdonnancesScene } from '../components/ordonnances-scene';

@Component({
  selector: 'mv-ordonnances-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DatePipe, Icon, OrdonnancesScene],
  template: `
    <section class="enter relative overflow-hidden rounded-[2rem] aurora-dark grain p-8 text-white sm:p-12">
      <div class="absolute inset-0 grid-lines"></div>
      <div class="pointer-events-none absolute inset-y-0 right-0 hidden w-[52%] md:block">
        <mv-ordonnances-scene class="h-full w-full" />
      </div>
      <div class="relative max-w-xl">
        <div class="grid h-14 w-14 place-items-center rounded-2xl bg-aqua-400 text-ink-950">
          <mv-icon name="clipboard" [size]="26" />
        </div>
        <p class="mt-6 font-mono text-xs text-aqua-300">ordonnance-service</p>
        <h2 class="mt-2 font-display text-6xl leading-none">Ordonnances</h2>
        <p class="mt-4 text-lg text-white/60">
          {{ estPatient() ? 'Retrouvez toutes vos ordonnances et le détail de vos traitements.' : 'Créez une ordonnance et retrouvez celles du patient connecté au contrôleur.' }}
        </p>
      </div>
    </section>

    <section class="mt-6 grid gap-6 xl:grid-cols-[1fr_1.4fr]">
      @if ((!estPatient() && !estPharmacien()) && (!estMedecin() || creationOrdonnance())) {
        <form class="card p-6" (ngSubmit)="creer()">
        <div class="flex items-center justify-between gap-3">
          <h3 class="font-display text-2xl text-ink-900">
            {{ ordonnanceEnEdition() ? 'Modifier l’ordonnance' : 'Nouvelle ordonnance' }}
          </h3>
          @if (estMedecin()) {
            <button class="text-sm font-semibold text-ink-500 hover:text-ink-800" type="button" (click)="fermerCreation()">
              Fermer
            </button>
          }
        </div>
        <!-- Le patient est choisi par son NOM (l'identifiant user-service part en coulisse) ;
             le médecin connecté signe l'ordonnance : pas de champ « Médecin ID » pour lui -->
        <div class="mt-5 grid gap-4" [class.sm:grid-cols-2]="!estMedecin()">
          <label class="text-sm font-medium text-ink-600">Patient
            @if (patientVerrouille()) {
              <input class="mt-1 w-full rounded-xl border border-ink-100 bg-white px-3 py-2.5 text-ink-900 outline-none transition focus:border-aqua-400 focus:ring-4 focus:ring-aqua-400/10" type="text" name="patientNom" [value]="nomPatient(saisie.patientId ?? '')" readonly>
            } @else {
              <select class="mt-1 w-full rounded-xl border border-ink-100 bg-white px-3 py-2.5 text-ink-900 outline-none transition focus:border-aqua-400 focus:ring-4 focus:ring-aqua-400/10" name="patientId" [(ngModel)]="saisie.patientId" (ngModelChange)="chargerConsultationsDuPatient($event)" required>
                <option [ngValue]="null" disabled>Choisir un patient</option>
                @for (patientId of patientsParNom(); track patientId) {
                  <option [ngValue]="patientId">{{ nomPatient(patientId) }}</option>
                }
              </select>
            }
          </label>
          <!-- Consultation : ordonnance-service appelle rendezvous-service pour vérifier son rendez-vous -->
          @if (ordonnanceEnEdition() === null) {
            <label class="text-sm font-medium text-ink-600">Consultation
              <select class="mt-1 w-full rounded-xl border border-ink-100 bg-white px-3 py-2.5 text-ink-900 outline-none transition focus:border-aqua-400 focus:ring-4 focus:ring-aqua-400/10" name="consultationId" [(ngModel)]="saisie.consultationId">
                <option [ngValue]="null">— Sans consultation —</option>
                @for (c of consultationsDuPatient(); track c.id) {
                  <option [ngValue]="c.id">{{ c.date | date: 'dd/MM/yyyy HH:mm' }} — {{ c.motif }}{{ c.rendezVousId ? ' (RDV #' + c.rendezVousId + ')' : '' }}</option>
                }
              </select>
              <span class="mt-1 block text-xs text-ink-400">Le rendez-vous de la consultation est vérifié auprès de rendezvous-service.</span>
            </label>
          }
          @if (!estMedecin()) {
            <label class="text-sm font-medium text-ink-600">Médecin ID
              <input class="mt-1 w-full rounded-xl border border-ink-100 bg-white px-3 py-2.5 text-ink-900 outline-none transition focus:border-aqua-400 focus:ring-4 focus:ring-aqua-400/10" type="text" placeholder="medecin-karim" name="medecinId" [(ngModel)]="saisie.medecinId" required>
            </label>
          }
        </div>
        @for (ligne of lignes; track $index; let i = $index) {
          <div class="mt-5 rounded-2xl border border-ink-100 bg-ink-50/40 p-4">
            <div class="mb-3 flex items-center justify-between">
              <p class="text-sm font-semibold text-ink-700">Médicament {{ i + 1 }}</p>
              @if (lignes.length > 1) {
                <button class="text-xs font-semibold text-rose-600 hover:text-rose-700" type="button" (click)="supprimerLigne(i)">
                  Supprimer
                </button>
              }
            </div>
            <!-- Médicament courant (nom libre) ou médicament SENSIBLE choisi dans le catalogue de medicament-service -->
            <div class="flex flex-wrap gap-2 text-xs font-semibold">
              <button type="button" class="chip px-3 py-1.5 {{ ligne.sensible ? 'bg-ink-50 text-ink-500' : 'bg-aqua-500 text-white' }}" (click)="choisirType(ligne, false)">Médicament courant</button>
              <button type="button" class="chip px-3 py-1.5 {{ ligne.sensible ? 'bg-amber-500 text-white' : 'bg-ink-50 text-ink-500' }}" (click)="choisirType(ligne, true)">Médicament sensible</button>
            </div>
            @if (ligne.sensible) {
              <label class="mt-4 block text-sm font-medium text-ink-600">Médicament sensible (catalogue)
                <select class="mt-1 w-full rounded-xl border border-ink-100 bg-white px-3 py-2.5 text-ink-900 outline-none transition focus:border-aqua-400 focus:ring-4 focus:ring-aqua-400/10" [name]="'sensible-' + i" [(ngModel)]="ligne.medicamentId" (ngModelChange)="choisirSensible(ligne, $event)" required>
                  <option [ngValue]="null" disabled>Choisir dans le catalogue</option>
                  @for (m of catalogueSensible(); track m.id) { <option [ngValue]="m.id">{{ m.nomCommercial }} · {{ libelleCategorie(m.categorie) }}</option> }
                </select>
                @if (!catalogueSensible().length) {
                  <span class="mt-1 block text-xs text-rose-600">Catalogue indisponible (medicament-service ne répond pas).</span>
                } @else {
                  <span class="mt-1 block text-xs text-amber-700">Délivré seulement sur cette ordonnance, dans la limite du quota mensuel de la pharmacie.</span>
                }
              </label>
            } @else {
              <label class="mt-4 block text-sm font-medium text-ink-600">Nom du médicament
                <input class="mt-1 w-full rounded-xl border border-ink-100 bg-white px-3 py-2.5 text-ink-900 outline-none transition focus:border-aqua-400 focus:ring-4 focus:ring-aqua-400/10" [name]="'nomMedicament-' + i" [(ngModel)]="ligne.nomMedicament" required>
              </label>
            }
            <div class="mt-4 grid gap-4 sm:grid-cols-3">
              <label class="text-sm font-medium text-ink-600">Posologie
                <input class="mt-1 w-full rounded-xl border border-ink-100 bg-white px-3 py-2.5 text-ink-900 outline-none transition focus:border-aqua-400 focus:ring-4 focus:ring-aqua-400/10" [name]="'posologie-' + i" [(ngModel)]="ligne.posologie" required>
              </label>
              <label class="text-sm font-medium text-ink-600">Durée (jours)
                <input class="mt-1 w-full rounded-xl border border-ink-100 bg-white px-3 py-2.5 text-ink-900 outline-none transition focus:border-aqua-400 focus:ring-4 focus:ring-aqua-400/10" type="number" min="1" [name]="'dureeJours-' + i" [(ngModel)]="ligne.dureeJours" required>
              </label>
              <label class="text-sm font-medium text-ink-600">Quantité
                <input class="mt-1 w-full rounded-xl border border-ink-100 bg-white px-3 py-2.5 text-ink-900 outline-none transition focus:border-aqua-400 focus:ring-4 focus:ring-aqua-400/10" type="number" min="1" [name]="'quantite-' + i" [(ngModel)]="ligne.quantite" required>
              </label>
            </div>
          </div>
        }
        <button class="btn btn-soft mt-4 w-full px-4 py-2.5 text-sm" type="button" (click)="ajouterLigne()">
          <span class="text-lg leading-none">+</span> Ajouter un médicament
        </button>
        @if (erreur()) { <p class="mt-4 text-sm text-rose-600">{{ erreur() }}</p> }
        @if (succes()) { <p class="mt-4 text-sm text-emerald-600">{{ succes() }}</p> }
        <button class="btn btn-primary mt-6 w-full" type="submit" [disabled]="chargement()">
          {{ chargement() ? 'Enregistrement...' : (ordonnanceEnEdition() ? 'Modifier l’ordonnance' : 'Créer l’ordonnance') }}
        </button>
        </form>
      }

      <section class="card p-6"
               [class.xl:col-span-2]="estPatient() || estPharmacien() || (estMedecin() && !creationOrdonnance())">
        <div class="flex items-center justify-between gap-4">
          <div>
            <h3 class="font-display text-2xl text-ink-900">
              {{ estPatient() ? 'Mes ordonnances' : (patientSelectionne() === null ? (estMedecin() || estPharmacien() ? 'Patients' : 'Ordonnances') : 'Ordonnances de ' + nomPatient(patientSelectionne()!)) }}
            </h3>
            <p class="mt-1 text-sm text-ink-400">
              {{ estPatient() ? 'Historique de vos prescriptions' : (patientSelectionne() === null ? (estMedecin() ? (vuePatients() === 'mes' ? 'Les patients que vous avez reçus en consultation' : 'Tous les patients de MediVault') : (estPharmacien() ? 'Choisissez un patient pour voir et traiter ses ordonnances' : 'Toutes les ordonnances')) : (estPharmacien() ? 'Validez ou délivrez une ordonnance : elle est ajoutée automatiquement au dossier médical du patient' : 'Historique complet du patient sélectionné')) }}
            </p>
          </div>
          <div class="flex flex-wrap items-center justify-end gap-2">
            @if (estMedecin() && patientSelectionne() !== null && !creationOrdonnance()) {
              <button class="btn btn-primary px-4 py-2 text-sm" type="button" (click)="ouvrirCreation()">
                <mv-icon name="plus" [size]="15" /> Créer une ordonnance
              </button>
            }
            @if ((estMedecin() || estPharmacien()) && patientSelectionne() !== null) {
              <button class="btn btn-soft px-4 py-2 text-sm" type="button" (click)="selectionnerPatient(null)">
                Tous les patients
              </button>
            }
            <button class="btn btn-soft px-4 py-2 text-sm" type="button" (click)="charger()">Actualiser</button>
          </div>
        </div>
        @if (estMedecin() && derniereCreee() && !creationOrdonnance()) {
          <div class="mt-5 flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-emerald-100 bg-emerald-50 px-4 py-3">
            <p class="text-sm font-medium text-emerald-700">Ordonnance {{ derniereCreee() }} créée avec succès. Son PDF est envoyé par e-mail au patient ; elle sera ajoutée à son dossier médical dès que la pharmacie la validera.</p>
            <button class="btn btn-soft px-4 py-2 text-sm" type="button" (click)="ouvrirCreation()">
              <mv-icon name="plus" [size]="15" /> Créer une autre ordonnance
            </button>
          </div>
        }
        @if (chargementListe()) {
          <p class="mt-8 text-sm text-ink-400">Chargement...</p>
        } @else if (estMedecin() && patientSelectionne() === null) {
          <div class="mt-5 inline-flex rounded-xl bg-ink-50 p-1 text-sm font-semibold">
            <button type="button" class="rounded-lg px-4 py-1.5 transition {{ vuePatients() === 'mes' ? 'bg-white text-ink-900 shadow-sm' : 'text-ink-500 hover:text-ink-800' }}"
                    (click)="changerVuePatients('mes')">
              Mes patients ({{ mesPatientsIds().length }})
            </button>
            <button type="button" class="rounded-lg px-4 py-1.5 transition {{ vuePatients() === 'tous' ? 'bg-white text-ink-900 shadow-sm' : 'text-ink-500 hover:text-ink-800' }}"
                    (click)="changerVuePatients('tous')">
              Tous les patients ({{ tousLesPatients().length }})
            </button>
          </div>
          <div class="relative mt-4">
            <mv-icon name="search" [size]="18" class="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-ink-400" />
            <input class="w-full rounded-xl border border-ink-100 bg-white py-2.5 pl-10 pr-10 text-sm text-ink-900 outline-none transition focus:border-aqua-400 focus:ring-4 focus:ring-aqua-400/10"
                   type="search"
                   name="recherchePatient"
                   [ngModel]="recherchePatient()"
                   (ngModelChange)="rechercherPatients($event)"
                   placeholder="Rechercher un patient (nom ou ID)..."
                   aria-label="Rechercher un patient par nom ou identifiant">
            @if (recherchePatient()) {
              <button class="absolute right-3 top-1/2 -translate-y-1/2 text-lg leading-none text-ink-400 hover:text-ink-700"
                      type="button" aria-label="Effacer la recherche" (click)="rechercherPatients('')">×</button>
            }
          </div>
          @if (!patientsFiltres().length) {
            <p class="mt-8 text-sm text-ink-400">
              {{ recherchePatient() ? 'Aucun patient ne correspond à la recherche.' : (vuePatients() === 'mes' ? 'Aucun patient pour l’instant : ils apparaissent après une consultation avec vous (ou une ordonnance). Voir « Tous les patients ».' : 'Aucun patient enregistré.') }}
            </p>
          } @else {
            <div class="mt-5 grid gap-3 sm:grid-cols-2">
              @for (patientId of patientsFiltres(); track patientId) {
                <article class="flex flex-col rounded-2xl border border-ink-100 p-4 transition hover:border-aqua-300 hover:shadow-sm">
                  <div class="flex items-center gap-3">
                    <div class="grid h-11 w-11 shrink-0 place-items-center rounded-full bg-gradient-to-br from-aqua-400 to-iris-500 text-sm font-bold text-white">
                      {{ initialesPatient(patientId) }}
                    </div>
                    <div class="min-w-0">
                      <p class="truncate font-semibold text-ink-900">{{ nomPatient(patientId) }}</p>
                      <p class="truncate text-xs text-ink-400">Patient <span class="font-mono">#{{ patientId }}</span></p>
                    </div>
                    @if (estMonPatient(patientId)) {
                      <span class="chip ml-auto shrink-0 bg-emerald-50 px-2 py-0.5 text-[11px] text-emerald-700">Mon patient</span>
                    }
                  </div>
                  <div class="mt-3 flex flex-wrap gap-2 text-xs font-semibold">
                    <span class="chip bg-aqua-50 text-aqua-700">{{ consultationsPatient(patientId) }} consultation(s)</span>
                    <span class="chip bg-violet-50 text-violet-700">{{ nombreOrdonnancesPatient(patientId) }} ordonnance(s)</span>
                  </div>
                  @if (derniereConsultation(patientId); as date) {
                    <p class="mt-2 text-xs text-ink-400">Dernière consultation le {{ date | date: 'dd/MM/yyyy' }}</p>
                  }
                  <div class="mt-auto grid gap-2 pt-4 sm:grid-cols-2">
                    <button class="btn btn-soft w-full px-3 py-2 text-sm" type="button" (click)="selectionnerPatient(patientId)">
                      Voir les ordonnances
                    </button>
                    <button class="btn btn-primary w-full px-3 py-2 text-sm" type="button" (click)="creerPour(patientId)">
                      <mv-icon name="plus" [size]="15" /> Créer une ordonnance
                    </button>
                  </div>
                </article>
              }
            </div>
          }
        } @else if (estPharmacien() && patientSelectionne() === null) {
          <!-- Pharmacien : tous les patients (MongoDB), puis les ordonnances du patient choisi -->
          <div class="relative mt-5">
            <mv-icon name="search" [size]="18" class="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-ink-400" />
            <input class="w-full rounded-xl border border-ink-100 bg-white py-2.5 pl-10 pr-3 text-sm text-ink-900 outline-none transition focus:border-aqua-400 focus:ring-4 focus:ring-aqua-400/10"
                   type="search" name="recherchePatientPharmacien" [ngModel]="recherchePatient()" (ngModelChange)="rechercherPatients($event)"
                   placeholder="Rechercher un patient (nom ou ID)..." aria-label="Rechercher un patient">
          </div>
          @if (!patientsFiltres().length) {
            <p class="mt-8 text-sm text-ink-400">{{ recherchePatient() ? 'Aucun patient ne correspond à la recherche.' : 'Aucun patient enregistré.' }}</p>
          } @else {
            <div class="mt-5 grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
              @for (patientId of patientsFiltres(); track patientId) {
                <article class="flex flex-col rounded-2xl border border-ink-100 bg-white p-4 transition hover:border-aqua-300 hover:shadow-sm">
                  <div class="flex items-center gap-3">
                    <div class="grid h-11 w-11 shrink-0 place-items-center rounded-full bg-gradient-to-br from-aqua-400 to-iris-500 text-sm font-bold text-white">
                      {{ initialesPatient(patientId) }}
                    </div>
                    <div class="min-w-0">
                      <p class="truncate font-semibold text-ink-900">{{ nomPatient(patientId) }}</p>
                      <p class="truncate text-xs text-ink-400">Patient <span class="font-mono">#{{ patientId }}</span></p>
                    </div>
                  </div>
                  <div class="mt-3 flex flex-wrap gap-2 text-xs font-semibold">
                    <span class="chip bg-violet-50 text-violet-700">{{ nombreOrdonnancesPatient(patientId) }} ordonnance(s)</span>
                    @if (aTraiterPatient(patientId)) {
                      <span class="chip bg-amber-50 text-amber-700">{{ aTraiterPatient(patientId) }} à traiter</span>
                    }
                  </div>
                  <button class="btn btn-primary mt-auto w-full px-4 py-2 text-sm" style="margin-top: 1rem" type="button" (click)="selectionnerPatient(patientId)">
                    Voir les ordonnances
                  </button>
                </article>
              }
            </div>
          }
        } @else if (estPharmacien()) {
          <!-- Pharmacien : ordonnances du patient choisi, filtre par état et changement d'état sur chaque carte -->
          <div class="mt-5 flex flex-col gap-3 lg:flex-row lg:items-center">
            <div class="relative flex-1">
              <mv-icon name="search" [size]="18" class="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-ink-400" />
              <input class="w-full rounded-xl border border-ink-100 bg-white py-2.5 pl-10 pr-3 text-sm text-ink-900 outline-none transition focus:border-aqua-400 focus:ring-4 focus:ring-aqua-400/10"
                     type="search" name="rechercheOrdonnance" [ngModel]="rechercheOrdonnance()" (ngModelChange)="rechercheOrdonnance.set($event)"
                     placeholder="Rechercher un code d'ordonnance ou un médicament..." aria-label="Rechercher une ordonnance">
            </div>
            <div class="flex flex-wrap gap-1.5">
              @for (f of filtresEtat; track f.value) {
                <button type="button" (click)="filtreEtat.set(f.value)"
                        class="rounded-lg px-3 py-1.5 text-xs font-semibold transition {{ filtreEtat() === f.value ? 'bg-ink-900 text-white' : 'bg-ink-50 text-ink-600 hover:bg-ink-100' }}">
                  {{ f.label }} ({{ nombreParEtat(f.value) }})
                </button>
              }
            </div>
          </div>
          @if (succes()) {
            <p class="mt-4 flex items-center gap-2 rounded-xl border border-emerald-100 bg-emerald-50 px-4 py-2.5 text-sm text-emerald-700">
              <mv-icon name="check" [size]="16" /> {{ succes() }}
            </p>
          }
          @if (erreur()) { <p class="mt-4 rounded-xl border border-rose-100 bg-rose-50 px-4 py-2.5 text-sm text-rose-700">{{ erreur() }}</p> }
          @if (!ordonnancesPharmacien().length) {
            <p class="mt-8 text-sm text-ink-400">Aucune ordonnance ne correspond.</p>
          } @else {
            <div class="mt-5 grid gap-4 md:grid-cols-2 2xl:grid-cols-3">
              @for (ordonnance of ordonnancesPharmacien(); track ordonnance.id) {
                <article class="flex flex-col rounded-2xl border border-ink-100 bg-white p-5 transition hover:border-aqua-300 hover:shadow-sm">
                  <div class="flex items-start justify-between gap-3">
                    <div>
                      <p class="font-mono text-sm font-bold text-ink-900">{{ ordonnance.code }}</p>
                      <p class="mt-0.5 text-xs text-ink-400">N° {{ ordonnance.id }} · émise le {{ ordonnance.dateEmission }}</p>
                    </div>
                    <span class="chip shrink-0 px-3 py-1 text-xs {{ statutClasse(ordonnance.statut) }}">{{ libelleStatut(ordonnance.statut) }}</span>
                  </div>

                  <div class="mt-4 flex items-center gap-3 rounded-xl bg-ink-50/70 p-3">
                    <div class="grid h-10 w-10 shrink-0 place-items-center rounded-full bg-gradient-to-br from-aqua-400 to-iris-500 text-xs font-bold text-white">
                      {{ initialesPatient(ordonnance.patientId) }}
                    </div>
                    <div class="min-w-0">
                      <p class="truncate font-semibold text-ink-900">{{ nomPatient(ordonnance.patientId) }}</p>
                      <p class="truncate text-xs text-ink-400">Patient <span class="font-mono">#{{ ordonnance.patientId }}</span></p>
                    </div>
                  </div>

                  <ul class="mt-3 space-y-1 text-sm text-ink-600">
                    @for (ligne of ordonnance.lignes; track $index) {
                      <li class="flex justify-between gap-2">
                        <span class="truncate">{{ ligne.nomMedicament }}</span>
                        <span class="shrink-0 text-xs text-ink-400">x{{ ligne.quantite }} · {{ ligne.dureeJours }} j</span>
                      </li>
                    }
                  </ul>
                  <p class="mt-2 text-xs text-ink-400">Prescrite par {{ ordonnance.medecinId }}</p>

                  @if (ordonnance.statut === 'EXPIREE') {
                    <p class="mt-4 text-xs font-semibold text-rose-600">Expirée le {{ ordonnance.dateExpiration | date: 'dd/MM/yyyy' }} : plus modifiable.</p>
                  } @else if (ordonnance.statut === 'ANNULEE') {
                    <p class="mt-4 text-xs font-semibold text-ink-600">Annulée par le médecin : à ne pas délivrer.</p>
                  } @else if (!ordonnance.statutModifieParPharmacien) {
                    <div class="mt-4 flex gap-2">
                      <select class="flex-1 rounded-xl border border-ink-100 bg-white px-3 py-2 text-sm text-ink-900 outline-none focus:border-aqua-400 focus:ring-4 focus:ring-aqua-400/10"
                              [ngModel]="etatChoisi(ordonnance)" (ngModelChange)="choisirEtat(ordonnance, $event)" [name]="'etat-' + ordonnance.id"
                              aria-label="Nouvel état de l'ordonnance">
                        @for (statut of statutsModifiables; track statut.value) {
                          <option [value]="statut.value">{{ statut.label }}</option>
                        }
                      </select>
                      <button class="btn btn-primary px-4 py-2 text-sm" type="button"
                              [disabled]="chargement()"
                              (click)="enregistrerEtat(ordonnance)">
                        {{ etatChoisi(ordonnance) === ordonnance.statut ? 'Confirmer' : 'Enregistrer' }}
                      </button>
                    </div>
                    <p class="mt-1.5 text-[11px] text-amber-700">Attention : l'état ne peut être modifié qu'une seule fois.</p>
                  } @else {
                    <p class="mt-4 flex items-center gap-2 rounded-xl border border-ink-100 bg-ink-50 px-3 py-2 text-xs text-ink-600">
                      <mv-icon name="shield-check" [size]="15" class="shrink-0 text-emerald-600" />
                      État définitif, enregistré par la pharmacie : il ne peut plus être modifié.
                    </p>
                  }
                  <button class="btn btn-soft mt-3 w-full px-4 py-2 text-sm" type="button" (click)="ouvrirDetails(ordonnance)">
                    Voir le détail
                  </button>
                </article>
              }
            </div>
          }
        } @else if (!ordonnances().length) {
          <p class="mt-8 text-sm text-ink-400">Aucune ordonnance trouvée.</p>
        } @else {
          <div class="mt-5 space-y-3">
            @for (ordonnance of ordonnances(); track ordonnance.id) {
              <article class="rounded-2xl border border-ink-100 p-4">
                <div class="flex items-center justify-between">
                  <strong class="text-ink-900">{{ ordonnance.code }}</strong>
                  <span class="chip px-3 py-1 {{ statutClasse(ordonnance.statut) }}">{{ ordonnance.statut }}</span>
                </div>
                <p class="mt-2 text-sm text-ink-500">{{ ordonnance.dateEmission }} · {{ ordonnance.lignes.length }} médicament(s)</p>
                <button class="btn btn-soft mt-4 w-full px-4 py-2 text-sm" type="button" (click)="ouvrirDetails(ordonnance)">
                  Voir le détail de l’ordonnance
                </button>
              </article>
            }
          </div>
        }
      </section>
    </section>

    @if (ordonnanceSelectionnee(); as ordonnance) {
      <div class="fixed inset-0 z-[100] grid place-items-center bg-ink-950/50 p-4 backdrop-blur-sm"
           role="presentation" (click)="fermerDetails()">
        <article class="card max-h-[92vh] w-full max-w-4xl overflow-y-auto bg-white p-0 shadow-2xl"
                 role="dialog" aria-modal="true" aria-labelledby="ordonnance-details-title"
                 (click)="$event.stopPropagation()">
          <header class="relative overflow-hidden bg-gradient-to-br from-ink-950 via-ink-900 to-iris-600 px-6 py-7 text-white sm:px-10">
            <div class="pointer-events-none absolute -right-20 -top-32 h-72 w-72 rounded-full border border-white/10"></div>
            <div class="pointer-events-none absolute -right-8 -top-20 h-48 w-48 rounded-full border border-white/10"></div>
            <div class="relative flex items-start justify-between gap-6">
              <div>
                <p class="text-xs font-bold uppercase tracking-[0.25em] text-aqua-300">MediVault</p>
                <p class="mt-2 text-sm text-white/60">Dossier médical sécurisé</p>
                <div class="mt-5 flex flex-wrap items-baseline gap-3">
                  <h3 id="ordonnance-details-title" class="font-display text-4xl leading-none">Ordonnance</h3>
                  <span class="font-mono text-sm text-white/60">{{ ordonnance.code }}</span>
                </div>
                <p class="mt-3 text-sm text-white/70">Émise le {{ ordonnance.dateEmission }} · Expire le {{ ordonnance.dateExpiration }}</p>
              </div>
              <button class="relative grid h-9 w-9 place-items-center rounded-xl text-xl text-white/60 hover:bg-white/10 hover:text-white"
                      type="button" aria-label="Fermer" (click)="fermerDetails()">×</button>
            </div>
          </header>

          <div class="px-6 py-6 sm:px-10">
            <section class="grid gap-4 rounded-2xl border border-ink-100 bg-gradient-to-br from-white to-ink-50 p-5 sm:grid-cols-[auto_1fr_1fr]">
              <div class="grid h-14 w-14 place-items-center rounded-full bg-gradient-to-br from-aqua-400 to-iris-500 text-sm font-bold text-white">
                {{ initialesPatient(ordonnance.patientId) }}
              </div>
              <div class="min-w-0">
                <p class="text-[11px] font-bold uppercase tracking-wider text-ink-400">Patient</p>
                <p class="mt-1 truncate text-lg font-semibold text-ink-900">{{ nomPatient(ordonnance.patientId) }}</p>
                <p class="mt-0.5 truncate font-mono text-sm text-ink-500">{{ ordonnance.patientId }}</p>
              </div>
              <div class="sm:border-l sm:border-ink-200 sm:pl-5">
                <p class="text-[11px] font-bold uppercase tracking-wider text-ink-400">Ordonnance</p>
                <p class="mt-1 text-sm text-ink-600">N° <strong>{{ ordonnance.id }}</strong> · {{ ordonnance.code }}</p>
                <p class="mt-0.5 text-sm text-ink-500">Prescrite par {{ ordonnance.medecinId }}</p>
              </div>
            </section>

            <div class="mt-7 flex items-center justify-between gap-3">
              <div>
                <p class="font-display text-3xl text-iris-600">Rp/</p>
                <p class="text-sm text-ink-400">{{ ordonnance.lignes.length }} prescription{{ ordonnance.lignes.length > 1 ? 's' : '' }}</p>
              </div>
              <span class="chip px-3 py-1 {{ statutClasse(ordonnance.statut) }}">{{ ordonnance.statut }}</span>
            </div>
            <div class="mt-3 space-y-3">
              @for (ligne of ordonnance.lignes; track $index; let i = $index) {
                <div class="rounded-2xl border border-ink-100 border-l-4 border-l-aqua-400 bg-white p-5 shadow-sm">
                  <div class="flex items-start justify-between gap-4">
                    <div>
                      <p class="text-xs font-mono text-ink-400">Médicament {{ i + 1 }}</p>
                      <p class="mt-1 text-lg font-semibold text-ink-900">{{ ligne.nomMedicament }}</p>
                    </div>
                    @if (sensibleDuCatalogue(ligne.medicamentId); as m) {
                      <span class="rounded-lg bg-amber-50 px-2.5 py-1 text-xs font-semibold text-amber-700">Médicament sensible · {{ libelleCategorie(m.categorie) }}</span>
                    } @else {
                      <span class="rounded-lg bg-ink-50 px-2.5 py-1 text-xs font-medium text-ink-500">ID {{ ligne.medicamentId }}</span>
                    }
                  </div>
                  <p class="mt-2 text-sm text-ink-500">{{ ligne.posologie }}</p>
                  <div class="mt-3 flex flex-wrap gap-2 text-xs font-semibold">
                    <span class="chip bg-aqua-50 text-aqua-700">Quantité : {{ ligne.quantite }}</span>
                    <span class="chip bg-emerald-50 text-emerald-700">Durée : {{ ligne.dureeJours }} jours</span>
                  </div>
                </div>
              }
            </div>

            <div class="mt-5 rounded-2xl border border-aqua-100 bg-aqua-50/60 p-4">
              <p class="text-sm font-semibold text-ink-800">Prescripteur</p>
              <p class="mt-1 text-sm text-ink-500">Médecin ID : {{ ordonnance.medecinId }}</p>
            </div>
            @if (ordonnance.statut === 'EXPIREE') {
              <p class="mt-5 rounded-2xl border border-rose-100 bg-rose-50 px-4 py-3 text-sm text-rose-700">
                Ordonnance expirée le {{ ordonnance.dateExpiration | date: 'dd/MM/yyyy' }} (3 mois après sa rédaction) :
                elle ne peut plus être délivrée ni modifiée. Une nouvelle ordonnance est nécessaire.
              </p>
            } @else if (ordonnance.statut === 'ANNULEE') {
              <p class="mt-5 rounded-2xl border border-ink-200 bg-ink-50 px-4 py-3 text-sm text-ink-700">
                Ordonnance annulée par le médecin : elle ne peut plus être délivrée ni modifiée.
                Le dossier médical et le patient ont été prévenus (événement OrdonnanceAnnulee).
              </p>
            } @else if (estPharmacien() && !ordonnance.statutModifieParPharmacien) {
              <section class="mt-5 rounded-2xl border border-amber-100 bg-amber-50/70 p-4">
                <p class="text-sm font-semibold text-ink-800">Modifier l’état de l’ordonnance</p>
                <div class="mt-3 flex flex-col gap-3 sm:flex-row sm:items-end">
                  <label class="flex-1 text-sm font-medium text-ink-600">
                    Nouvel état
                    <select class="mt-1 w-full rounded-xl border border-ink-100 bg-white px-3 py-2.5 text-ink-900 outline-none focus:border-aqua-400 focus:ring-4 focus:ring-aqua-400/10"
                            [ngModel]="statutEnModification()" (ngModelChange)="statutEnModification.set($event)">
                      @for (statut of statutsModifiables; track statut.value) {
                        <option [value]="statut.value">{{ statut.label }}</option>
                      }
                    </select>
                  </label>
                  <button class="btn btn-primary px-4 py-2.5 text-sm" type="button"
                          [disabled]="chargement()"
                          (click)="modifierStatut(ordonnance)">
                    {{ chargement() ? 'Enregistrement...' : 'Enregistrer l’état' }}
                  </button>
                </div>
              </section>
            } @else if (estPharmacien()) {
              <p class="mt-5 rounded-2xl border border-ink-100 bg-ink-50 px-4 py-3 text-sm text-ink-500">
                L’état a déjà été modifié par le pharmacien et ne peut plus être changé.
              </p>
            }
            @if (annulable(ordonnance)) {
              <section class="mt-5 rounded-2xl border border-rose-100 bg-rose-50/60 p-4">
                <p class="text-sm font-semibold text-ink-800">Annuler l’ordonnance</p>
                <p class="mt-1 text-xs text-ink-500">Possible tant qu’elle n’a pas été délivrée. Le patient est notifié et le dossier médical mis à jour.</p>
                <div class="mt-3 flex flex-col gap-3 sm:flex-row sm:items-end">
                  <label class="flex-1 text-sm font-medium text-ink-600">
                    Motif (facultatif)
                    <input class="mt-1 w-full rounded-xl border border-ink-100 bg-white px-3 py-2.5 text-ink-900 outline-none focus:border-rose-300 focus:ring-4 focus:ring-rose-200/40"
                           type="text" name="motifAnnulation" maxlength="200" placeholder="Ex. erreur de posologie"
                           [ngModel]="motifAnnulation()" (ngModelChange)="motifAnnulation.set($event)">
                  </label>
                  <button class="rounded-xl bg-rose-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-rose-700 disabled:opacity-50"
                          type="button" [disabled]="chargement()" (click)="annulerOrdonnance(ordonnance)">
                    {{ chargement() ? 'Annulation...' : 'Annuler l’ordonnance' }}
                  </button>
                </div>
              </section>
            }
            <div class="mt-6 flex flex-col-reverse gap-3 sm:flex-row sm:justify-end">
              @if (!estPatient() && !estPharmacien()) {
                <button class="btn btn-soft px-4 py-2.5 text-sm" type="button" (click)="modifierDepuisDetails(ordonnance)">
                  Modifier
                </button>
                <button class="rounded-xl bg-rose-50 px-4 py-2.5 text-sm font-semibold text-rose-700 hover:bg-rose-100"
                        type="button" (click)="demanderSuppression(ordonnance)">
                  Supprimer
                </button>
              }
              <button class="btn btn-primary px-4 py-2.5 text-sm" type="button" (click)="imprimer(ordonnance)">
                Imprimer / PDF
              </button>
              <button class="btn btn-soft px-4 py-2.5 text-sm" type="button" (click)="fermerDetails()">Fermer</button>
            </div>
          </div>
        </article>
      </div>
    }

    @if (ordonnanceASupprimer(); as ordonnance) {
      <div class="fixed inset-0 z-[110] grid place-items-center bg-ink-950/60 p-4 backdrop-blur-sm"
           role="presentation" (click)="annulerSuppression()">
        <article class="card w-full max-w-md p-6 shadow-2xl"
                 role="alertdialog" aria-modal="true" aria-labelledby="delete-title"
                 (click)="$event.stopPropagation()">
          <div class="grid h-12 w-12 place-items-center rounded-2xl bg-rose-50 text-rose-600">
            <mv-icon name="alert" [size]="24" />
          </div>
          <h3 id="delete-title" class="mt-5 font-display text-2xl text-ink-900">Supprimer l’ordonnance ?</h3>
          <p class="mt-2 text-sm leading-6 text-ink-500">
            L’ordonnance <strong class="text-ink-800">{{ ordonnance.code }}</strong> et ses médicaments seront définitivement supprimés.
          </p>
          <div class="mt-6 grid gap-3 sm:grid-cols-2">
            <button class="btn btn-soft w-full px-4 py-2.5 text-sm" type="button" (click)="annulerSuppression()">
              Annuler
            </button>
            <button class="w-full rounded-xl bg-rose-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-rose-700 disabled:opacity-50"
                    type="button" [disabled]="chargement()" (click)="confirmerSuppression()">
              {{ chargement() ? 'Suppression...' : 'Oui, supprimer' }}
            </button>
          </div>
        </article>
      </div>
    }
  `
})
export class OrdonnancesPage {
  private readonly api = inject(OrdonnanceService);
  private readonly annuaire = inject(PatientsService);
  protected readonly auth = inject(AuthService);
  private readonly http = inject(HttpClient);
  /** Catalogue des médicaments sensibles (medicament-service) : un médicament sensible se CHOISIT ici, son id est celui du catalogue. */
  protected readonly catalogueSensible = signal<MedicamentCatalogue[]>([]);
  protected readonly utilisateur = this.auth.utilisateur;
  protected readonly saisie = { patientId: null as string | null, medecinId: null as string | null, consultationId: null as number | null };

  /** Consultations du patient choisi (dossier-service), pour rattacher l'ordonnance à l'une d'elles */
  protected readonly consultationsDuPatient = signal<ConsultationChoix[]>([]);
  protected readonly lignes: LigneSaisie[] = [this.nouvelleLigne()];
  protected readonly ordonnances = signal<Ordonnance[]>([]);
  protected readonly patients = signal<string[]>([]);
  protected readonly tousLesPatients = signal<string[]>([]);
  protected readonly patientSelectionne = signal<string | null>(null);
  protected readonly recherchePatient = signal('');
  protected readonly chargementListe = signal(true);
  protected readonly chargement = signal(false);
  protected readonly erreur = signal('');
  protected readonly succes = signal('');
  protected readonly ordonnanceSelectionnee = signal<Ordonnance | null>(null);
  protected readonly ordonnanceEnEdition = signal<number | null>(null);
  protected readonly creationOrdonnance = signal(false);
  protected readonly ordonnanceASupprimer = signal<Ordonnance | null>(null);
  protected readonly statutEnModification = signal('');
  /** Noms des patients (user-service) et consultations avec le médecin connecté (dossier-service) */
  protected readonly nomsPatients = signal<Record<string, string>>({});
  protected readonly consultations = signal<Record<string, PatientMedecin>>({});
  /** Code de la dernière ordonnance créée : affiche « Créer une autre ordonnance » */
  protected readonly derniereCreee = signal<string | null>(null);
  /** Médecin : « Mes patients » (consultation ou ordonnance avec lui) ou « Tous les patients » */
  protected readonly vuePatients = signal<'mes' | 'tous'>('mes');
  /** Pharmacien : recherche, filtre par état et état choisi sur chaque carte */
  protected readonly rechercheOrdonnance = signal('');
  protected readonly filtreEtat = signal('TOUTES');
  private readonly etatsChoisis = signal<Record<number, string>>({});
  protected readonly filtresEtat = [
    { value: 'TOUTES', label: 'Toutes' },
    { value: 'EN_ATTENTE_VERIFICATION', label: 'En attente' },
    { value: 'VALIDEE', label: 'Validées' },
    { value: 'PARTIELLEMENT_DELIVREE', label: 'Partielles' },
    { value: 'DELIVREE', label: 'Délivrées' },
    { value: 'EXPIREE', label: 'Expirées' },
    { value: 'ANNULEE', label: 'Annulées' }
  ];
  protected readonly mesPatientsIds = signal<string[]>([]);
  protected readonly statuts = [
    { value: 'EN_ATTENTE_VERIFICATION', label: 'En attente de vérification' },
    { value: 'VALIDEE', label: 'Validée' },
    { value: 'PARTIELLEMENT_DELIVREE', label: 'Partiellement délivrée' },
    { value: 'DELIVREE', label: 'Délivrée' },
    { value: 'EXPIREE', label: 'Expirée' },
    { value: 'ANNULEE', label: 'Annulée' }
  ];
  /** « Expirée » n'est jamais choisi à la main (expiration automatique) ; « Annulée » est réservé au médecin. */
  protected readonly statutsModifiables = this.statuts.filter(s => s.value !== 'EXPIREE' && s.value !== 'ANNULEE');
  protected readonly estPatient = () => this.auth.utilisateur()?.role === 'PATIENT';
  protected readonly estMedecin = () => this.auth.utilisateur()?.role === 'MEDECIN';
  protected readonly estPharmacien = () => this.auth.utilisateur()?.role === 'PHARMACIEN';
  /** Le médecin connecté signe l'ordonnance avec son identifiant user-service */
  private readonly medecinConnecte = () => this.estMedecin() ? (this.auth.id() ?? null) : null;

  protected libelleStatut(statut: string): string {
    return this.statuts.find(s => s.value === statut)?.label ?? statut;
  }

  /** Pharmacien : ordonnances filtrées par état et par recherche (nom ou ID du patient, code). */
  protected ordonnancesPharmacien(): Ordonnance[] {
    const etat = this.filtreEtat();
    const q = this.rechercheOrdonnance().trim().toLowerCase();
    return this.ordonnances()
      .filter(o => etat === 'TOUTES' || o.statut === etat)
      .filter(o => !q || o.code.toLowerCase().includes(q) || o.patientId.toLowerCase().includes(q)
        || this.nomPatient(o.patientId).toLowerCase().includes(q)
        || o.lignes.some(l => l.nomMedicament.toLowerCase().includes(q)))
      .sort((a, b) => b.id - a.id);
  }

  /** Ordonnances du patient encore à traiter par la pharmacie (en attente ou validées, pas encore délivrées). */
  protected aTraiterPatient(patientId: string): number {
    return this.ordonnances().filter(o => o.patientId === patientId
      && (o.statut === 'EN_ATTENTE_VERIFICATION' || o.statut === 'VALIDEE' || o.statut === 'PARTIELLEMENT_DELIVREE')).length;
  }

  protected nombreParEtat(etat: string): number {
    return etat === 'TOUTES' ? this.ordonnances().length : this.ordonnances().filter(o => o.statut === etat).length;
  }

  protected etatChoisi(ordonnance: Ordonnance): string {
    return this.etatsChoisis()[ordonnance.id] ?? ordonnance.statut;
  }

  protected choisirEtat(ordonnance: Ordonnance, etat: string) {
    this.etatsChoisis.update(e => ({ ...e, [ordonnance.id]: etat }));
  }

  /** Change l'état depuis la carte : ordonnance-service publie le changement, dossier-service l'ajoute au dossier. */
  protected enregistrerEtat(ordonnance: Ordonnance) {
    const etat = this.libelleStatut(this.etatChoisi(ordonnance));
    if (!confirm(`Passer ${ordonnance.code} à « ${etat} » ? Cet état sera définitif : il ne pourra plus être modifié.`)) return;
    this.statutEnModification.set(this.etatChoisi(ordonnance));
    this.modifierStatut(ordonnance);
  }

  protected statutClasse(statut: string) {
    return {
      VALIDEE: 'bg-emerald-50 text-emerald-700',
      EN_ATTENTE_VERIFICATION: 'bg-amber-50 text-amber-700',
      EXPIREE: 'bg-rose-50 text-rose-700',
      ANNULEE: 'bg-ink-100 text-ink-500 line-through',
      PARTIELLEMENT_DELIVREE: 'bg-violet-50 text-violet-700',
      DELIVREE: 'bg-sky-50 text-sky-700'
    }[statut] ?? 'bg-ink-100 text-ink-600';
  }

  constructor() {
    this.charger();
    this.http.get<MedicamentCatalogue[]>('/api/medicaments-sensibles').subscribe({
      next: liste => this.catalogueSensible.set([...liste].sort((a, b) => a.nomCommercial.localeCompare(b.nomCommercial))),
      error: () => this.catalogueSensible.set([])
    });
  }

  protected sensibleDuCatalogue(id: number | null): MedicamentCatalogue | undefined {
    return id === null ? undefined : this.catalogueSensible().find(m => m.id === id);
  }

  protected libelleCategorie(categorie: string): string {
    return ({ STUPEFIANT: 'stupéfiant', PSYCHOTROPE: 'psychotrope', ABORTIF: 'abortif' } as Record<string, string>)[categorie]
      ?? categorie.toLowerCase();
  }

  protected choisirType(ligne: LigneSaisie, sensible: boolean) {
    if (ligne.sensible === sensible) return;
    ligne.sensible = sensible;
    ligne.medicamentId = null;
    ligne.nomMedicament = '';
  }

  /**
   * Le nom vient du catalogue : l'ordonnance et medicament-service parlent du même médicament.
   * La molécule (DCI) est ajoutée au nom, « Subutex 8 mg (buprénorphine) » : le contrôle d'allergie
   * d'ordonnance-service la reconnaît aussi bien que le nom commercial.
   */
  protected choisirSensible(ligne: LigneSaisie, id: number | null) {
    const m = this.sensibleDuCatalogue(id);
    ligne.nomMedicament = !m ? '' : m.dci?.trim() ? `${m.nomCommercial} (${m.dci.trim()})` : m.nomCommercial;
  }

  /**
   * Médicament courant : identifiant calculé à partir du nom, toujours >= 100000,
   * donc jamais confondu avec un médicament sensible du catalogue (1, 2, 3...).
   */
  private identifiantCourant(nom: string): number {
    let h = 0;
    for (const c of nom.trim().toLowerCase()) h = (h * 31 + c.charCodeAt(0)) % 900000;
    return 100000 + h;
  }

  protected charger() {
    this.chargementListe.set(true);
    const utilisateur = this.auth.utilisateur();
    const medecinId = this.medecinConnecte();
    if (medecinId && this.patientSelectionne() === null) {
      this.chargerMesPatients(medecinId);
      return;
    }
    if (this.estPharmacien() && this.patientSelectionne() === null) {
      this.chargerPatientsPharmacien();
      return;
    }
    const appel = utilisateur?.role === 'PATIENT'
      ? this.api.parPatient(utilisateur.id ?? '')
      : this.patientSelectionne() === null
        ? this.api.toutes()
        : this.api.parPatient(this.patientSelectionne()!);
    appel.subscribe({
      next: ordonnances => {
        this.ordonnances.set(ordonnances);
        this.chargerNoms(ordonnances.map(ordonnance => ordonnance.patientId));
        this.chargementListe.set(false);
      },
      error: () => { this.erreur.set('Impossible de charger les ordonnances.'); this.chargementListe.set(false); }
    });
  }

  /**
   * Médecin : ses patients = ceux qui ont eu une consultation avec lui (dossier-service),
   * plus ceux à qui il a déjà prescrit une ordonnance.
   */
  private chargerMesPatients(medecinId: string) {
    forkJoin({
      ordonnances: this.api.toutes(),
      patients: this.annuaire.patientsDuMedecin(medecinId),
      tous: this.annuaire.tousLesPatients()
    }).subscribe({
      next: ({ ordonnances, patients, tous }) => {
        const miennes = ordonnances.filter(ordonnance => ordonnance.medecinId === medecinId);
        this.ordonnances.set(miennes);
        this.consultations.set(Object.fromEntries(patients.map(p => [p.patientId, p])));
        const mes = [...new Set([...patients.map(p => p.patientId), ...miennes.map(o => o.patientId)])];
        // les plus récemment vus d'abord, puis par identifiant
        const ordre = (a: string, b: string) =>
          (this.derniereConsultation(b) ?? '').localeCompare(this.derniereConsultation(a) ?? '') || a.localeCompare(b);
        mes.sort(ordre);
        const ids = [...new Set([...mes, ...tous])].sort(ordre);
        this.mesPatientsIds.set(mes);
        this.tousLesPatients.set(ids);
        this.chargerNoms(ids);
        this.appliquerFiltrePatient(this.recherchePatient());
        this.chargementListe.set(false);
      },
      error: () => { this.erreur.set('Impossible de charger vos patients.'); this.chargementListe.set(false); }
    });
  }

  /** Pharmacien : tous les patients de MongoDB (et ceux qui ont des ordonnances), avec le nombre d'ordonnances. */
  private chargerPatientsPharmacien() {
    forkJoin({ ordonnances: this.api.toutes(), patients: this.annuaire.tousLesPatients() }).subscribe({
      next: ({ ordonnances, patients }) => {
        this.ordonnances.set(ordonnances);
        const ids = [...new Set([...patients, ...ordonnances.map(o => o.patientId)])];
        this.tousLesPatients.set(ids);
        this.chargerNoms(ids);
        // patients avec des ordonnances à traiter d'abord, puis par nom
        ids.sort((a, b) => (this.aTraiterPatient(b) - this.aTraiterPatient(a))
          || this.nomPatient(a).localeCompare(this.nomPatient(b)));
        this.tousLesPatients.set([...ids]);
        this.appliquerFiltrePatient(this.recherchePatient());
        this.chargementListe.set(false);
      },
      error: () => { this.erreur.set('Impossible de charger les patients.'); this.chargementListe.set(false); }
    });
  }

  private chargerNoms(patientIds: string[]) {
    const manquants = patientIds.filter(id => !(id in this.nomsPatients()));
    if (!manquants.length) return;
    this.annuaire.noms$(manquants).subscribe(noms => {
      this.nomsPatients.update(actuels => ({ ...actuels, ...noms }));
      if (this.recherchePatient()) this.appliquerFiltrePatient(this.recherchePatient());
    });
  }

  /** Patients triés par nom pour la liste de la nouvelle ordonnance. */
  protected patientsParNom(): string[] {
    return [...this.tousLesPatients()].sort((a, b) => this.nomPatient(a).localeCompare(this.nomPatient(b)));
  }

  protected nomPatient(patientId: string): string {
    if (this.estPatient() && patientId === this.auth.id()) return this.auth.nom();
    return this.nomsPatients()[patientId] ?? patientId;
  }

  protected initialesPatient(patientId: string): string {
    return initiales(this.nomPatient(patientId));
  }

  protected consultationsPatient(patientId: string): number {
    return this.consultations()[patientId]?.nombreConsultations ?? 0;
  }

  protected derniereConsultation(patientId: string): string | null {
    return this.consultations()[patientId]?.derniereConsultation ?? null;
  }

  /** Le champ patient est verrouillé quand le médecin crée pour le patient sélectionné. */
  protected patientVerrouille(): boolean {
    return this.estMedecin() && this.patientSelectionne() !== null && this.ordonnanceEnEdition() === null;
  }

  protected selectionnerPatient(patientId: string | null) {
    this.patientSelectionne.set(patientId);
    this.filtreEtat.set('TOUTES');
    this.rechercheOrdonnance.set('');
    this.succes.set('');
    this.erreur.set('');
    this.creationOrdonnance.set(false);
    this.ordonnanceEnEdition.set(null);
    this.saisie.patientId = patientId;
    this.charger();
  }

  /** Bouton « Créer une ordonnance » d'une carte patient : ouvre le formulaire pour ce patient. */
  protected creerPour(patientId: string) {
    this.selectionnerPatient(patientId);
    this.ouvrirCreation();
  }

  /** Nouvelle ordonnance : pour le patient sélectionné, ou pour un patient à choisir dans la liste. */
  protected ouvrirCreation() {
    const patientId = this.patientSelectionne();
    this.ordonnanceEnEdition.set(null);
    this.derniereCreee.set(null);
    this.erreur.set('');
    this.succes.set('');
    this.saisie.patientId = patientId;
    this.saisie.medecinId = this.medecinConnecte() ?? this.saisie.medecinId;
    this.chargerConsultationsDuPatient(patientId);
    this.lignes.splice(0, this.lignes.length, this.nouvelleLigne());
    this.creationOrdonnance.set(true);
  }

  /** Consultations du patient (les plus récentes d'abord) ; un médecin ne voit que les siennes. */
  protected chargerConsultationsDuPatient(patientId: string | null) {
    this.saisie.consultationId = null;
    this.consultationsDuPatient.set([]);
    if (!patientId) return;
    const medecinId = this.medecinConnecte();
    this.http.get<{ consultations?: ConsultationChoix[] }>(`/api/dossiers/patient/${encodeURIComponent(patientId)}`).subscribe({
      next: dossier => {
        if (this.saisie.patientId !== patientId) return;
        const liste = (dossier.consultations ?? [])
          .filter(c => !medecinId || c.medecinId === medecinId)
          .sort((a, b) => (b.date ?? '').localeCompare(a.date ?? ''));
        this.consultationsDuPatient.set(liste);
        this.saisie.consultationId = liste[0]?.id ?? null;
      },
      error: () => this.consultationsDuPatient.set([])
    });
  }

  protected fermerCreation() {
    this.creationOrdonnance.set(false);
    this.ordonnanceEnEdition.set(null);
  }

  protected nombreOrdonnancesPatient(patientId: string): number {
    return this.ordonnances().filter(ordonnance => ordonnance.patientId === patientId).length;
  }

  protected patientsFiltres(): string[] {
    return this.patients();
  }

  protected rechercherPatients(query: string) {
    this.recherchePatient.set(query);
    this.appliquerFiltrePatient(query);
  }

  protected changerVuePatients(vue: 'mes' | 'tous') {
    this.vuePatients.set(vue);
    this.appliquerFiltrePatient(this.recherchePatient());
  }

  /** Mes patients d'abord ; un patient « vu » = au moins une consultation ou une ordonnance avec moi. */
  protected estMonPatient(patientId: string): boolean {
    return this.mesPatientsIds().includes(patientId);
  }

  private appliquerFiltrePatient(query: string) {
    const recherche = query.trim().toLowerCase();
    const base = this.vuePatients() === 'mes' && this.estMedecin() ? this.mesPatientsIds() : this.tousLesPatients();
    if (!recherche) {
      this.patients.set(base);
      return;
    }
    this.patients.set(base.filter(patientId =>
      patientId.toLowerCase().includes(recherche) ||
      this.nomPatient(patientId).toLowerCase().includes(recherche)
    ));
  }

  protected ajouterLigne() {
    this.lignes.push(this.nouvelleLigne());
  }

  protected supprimerLigne(index: number) {
    this.lignes.splice(index, 1);
  }

  protected ouvrirDetails(ordonnance: Ordonnance) {
    this.ordonnanceSelectionnee.set(ordonnance);
    this.statutEnModification.set(ordonnance.statut);
  }

  protected fermerDetails() {
    this.ordonnanceSelectionnee.set(null);
  }

  /** Motif saisi dans le détail avant d'annuler */
  protected readonly motifAnnulation = signal('');

  /** Le médecin prescripteur peut annuler tant que l'ordonnance n'est pas délivrée (ni expirée, ni annulée). */
  protected annulable(ordonnance: Ordonnance): boolean {
    return this.estMedecin() && ordonnance.medecinId === this.medecinConnecte()
      && (ordonnance.statut === 'EN_ATTENTE_VERIFICATION' || ordonnance.statut === 'VALIDEE');
  }

  protected annulerOrdonnance(ordonnance: Ordonnance) {
    if (!confirm(`Annuler définitivement l’ordonnance ${ordonnance.code} ? Elle ne pourra plus être délivrée.`)) return;
    this.chargement.set(true);
    this.erreur.set('');
    this.succes.set('');
    const motif = this.motifAnnulation().trim() || null;
    this.api.annuler(ordonnance.id, motif).subscribe({
      next: updated => {
        this.chargement.set(false);
        this.motifAnnulation.set('');
        this.ordonnanceSelectionnee.set(updated);
        this.ordonnances.update(liste => liste.map(item => item.id === updated.id ? updated : item));
        this.succes.set(`${updated.code} annulée : ${this.nomPatient(updated.patientId)} est prévenu et son dossier médical est mis à jour.`);
      },
      error: (e: { error?: { detail?: string } }) => {
        this.chargement.set(false);
        this.erreur.set(e.error?.detail ?? 'L’annulation a été refusée par le serveur.');
      }
    });
  }

  protected modifierStatut(ordonnance: Ordonnance) {
    const statut = this.statutEnModification();
    // Le pharmacien peut aussi confirmer l'état actuel (ex. « Validée ») : il devient alors définitif.
    if (!this.estPharmacien() || !statut) return;
    this.chargement.set(true);
    this.erreur.set('');
    this.api.modifierStatut(ordonnance.id, statut).subscribe({
      next: updated => {
        this.chargement.set(false);
        this.ordonnanceSelectionnee.set(updated);
        this.ordonnances.update(liste => liste.map(item => item.id === updated.id ? updated : item));
        this.succes.set(`${updated.code} est maintenant « ${this.libelleStatut(updated.statut)} » : ajoutée au dossier médical de ${this.nomPatient(updated.patientId)}.`);
      },
      error: () => {
        this.chargement.set(false);
        this.erreur.set('La modification de l’état a été refusée par le serveur.');
      }
    });
  }

  protected imprimer(ordonnance: Ordonnance) {
    const utilisateur = this.utilisateur();
    const patient = utilisateur?.role === 'PATIENT'
      ? { name: utilisateur.nom, email: utilisateur.email }
      : { name: this.nomPatient(ordonnance.patientId), email: '' };
    const data = encodeURIComponent(JSON.stringify({
      ...ordonnance,
      patient
    }));
    window.open(`/ordonnance-medivault.html?data=${data}`, '_blank', 'noopener,noreferrer');
  }

  protected modifierDepuisDetails(ordonnance: Ordonnance) {
    if (this.estMedecin()) this.creationOrdonnance.set(true);
    this.ordonnanceEnEdition.set(ordonnance.id);
    this.saisie.patientId = ordonnance.patientId;
    this.saisie.medecinId = ordonnance.medecinId;
    this.lignes.splice(0, this.lignes.length, ...ordonnance.lignes.map(ligne => ({
      sensible: !!this.sensibleDuCatalogue(ligne.medicamentId),
      medicamentId: ligne.medicamentId,
      nomMedicament: ligne.nomMedicament,
      posologie: ligne.posologie,
      dureeJours: ligne.dureeJours,
      quantite: ligne.quantite
    })));
    this.fermerDetails();
    this.succes.set('');
    this.erreur.set('');
  }

  protected demanderSuppression(ordonnance: Ordonnance) {
    this.ordonnanceASupprimer.set(ordonnance);
  }

  protected annulerSuppression() {
    if (!this.chargement()) this.ordonnanceASupprimer.set(null);
  }

  protected confirmerSuppression() {
    const ordonnance = this.ordonnanceASupprimer();
    if (!ordonnance) return;
    this.chargement.set(true);
    this.api.supprimer(ordonnance.id).subscribe({
      next: () => {
        this.chargement.set(false);
        this.ordonnanceASupprimer.set(null);
        this.fermerDetails();
        this.succes.set(`Ordonnance ${ordonnance.code} supprimée.`);
        this.charger();
      },
      error: () => {
        this.chargement.set(false);
        this.erreur.set('La suppression a été refusée par le serveur.');
      }
    });
  }

  protected creer() {
    this.erreur.set('');
    this.succes.set('');
    if (this.estMedecin()) this.saisie.medecinId = this.medecinConnecte();   // le médecin connecté signe l'ordonnance
    for (const ligne of this.lignes) {       // courant : id déduit du nom ; sensible : id du catalogue
      if (!ligne.sensible && ligne.nomMedicament.trim()) ligne.medicamentId = this.identifiantCourant(ligne.nomMedicament);
    }
    const lignesValides = this.lignes.every(ligne =>
      ligne.medicamentId !== null && ligne.medicamentId > 0 &&
      ligne.nomMedicament.trim() &&
      ligne.posologie.trim() &&
      ligne.dureeJours !== null && ligne.dureeJours > 0 &&
      ligne.quantite !== null && ligne.quantite > 0
    );
    if (!this.saisie.patientId?.trim() || this.saisie.medecinId === null || !this.lignes.length || !lignesValides) {
      this.erreur.set('Veuillez remplir tous les champs avec des valeurs valides.');
      return;
    }
    this.chargement.set(true);
    const patientId = this.saisie.patientId!.trim();
    const request: OrdonnanceRequest = {
      patientId,
      medecinId: this.saisie.medecinId,
      ...(this.ordonnanceEnEdition() === null && this.saisie.consultationId !== null ? { consultationId: this.saisie.consultationId } : {}),
      lignes: this.lignes.map(ligne => ({
        medicamentId: ligne.medicamentId!,
        nomMedicament: ligne.nomMedicament,
        posologie: ligne.posologie,
        dureeJours: ligne.dureeJours!,
        quantite: ligne.quantite!
      }))
    };
    const id = this.ordonnanceEnEdition();
    const appel = id === null ? this.api.creer(request) : this.api.modifier(id, request);
    appel.subscribe({
      next: ordonnance => {
        this.chargement.set(false);
        this.ordonnanceEnEdition.set(null);
        this.succes.set(`Ordonnance ${ordonnance.code} ${id === null ? 'créée' : 'modifiée'} avec succès.`);
        if (this.estMedecin()) {
          this.creationOrdonnance.set(false);
          if (id === null) this.derniereCreee.set(ordonnance.code);
          this.saisie.patientId = this.patientSelectionne();
          this.saisie.medecinId = this.medecinConnecte();
          this.lignes.splice(0, this.lignes.length, this.nouvelleLigne());
        } else {
          this.reinitialiserFormulaire();
        }
        this.charger();
      },
      error: (e: { status?: number; error?: { detail?: string; conflits?: string[] } }) => {
        this.chargement.set(false);
        // 409 « Conflit médicament » : ordonnance-service a trouvé une allergie dans le dossier (dossier-service)
        const conflits = e.error?.conflits;
        this.erreur.set(conflits?.length
          ? 'Ordonnance refusée — ' + conflits.join(' ; ')
          : e.status === 0 ? 'ordonnance-service ne répond pas.'
          : (e.error?.detail ?? 'La création a été refusée par le serveur.'));
      }
    });
  }

  private nouvelleLigne(): LigneSaisie {
    return { sensible: false, medicamentId: null, nomMedicament: '', posologie: '', dureeJours: null, quantite: null };
  }

  private reinitialiserFormulaire() {
    this.saisie.patientId = null;
    this.saisie.medecinId = this.medecinConnecte();
    this.lignes.splice(0, this.lignes.length, this.nouvelleLigne());
  }
}

interface LigneSaisie {
  /** true : choisi dans le catalogue des médicaments sensibles */
  sensible: boolean;
  medicamentId: number | null;
  nomMedicament: string;
  posologie: string;
  dureeJours: number | null;
  quantite: number | null;
}

/** Médicament sensible du catalogue de medicament-service (GET /api/medicaments-sensibles) */
interface MedicamentCatalogue {
  id: number;
  nomCommercial: string;
  dci: string;
  categorie: string;
}

/** Consultation proposée dans le formulaire d'ordonnance (dossier-service) */
interface ConsultationChoix {
  id: number;
  medecinId: string;
  date: string;
  motif: string;
  rendezVousId?: number | null;
}
