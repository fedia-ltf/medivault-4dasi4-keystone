import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { forkJoin } from 'rxjs';
import { Icon } from '../../../shared/icon';
import { AuthService } from '../../../core/auth.service';
import { AnalyseService, ErreurAnalyse, erreurAnalyse } from '../services/analyse.service';
import {
  Analyse, INTERPRETATIONS, LigneResultat, STATUTS, anomalies, interpreter, ligneVide, nomCourt
} from '../models/analyse.model';

// Espace laboratoire : analyses à traiter (EN_COURS chez ce laboratoire) et saisie des résultats.
// La saisie déclenche côté serveur les deux appels synchrones d'analyse-service :
// user-service (compte LABORANTIN actif ?) puis dossier-service (accès au dossier toujours actif ?).
// Leurs refus (403) et pannes (503) s'affichent tels quels dans le formulaire.
@Component({
  selector: 'mv-espace-laboratoire',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DatePipe, Icon],
  templateUrl: './espace-laboratoire.html'
})
export class EspaceLaboratoire implements OnInit {
  private api = inject(AnalyseService);
  private auth = inject(AuthService);

  protected readonly statuts = STATUTS;
  protected readonly interpretations = INTERPRETATIONS;
  protected readonly interpreter = interpreter;
  protected readonly anomalies = anomalies;
  protected readonly nomCourt = nomCourt;

  protected readonly aTraiter = signal<Analyse[]>([]);
  protected readonly traitees = signal<Analyse[]>([]);
  protected readonly chargement = signal(true);
  protected readonly onglet = signal<'atraiter' | 'historique'>('atraiter');

  protected readonly selection = signal<Analyse | null>(null);
  protected lignes: LigneResultat[] = [ligneVide()];
  protected readonly envoi = signal(false);
  protected readonly erreur = signal<ErreurAnalyse | null>(null);
  protected readonly succes = signal('');

  protected readonly anomaliesDuMois = computed(() =>
    this.traitees().reduce((n, a) => n + anomalies(a), 0));

  protected get laboratoireId(): string { return this.auth.id() ?? ''; }

  ngOnInit(): void { this.charger(); }

  protected charger(): void {
    this.chargement.set(true);
    forkJoin({
      enCours: this.api.rechercher({ statut: 'EN_COURS', laboratoireId: this.laboratoireId }),
      terminees: this.api.rechercher({ statut: 'TERMINEE', laboratoireId: this.laboratoireId })
    }).subscribe({
      next: ({ enCours, terminees }) => {
        this.aTraiter.set(enCours);
        this.traitees.set([...terminees].sort((a, b) => (b.dateResultat ?? '').localeCompare(a.dateResultat ?? '')));
        this.chargement.set(false);
        const choisie = this.selection();
        if (choisie && !enCours.some(a => a.id === choisie.id)) this.selection.set(null);
      },
      error: (e: HttpErrorResponse) => { this.erreur.set(erreurAnalyse(e)); this.chargement.set(false); }
    });
  }

  protected choisir(a: Analyse): void {
    this.selection.set(a);
    this.lignes = [ligneVide()];
    this.erreur.set(null);
    this.succes.set('');
  }

  protected fermer(): void { this.selection.set(null); this.erreur.set(null); }

  protected ajouterLigne(): void { this.lignes = [...this.lignes, ligneVide()]; }

  protected retirerLigne(i: number): void {
    if (this.lignes.length > 1) this.lignes = this.lignes.filter((_, j) => j !== i);
  }

  protected lignesValides(): boolean {
    return this.lignes.every(l => l.parametre.trim() && l.unite.trim()
      && l.valeur != null && l.referenceMin != null && l.referenceMax != null && l.referenceMin <= l.referenceMax);
  }

  protected enregistrer(): void {
    const analyse = this.selection();
    if (!analyse || !this.lignesValides()) return;
    this.envoi.set(true);
    this.erreur.set(null);
    this.api.saisirResultat(analyse.id, {
      laboratoireId: this.laboratoireId,
      resultats: this.lignes.map(l => ({ ...l, parametre: l.parametre.trim(), unite: l.unite.trim() }))
    }).subscribe({
      next: terminee => {
        this.envoi.set(false);
        const n = anomalies(terminee);
        this.succes.set(`Résultat de l'analyse n°${terminee.id} (${terminee.typeAnalyse}) enregistré`
          + (n ? ` · ${n} valeur(s) hors normes` : ' · toutes les valeurs sont normales')
          + '. Le dossier du patient et le médecin sont prévenus (ResultatDisponible).');
        this.selection.set(null);
        this.charger();
      },
      error: (e: HttpErrorResponse) => { this.envoi.set(false); this.erreur.set(erreurAnalyse(e)); }
    });
  }
}
