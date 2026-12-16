import { ChangeDetectionStrategy, Component, ElementRef, Injector, afterNextRender, computed, inject, signal, viewChild } from '@angular/core';
import { Icon } from '../../../../shared/icon';
import { CategorieBadge } from '../../components/categorie-badge';
import { PillIcon } from '../../components/pill-icon';
import { FamillesScene } from '../../components/familles-scene';
import { SidePanel } from '../../components/side-panel';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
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
  imports: [Icon, CategorieBadge, PillIcon, FamillesScene, SidePanel],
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

  // ---------- Où le trouver : recherche par gouvernorat ou par nom, fiche de la pharmacie ----------
  private sanitizer = inject(DomSanitizer);
  protected rechercheLieu = signal('');
  protected gouvernorat = signal<string | null>(null);
  protected pharmacieVue = signal<Disponibilite | null>(null);
  /** Les gouvernorats où ce médicament est disponible, avec le nombre de pharmacies */
  protected gouvernorats = computed(() => {
    const n = new Map<string, number>();
    this.dispo().forEach(d => n.set(d.gouvernorat, (n.get(d.gouvernorat) ?? 0) + 1));
    return [...n.entries()].sort((a, b) => a[0].localeCompare(b[0])).map(([nom, nb]) => ({ nom, nb }));
  });
  protected dispoFiltree = computed(() => {
    const q = normaliser(this.rechercheLieu()), g = this.gouvernorat();
    return this.dispo().filter(d => (!g || d.gouvernorat === g)
      && (!q || normaliser(`${d.nom} ${d.ville} ${d.adresse ?? ''} ${d.gouvernorat}`).includes(q)));
  });
  /** Carte (Google Maps, sans clé) centrée sur l'adresse de la pharmacie */
  protected carte = computed<SafeResourceUrl | null>(() => {
    const d = this.pharmacieVue();
    return d ? this.sanitizer.bypassSecurityTrustResourceUrl(`https://www.google.com/maps?q=${encodeURIComponent(this.lieu(d))}&output=embed`) : null;
  });
  protected lieu(d: Disponibilite) { return [d.nom, d.adresse, d.ville, 'Tunisie'].filter(Boolean).join(', '); }
  protected itineraire(d: Disponibilite) { return `https://www.google.com/maps/dir/?api=1&destination=${encodeURIComponent(this.lieu(d))}`; }
  protected telephoneLien(t: string) { return 'tel:' + t.replace(/[^\d+]/g, ''); }
  protected horaires(d: Disponibilite) {
    if (!d.heureDebut || !d.heureFin) return '';
    const J: Record<string, string> = { MONDAY: 'Lun', TUESDAY: 'Mar', WEDNESDAY: 'Mer', THURSDAY: 'Jeu', FRIDAY: 'Ven', SATURDAY: 'Sam', SUNDAY: 'Dim' };
    const jours = (d.jours ?? []).map(j => J[j] ?? j).join(' · ');
    return `${jours ? jours + ' — ' : ''}${d.heureDebut.slice(0, 5)} – ${d.heureFin.slice(0, 5)}`;
  }

  protected ouvrir(m: MedicamentSensible) {
    this.choisi.set(m);
    this.dispo.set([]);
    this.rechercheLieu.set(''); this.gouvernorat.set(null); this.pharmacieVue.set(null);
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
