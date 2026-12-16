import { ChangeDetectionStrategy, Component, ElementRef, Injector, afterNextRender, computed, inject, signal, viewChild } from '@angular/core';
import { Icon } from '../../../../shared/icon';
import { CategorieBadge } from '../../components/categorie-badge';
import { PillIcon } from '../../components/pill-icon';
import { FamillesScene } from '../../components/familles-scene';
import { CATEGORIES, Categorie, Disponibilite, MedicamentSensible, categorieInfo } from '../../models/sensible.model';
import { SensibleService } from '../../services/sensible.service';

const normaliser = (s: string) => s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().trim();
const VARIANTE: Record<Categorie, number> = { STUPEFIANT: 0, PSYCHOTROPE: 1, ABORTIF: 2 };

// Espace de consultation (médecin, patient) : lecture seule.
// Ouverture animée des trois familles, puis la liste des médicaments sensibles ; un clic ouvre la fiche
// du médicament : ce qu'il contient, ses précautions, qu'il se délivre uniquement sur ordonnance, et où le trouver.
@Component({
  selector: 'mv-consultation',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon, CategorieBadge, PillIcon, FamillesScene],
  templateUrl: './consultation-page.html'
})
export class ConsultationPage {
  protected s = inject(SensibleService);

  protected readonly categories = CATEGORIES;
  protected readonly categorieInfo = categorieInfo;
  protected recherche = signal('');
  protected filtreCat = signal<Categorie | null>(null);
  protected choisi = signal<MedicamentSensible | null>(null);
  protected dispo = signal<Disponibilite[]>([]);
  protected liste = computed(() => {
    const q = normaliser(this.recherche()), c = this.filtreCat();
    return this.s.medicaments().filter(m => (!c || m.categorie === c) && (!q || normaliser(`${m.nomCommercial} ${m.dci}`).includes(q)));
  });

  constructor() {
    this.s.charger().subscribe();
  }

  protected variante(m: MedicamentSensible) { return VARIANTE[m.categorie]; }
  /** Photo de la gélule de la famille (même image que l'ouverture du catalogue) */
  protected imageFamille(m: MedicamentSensible) {
    return { STUPEFIANT: 'images/familles/stupefiants.png', PSYCHOTROPE: 'images/familles/psychotropes.png', ABORTIF: 'images/familles/abortifs.png' }[m.categorie];
  }
  private catalogue = viewChild<ElementRef<HTMLElement>>('catalogue');
  /** Clic sur une famille dans l'ouverture : on filtre et on descend jusqu'à la liste */
  protected choisirFamille(c: Categorie) {
    this.filtreCat.set(c);
    this.catalogue()?.nativeElement.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }
  protected libelleEtat(e: Disponibilite['etat']) {
    return { DISPONIBLE: 'Disponible', BIENTOT_EPUISE: 'Bientôt épuisé', INDISPONIBLE: 'Indisponible' }[e];
  }
  protected tonEtat(e: Disponibilite['etat']) {
    return { DISPONIBLE: 'bg-emerald-50 text-emerald-700', BIENTOT_EPUISE: 'bg-sky-50 text-sky-700', INDISPONIBLE: 'bg-rose-50 text-rose-700' }[e];
  }

  protected ouvrir(m: MedicamentSensible) {
    this.choisi.set(m);
    this.dispo.set([]);
    this.s.disponibilites(m.id).subscribe(d => this.dispo.set(d));
    window.scrollTo({ top: 0 });
  }
  private injector = inject(Injector);
  /** Retour depuis une fiche : on reprend directement sur la liste, sans rejouer l'ouverture animée */
  protected fermer() {
    this.choisi.set(null);
    afterNextRender(() => this.catalogue()?.nativeElement.scrollIntoView({ block: 'start' }), { injector: this.injector });
  }
}
