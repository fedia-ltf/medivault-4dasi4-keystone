import { ChangeDetectionStrategy, Component, ElementRef, Injector, afterNextRender, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, Scroll } from '@angular/router';
import { filter, take, timeout } from 'rxjs';
import { Icon } from '../../../../shared/icon';
import { CategorieBadge } from '../../components/categorie-badge';
import { PillIcon } from '../../components/pill-icon';
import { FamillesScene } from '../../components/familles-scene';
import { SidePanel } from '../../components/side-panel';
import { Point, PointPharmacie, ProximiteService } from '../../services/proximite.service';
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

  // Ce qui est ouvert (médicament, pharmacie) est gardé dans l'adresse de la page (?med=…&ph=…) :
  // en revenant de Google Maps (onglet fermé, retour arrière, page rechargée sur téléphone), on retrouve la même fiche,
  // et le bouton « retour » du navigateur ramène de la fiche à la liste.
  private router = inject(Router);
  private route = inject(ActivatedRoute);
  private parametres = toSignal(this.route.queryParamMap);

  constructor() {
    this.s.charger().subscribe();
    effect(() => {
      const q = this.parametres(), meds = this.s.medicaments(), dispo = this.dispo();
      const medId = Number(q?.get('med')) || null, phId = Number(q?.get('ph')) || null;
      untracked(() => {
        if (!medId) {
          this.pharmacieVue.set(null);
          if (this.choisi()) this.retourListe();
          return;
        }
        const m = meds.find(x => x.id === medId);
        if (!m) return;                                     // les médicaments ne sont pas encore chargés
        if (this.choisi()?.id !== m.id) { this.afficher(m); return; }
        this.pharmacieVue.set(phId ? dispo.find(d => d.pharmacieId === phId) ?? null : null);
      });
    });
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
    const liste = this.dispo().filter(d => (!g || d.gouvernorat === g)
      && (!q || normaliser(`${d.nom} ${d.ville} ${d.adresse ?? ''} ${d.gouvernorat}`).includes(q)));
    if (this.etatProche() !== 'pret') return liste;
    const km = this.distances();
    return [...liste].sort((a, b) => (km.get(a.pharmacieId)?.km ?? Infinity) - (km.get(b.pharmacieId)?.km ?? Infinity));
  });

  // ---------- « Les plus proches » : votre position (GPS ou gouvernorat choisi) et la distance de chaque pharmacie ----------
  private proximite = inject(ProximiteService);
  protected readonly listeGouvernorats = this.proximite.gouvernorats;
  protected etatProche = signal<'inactif' | 'position' | 'calcul' | 'pret' | 'refuse'>('inactif');
  protected depart = signal<{ point: Point; libelle: string } | null>(null);
  protected distances = signal(new Map<number, { km: number; precision: PointPharmacie['precision'] }>());
  protected avancement = signal(0);
  private tour = 0;                                       // annule un calcul en cours si on change de médicament

  protected async lesPlusProches() {
    if (this.etatProche() === 'pret' || this.etatProche() === 'refuse') { this.annulerProche(); return; }
    this.etatProche.set('position');
    try {
      const p = await this.proximite.maPosition();
      await this.calculer({ point: p, libelle: p.precisionM > 1500 ? 'votre position (approximative)' : 'votre position' });
    } catch {
      this.etatProche.set('refuse');                       // on propose alors de choisir son gouvernorat
    }
  }
  protected async depuisGouvernorat(nom: string) {
    const c = this.proximite.centre(nom);
    if (c) await this.calculer({ point: c, libelle: 'le centre de ' + nom });
  }
  protected annulerProche() { this.tour++; this.etatProche.set('inactif'); this.depart.set(null); this.distances.set(new Map()); }

  private async calculer(depart: { point: Point; libelle: string }) {
    const tour = ++this.tour;
    this.depart.set(depart);
    this.etatProche.set('calcul');
    this.avancement.set(0);
    const km = new Map<number, { km: number; precision: PointPharmacie['precision'] }>();
    let n = 0;
    for (const d of this.dispo()) {
      const c = await this.proximite.coordonnees(d.adresse, d.ville);
      if (tour !== this.tour) return;                       // un autre calcul a commencé entre-temps
      if (c) km.set(d.pharmacieId, { km: this.proximite.distanceKm(depart.point, c), precision: c.precision });
      this.avancement.set(++n);
      this.distances.set(new Map(km));
    }
    this.etatProche.set('pret');
  }
  protected kmTexte(id: number) {
    const v = this.distances().get(id);
    if (!v) return '';
    const precis = v.precision === 'adresse';
    if (v.km < 1) return precis ? `${Math.max(50, Math.round(v.km * 1000 / 10) * 10)} m` : '≈ moins de 1 km';
    return (precis ? '' : '≈ ') + `${v.km < 10 ? v.km.toFixed(1).replace('.', ',') : Math.round(v.km)} km`;
  }
  protected kmPrecis(id: number) { return this.distances().get(id)?.precision === 'adresse'; }
  /** Carte (Google Maps, sans clé) centrée sur l'adresse de la pharmacie */
  protected carte = computed<SafeResourceUrl | null>(() => {
    const d = this.pharmacieVue();
    return d ? this.sanitizer.bypassSecurityTrustResourceUrl(`https://www.google.com/maps?q=${encodeURIComponent(this.lieu(d))}&output=embed`) : null;
  });
  /** Lieu cherché sur la carte : l'adresse enregistrée et la ville (sans le nom, pour ne pas tomber sur une autre pharmacie) */
  protected lieu(d: Disponibilite) { return (d.adresse ? [d.adresse, d.ville] : [d.nom, d.ville]).concat('Tunisie').filter(Boolean).join(', '); }
  protected itineraire(d: Disponibilite) { return `https://www.google.com/maps/dir/?api=1&destination=${encodeURIComponent(this.lieu(d))}`; }
  /** Sur ordinateur, on ne peut pas appeler : on copie l'adresse (à coller dans un message, un GPS…) */
  protected adresseCopiee = signal(false);
  protected async copierAdresse(d: Disponibilite) {
    const texte = [d.nom, d.adresse, d.ville, d.telephone ? 'Tél. ' + d.telephone : ''].filter(Boolean).join(', ');
    try { await navigator.clipboard.writeText(texte); } catch {
      const z = document.createElement('textarea'); z.value = texte; document.body.appendChild(z); z.select(); document.execCommand('copy'); z.remove();
    }
    this.adresseCopiee.set(true);
    setTimeout(() => this.adresseCopiee.set(false), 2000);
  }
  protected horaires(d: Disponibilite) {
    if (!d.heureDebut || !d.heureFin) return '';
    const J: Record<string, string> = { MONDAY: 'Lun', TUESDAY: 'Mar', WEDNESDAY: 'Mer', THURSDAY: 'Jeu', FRIDAY: 'Ven', SATURDAY: 'Sam', SUNDAY: 'Dim' };
    const jours = (d.jours ?? []).map(j => J[j] ?? j).join(' · ');
    return `${jours ? jours + ' — ' : ''}${d.heureDebut.slice(0, 5)} – ${d.heureFin.slice(0, 5)}`;
  }

  /** Ouvre la fiche d'un médicament (une nouvelle entrée dans l'historique : « retour » revient à la liste) */
  protected ouvrir(m: MedicamentSensible) { this.router.navigate([], { relativeTo: this.route, queryParams: { med: m.id } }); }
  protected fermer() { this.router.navigate([], { relativeTo: this.route, queryParams: {} }); }
  protected voirPharmacie(d: Disponibilite) { this.allerA({ ph: d.pharmacieId }); }
  protected fermerPharmacie() { this.allerA({ ph: null }); }
  private allerA(p: Record<string, number | null>) {
    this.router.navigate([], { relativeTo: this.route, queryParams: p, queryParamsHandling: 'merge', replaceUrl: true });
  }

  private afficher(m: MedicamentSensible) {
    this.choisi.set(m);
    this.dispo.set([]);
    this.rechercheLieu.set(''); this.gouvernorat.set(null); this.pharmacieVue.set(null); this.annulerProche();
    this.s.disponibilites(m.id).subscribe(d => this.dispo.set(d));
    window.scrollTo({ top: 0 });
  }
  private injector = inject(Injector);
  /** Retour depuis une fiche : on reprend directement sur la liste, sans rejouer l'ouverture animée */
  private retourListe() {
    this.choisi.set(null);
    const versListe = () => this.catalogue()?.nativeElement.scrollIntoView({ block: 'start' });
    afterNextRender(versListe, { injector: this.injector });
    // le routeur remonte la page en haut juste après chaque navigation : on redescend sur la liste après lui
    this.router.events.pipe(filter(e => e instanceof Scroll), take(1), timeout(1000))
      .subscribe({ next: () => setTimeout(versListe), error: () => {} });
  }
}
