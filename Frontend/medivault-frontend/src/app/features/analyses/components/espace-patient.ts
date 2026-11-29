import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { Icon } from '../../../shared/icon';
import { AuthService } from '../../../core/auth.service';
import { AnalyseService, ErreurAnalyse, erreurAnalyse } from '../services/analyse.service';
import { Analyse, INTERPRETATIONS, STATUTS, anomalies, nomCourt, positionJauge } from '../models/analyse.model';

// Espace patient : « Mes résultats ». Chaque analyse avec son statut ; les résultats disponibles
// avec leur interprétation en couleur (NORMAL, BAS, ELEVE) et une jauge par rapport aux valeurs de référence.
@Component({
  selector: 'mv-espace-patient-analyses',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, RouterLink, Icon],
  templateUrl: './espace-patient.html'
})
export class EspacePatientAnalyses implements OnInit {
  private api = inject(AnalyseService);
  private auth = inject(AuthService);

  protected readonly statuts = STATUTS;
  protected readonly interpretations = INTERPRETATIONS;
  protected readonly anomalies = anomalies;
  protected readonly nomCourt = nomCourt;
  protected readonly positionJauge = positionJauge;

  protected readonly analyses = signal<Analyse[]>([]);
  protected readonly chargement = signal(true);
  protected readonly erreur = signal<ErreurAnalyse | null>(null);
  protected readonly filtre = signal<'toutes' | 'resultats' | 'encours'>('toutes');

  protected readonly disponibles = computed(() => this.analyses().filter(a => a.statut === 'TERMINEE'));
  protected readonly enCours = computed(() => this.analyses().filter(a => a.statut !== 'TERMINEE'));
  protected readonly horsNormes = computed(() => this.disponibles().reduce((n, a) => n + anomalies(a), 0));
  protected readonly affichees = computed(() => {
    switch (this.filtre()) {
      case 'resultats': return this.disponibles();
      case 'encours': return this.enCours();
      default: return this.analyses();
    }
  });

  ngOnInit(): void { this.charger(); }

  protected charger(): void {
    this.chargement.set(true);
    this.api.duPatient(this.auth.id() ?? '').subscribe({
      next: a => { this.analyses.set(a); this.erreur.set(null); this.chargement.set(false); },
      error: (e: HttpErrorResponse) => { this.erreur.set(erreurAnalyse(e)); this.chargement.set(false); }
    });
  }
}
