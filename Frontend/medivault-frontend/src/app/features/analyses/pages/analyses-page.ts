import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Icon } from '../../../shared/icon';
import { AuthService } from '../../../core/auth.service';
import { AnalysesScene } from '../components/analyses-scene';
import { EspaceLaboratoire } from '../components/espace-laboratoire';
import { EspacePatientAnalyses } from '../components/espace-patient';
import { EspaceMedecinAnalyses } from '../components/espace-medecin';

// Page principale du module Analyses (analyse-service, port 8086) :
// le rôle du compte connecté choisit l'espace affiché (laboratoire, patient ou médecin).
@Component({
  selector: 'mv-analyses-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, Icon, AnalysesScene, EspaceLaboratoire, EspacePatientAnalyses, EspaceMedecinAnalyses],
  template: `
    <section class="enter relative overflow-hidden rounded-[2rem] aurora-dark grain p-8 text-white sm:p-12">
      <div class="absolute inset-0 grid-lines"></div>
      <div class="pointer-events-none absolute inset-y-0 right-0 hidden w-[52%] md:block">
        <mv-analyses-scene class="h-full w-full" />
      </div>
      <div class="relative max-w-xl">
        <div class="grid h-14 w-14 place-items-center rounded-2xl bg-aqua-400 text-ink-950">
          <mv-icon name="flask" [size]="26" />
        </div>
        <p class="mt-6 font-mono text-xs text-aqua-300">analyse-service · Port 8086</p>
        <h2 class="mt-2 font-display text-5xl leading-none sm:text-6xl">Analyses</h2>
        <p class="mt-4 text-base text-white/60 sm:text-lg">{{ intro() }}</p>
        @if (espace()) {
          <span class="chip mt-6 bg-aqua-400/15 px-3 py-1.5 text-aqua-300"><mv-icon [name]="espace()!.icone" [size]="14" /> {{ espace()!.libelle }}</span>
        }
      </div>
    </section>

    @switch (auth.role()) {
      @case ('LABORANTIN') { <mv-espace-laboratoire /> }
      @case ('PATIENT') { <mv-espace-patient-analyses /> }
      @case ('MEDECIN') { <mv-espace-medecin-analyses /> }
      @default {
        <p class="card mt-4 p-6 text-sm text-ink-500">
          Connectez-vous en tant que <b>laboratoire</b>, <b>patient</b> ou <b>médecin</b> pour utiliser le module Analyses.
        </p>
      }
    }

    <a routerLink="/app/dashboard" class="btn btn-soft mt-6 px-5 py-3 text-sm">
      <mv-icon name="chevron-left" [size]="16" /> Retour au tableau de bord
    </a>
  `
})
export class AnalysesPage {
  protected readonly auth = inject(AuthService);

  protected readonly espace = computed(() => {
    switch (this.auth.role()) {
      case 'LABORANTIN': return { libelle: 'Espace laboratoire', icone: 'flask' };
      case 'PATIENT': return { libelle: 'Espace patient', icone: 'user' };
      case 'MEDECIN': return { libelle: 'Espace médecin', icone: 'stethoscope' };
      default: return null;
    }
  });

  protected readonly intro = computed(() => {
    switch (this.auth.role()) {
      case 'LABORANTIN': return 'Analyses confiées à votre laboratoire et saisie des résultats, vérifiés auprès de user-service et du dossier patient.';
      case 'PATIENT': return 'Vos analyses et leurs résultats, avec leur interprétation par rapport aux valeurs de référence.';
      case 'MEDECIN': return 'Les analyses demandées en consultation : rendez-vous au laboratoire, suivi et résultats.';
      default: return 'Demandes d\'analyses, saisie des résultats par le laboratoire et diffusion au dossier.';
    }
  });
}
