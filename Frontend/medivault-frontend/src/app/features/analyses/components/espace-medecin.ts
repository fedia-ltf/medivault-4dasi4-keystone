import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Icon } from '../../../shared/icon';
import { AuthService } from '../../../core/auth.service';
import { AnalyseService, ErreurAnalyse, erreurAnalyse } from '../services/analyse.service';
import { Analyse, INTERPRETATIONS, STATUTS, StatutAnalyse, anomalies, nomCourt } from '../models/analyse.model';

// Espace médecin : les analyses qu'il a demandées en consultation, leur statut
// (en attente de rendez-vous, au laboratoire, résultat disponible) et les résultats hors normes.
@Component({
  selector: 'mv-espace-medecin-analyses',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, Icon],
  templateUrl: './espace-medecin.html'
})
export class EspaceMedecinAnalyses implements OnInit {
  private api = inject(AnalyseService);
  private auth = inject(AuthService);

  protected readonly statuts = STATUTS;
  protected readonly interpretations = INTERPRETATIONS;
  protected readonly anomalies = anomalies;
  protected readonly nomCourt = nomCourt;
  protected readonly listeStatuts = Object.entries(STATUTS) as [StatutAnalyse, (typeof STATUTS)[StatutAnalyse]][];

  protected readonly analyses = signal<Analyse[]>([]);
  protected readonly chargement = signal(true);
  protected readonly erreur = signal<ErreurAnalyse | null>(null);
  protected readonly statut = signal<StatutAnalyse | ''>('');
  protected readonly recherche = signal('');
  protected readonly ouverte = signal<number | null>(null);

  protected readonly parStatut = computed(() => {
    const compte: Record<StatutAnalyse, number> = { EN_ATTENTE: 0, EN_COURS: 0, TERMINEE: 0 };
    this.analyses().forEach(a => compte[a.statut]++);
    return compte;
  });
  protected readonly horsNormes = computed(() => this.analyses().filter(a => anomalies(a) > 0).length);
  protected readonly affichees = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    return this.analyses()
      .filter(a => !this.statut() || a.statut === this.statut())
      .filter(a => !q || a.patientId.toLowerCase().includes(q) || a.typeAnalyse.toLowerCase().includes(q));
  });

  ngOnInit(): void { this.charger(); }

  /** GET /api/analyses puis filtre sur le médecin connecté (analyse-service n'a pas de filtre medecinId). */
  protected charger(): void {
    this.chargement.set(true);
    const medecinId = this.auth.id() ?? '';
    this.api.rechercher().subscribe({
      next: toutes => {
        this.analyses.set(toutes
          .filter(a => a.medecinId === medecinId)
          .sort((a, b) => b.dateDemande.localeCompare(a.dateDemande)));
        this.erreur.set(null);
        this.chargement.set(false);
      },
      error: (e: HttpErrorResponse) => { this.erreur.set(erreurAnalyse(e)); this.chargement.set(false); }
    });
  }

  protected basculer(a: Analyse): void {
    this.ouverte.set(this.ouverte() === a.id ? null : a.id);
  }
}
