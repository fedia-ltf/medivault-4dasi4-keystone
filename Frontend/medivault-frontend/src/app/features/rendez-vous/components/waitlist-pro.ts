import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { Icon } from '../../../shared/icon';
import { DemandeAttente, JourSemaine } from '../models/rendezvous.model';
import { WaitlistService } from '../services/waitlist.service';

const LABELS_JOURS: Record<JourSemaine, string> = {
  MONDAY: 'Lun',
  TUESDAY: 'Mar',
  WEDNESDAY: 'Mer',
  THURSDAY: 'Jeu',
  FRIDAY: 'Ven',
  SATURDAY: 'Sam'
};

// Vue dédiée aux professionnels (Médecin / Laborantin) :
// Affiche uniquement les demandes actives (EN_ATTENTE / PROPOSE) liées à leur activité.
@Component({
  selector: 'mv-waitlist-pro',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon],
  template: `
    <div class="card p-6 enter">
      <div class="flex flex-wrap items-center justify-between gap-3 mb-5">
        <div>
          <h3 class="font-bold text-ink-900 text-lg">Demandes en liste d’attente</h3>
          <p class="text-xs text-ink-400">
            Disponibilités souhaitées par les patients en attente d’un créneau pour votre agenda.
          </p>
        </div>
        <button type="button" (click)="charger()" class="btn btn-soft px-3.5 py-2 text-xs">
          <mv-icon name="refresh" [size]="14" [class.animate-spin]="chargement()" /> Actualiser
        </button>
      </div>

      @if (chargement()) {
        <div class="space-y-2">
          @for (i of [1,2]; track i) {
            <div class="h-14 rounded-xl bg-[linear-gradient(90deg,#eef3f9_0%,#f8fafd_50%,#eef3f9_100%)] bg-[length:200%_100%] animate-shimmer"></div>
          }
        </div>
      } @else if (demandes().length === 0) {
        <div class="rounded-2xl border border-dashed border-ink-200 py-10 text-center text-ink-400 text-sm">
          Aucune demande en attente pour le moment.
        </div>
      } @else {
        <div class="overflow-x-auto">
          <table class="w-full text-sm text-left">
            <thead>
              <tr class="border-b border-ink-100 text-xs font-semibold text-ink-400 uppercase">
                <th class="py-3 px-3">Patient</th>
                <th class="py-3 px-3">Période</th>
                <th class="py-3 px-3">Jours préférés</th>
                <th class="py-3 px-3">Horaires souhaités</th>
                <th class="py-3 px-3">Motif</th>
                <th class="py-3 px-3 text-right">Statut</th>
              </tr>
            </thead>
            <tbody>
              @for (d of demandes(); track d.id) {
                <tr class="border-b border-ink-50 hover:bg-aqua-50/20 transition">
                  <td class="py-3 px-3 font-mono text-xs font-bold text-ink-700">{{ d.patientId }}</td>
                  <td class="py-3 px-3 text-xs text-ink-600">{{ d.dateDebutSouhaitee }} → {{ d.dateFinSouhaitee }}</td>
                  <td class="py-3 px-3 text-xs text-ink-700">{{ formaterJours(d.joursPreferes) }}</td>
                  <td class="py-3 px-3 text-xs font-semibold text-aqua-700">{{ d.heureDebut.slice(0,5) }} – {{ d.heureFin.slice(0,5) }}</td>
                  <td class="py-3 px-3 text-xs text-ink-600">{{ d.motif }}</td>
                  <td class="py-3 px-3 text-right">
                    <span class="chip text-xs {{ d.statut === 'PROPOSE' ? 'bg-amber-100 text-amber-800' : 'bg-indigo-100 text-indigo-800' }}">
                      {{ d.statut }}
                    </span>
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      }
    </div>
  `
})
export class WaitlistProComponent {
  private waitlist = inject(WaitlistService);

  professionnelId = input.required<string>();
  protected demandes = signal<DemandeAttente[]>([]);
  protected chargement = signal(true);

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
    this.waitlist.demandesProfessionnel(id).subscribe({
      next: liste => {
        this.demandes.set(liste);
        this.chargement.set(false);
      },
      error: () => this.chargement.set(false)
    });
  }

  protected formaterJours(jours: JourSemaine[]) {
    if (!jours || jours.length === 0) return 'Tous les jours';
    return jours.map(j => LABELS_JOURS[j] ?? j).join(', ');
  }
}
