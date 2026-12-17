import { ChangeDetectionStrategy, Component, ElementRef, computed, forwardRef, input, model, signal, viewChild } from '@angular/core';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';
import { Icon } from './icon';
import { ACCENTS, Accent, CLASSES_PANNEAU, cacherPanneau, montrerPanneau, placerPanneau, suivreDefilement } from './menu-flottant';

const MOIS_COURTS = ['janv.', 'févr.', 'mars', 'avr.', 'mai', 'juin', 'juil.', 'août', 'sept.', 'oct.', 'nov.', 'déc.'];
const MOIS_LONGS = ['janvier', 'février', 'mars', 'avril', 'mai', 'juin', 'juillet', 'août', 'septembre', 'octobre', 'novembre', 'décembre'];
const JOURS_SEMAINE = ['lun.', 'mar.', 'mer.', 'jeu.', 'ven.', 'sam.', 'dim.'];

const deux = (n: number) => String(n).padStart(2, '0');
/** « 2026-07 » pour l'année 2026 et l'index de mois 6 */
const cleMois = (annee: number, mois: number) => `${annee}-${deux(mois + 1)}`;
/** « 2026-07-14 » */
const cleJour = (annee: number, mois: number, jour: number) => `${cleMois(annee, mois)}-${deux(jour)}`;
const majuscule = (t: string) => t.charAt(0).toUpperCase() + t.slice(1);

function maintenant() {
  const d = new Date();
  return { mois: cleMois(d.getFullYear(), d.getMonth()), jour: cleJour(d.getFullYear(), d.getMonth(), d.getDate()) };
}

let compteur = 0;

// Choix d'un mois (« AAAA-MM ») ou, avec [avecJour], d'un jour (« AAAA-MM-JJ »), aux couleurs de MediVault.
// Remplace le calendrier gris du navigateur.
// - vue « mois » : grille de 12 mois ; avec [avecJour], cliquer un mois ouvre ses jours ;
// - vue « jours » : calendrier du mois (lundi en premier), « Tout le mois » pour garder le mois entier ;
// - [min] / [max] (« AAAA-MM » ou « AAAA-MM-JJ ») : ce qui est avant / après est grisé et ne peut pas être choisi ;
// - clavier : flèches, Page précédente/suivante, Entrée, Échap.
@Component({
  selector: 'mv-choix-mois',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon],
  providers: [{ provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => ChoixMois), multi: true }],
  host: {
    class: 'block',
    '(document:pointerdown)': 'clicDehors($event)',
    '(window:resize)': 'replacer()'
  },
  template: `
    <button #declencheur type="button" [id]="id + '-bouton'" aria-haspopup="dialog" [attr.aria-expanded]="ouvert()"
            [attr.aria-label]="etiquette() ? etiquette() + ' : ' + affiche() : null" [disabled]="desactive()"
            (click)="basculer()" (keydown)="clavierBouton($event)" (blur)="toucher()"
            [class]="variante() === 'champ'
              ? 'field flex items-center justify-between gap-3 text-left disabled:opacity-60 ' + (ouvert() ? '!border-aqua-400 !bg-white !shadow-[0_0_0_4px_rgb(59_111_230/0.16)]' : '')
              : 'mt-0.5 flex w-full items-center justify-between gap-2 text-left text-[15px] font-semibold text-ink-900 outline-none after:absolute after:inset-0 after:rounded-[inherit] focus-visible:after:ring-2 focus-visible:after:ring-aqua-400/60'">
      <span class="truncate" [class.text-ink-300]="!valeur()" [class.font-normal]="!valeur() && variante() === 'champ'">{{ affiche() }}</span>
      <mv-icon name="calendar" [size]="16" class="shrink-0 text-ink-400 transition-colors duration-200" [class.text-aqua-500]="ouvert()" />
    </button>

    <div #panneau popover="manual" role="dialog" [attr.aria-label]="titreVue()" [class]="classesPanneau" (keydown)="clavierPanneau($event)">
      <!-- en-tête : flèches + année (vue mois) ou mois et année (vue jours) -->
      <div class="flex items-center justify-between gap-1 px-1.5 pb-2 pt-1">
        <button type="button" (click)="precedent()" [disabled]="!precedentPossible()" [attr.aria-label]="vue() === 'mois' ? 'Année précédente' : 'Mois précédent'"
                class="grid h-8 w-8 place-items-center rounded-full text-ink-500 transition hover:bg-ink-50 hover:text-ink-900 disabled:pointer-events-none disabled:opacity-25">
          <mv-icon name="chevron-left" [size]="16" />
        </button>
        @if (vue() === 'mois') {
          <p class="font-display text-xl text-ink-900" aria-live="polite">{{ annee() }}</p>
        } @else {
          <button type="button" (click)="vue.set('mois'); focaliser()" title="Revenir aux mois"
                  class="rounded-full px-3 py-1 font-display text-xl text-ink-900 transition hover:bg-ink-50" aria-live="polite">
            {{ titreVue() }}
          </button>
        }
        <button type="button" (click)="suivant()" [disabled]="!suivantPossible()" [attr.aria-label]="vue() === 'mois' ? 'Année suivante' : 'Mois suivant'"
                class="grid h-8 w-8 place-items-center rounded-full text-ink-500 transition hover:bg-ink-50 hover:text-ink-900 disabled:pointer-events-none disabled:opacity-25">
          <mv-icon name="chevron-right" [size]="16" />
        </button>
      </div>

      @if (vue() === 'mois') {
        <div class="vue-calendrier grid grid-cols-4 gap-1 px-0.5" role="grid">
          @for (m of mois; track $index; let i = $index) {
            @let k = moisDe(i);
            <button type="button" role="gridcell" [attr.data-cellule]="i" [tabindex]="i === focusMois() ? 0 : -1"
                    [disabled]="moisInterdit(k)" [attr.aria-selected]="k === moisChoisi()" [attr.aria-label]="moisLongs[i] + ' ' + annee()"
                    (click)="cliquerMois(i)" (focus)="focusMois.set(i)"
                    class="relative h-10 rounded-xl text-[13px] font-semibold capitalize outline-none transition-all duration-200 focus-visible:ring-2 focus-visible:ring-aqua-400/70 disabled:cursor-not-allowed disabled:text-ink-200 disabled:hover:bg-transparent"
                    [class]="k === moisChoisi() ? accent.choisi : (k === aujourdhui.mois ? 'text-ink-900 ring-1 ring-inset ' + accent.anneau + ' hover:bg-ink-50' : 'text-ink-600 hover:bg-ink-50 hover:text-ink-900')">
              {{ m }}
              @if (k === aujourdhui.mois && k !== moisChoisi()) { <span class="absolute bottom-1.5 left-1/2 h-1 w-1 -translate-x-1/2 rounded-full bg-current opacity-60"></span> }
            </button>
          }
        </div>
      } @else {
        <div class="vue-calendrier px-0.5">
          <!-- choisir le mois entier (toutes ses dates) plutôt qu'un seul jour -->
          @let moisEntier = cleMois(annee(), moisVue());
          <button type="button" (click)="toutLeMois()"
                  class="mb-2 flex w-full items-center justify-center gap-2 rounded-xl px-3 py-2 text-xs font-bold transition-all duration-200"
                  [class]="valeur() === moisEntier ? accent.choisi : 'bg-ink-50 text-ink-700 hover:bg-ink-100'">
            <mv-icon name="calendar" [size]="14" /> Tout le mois de {{ moisLongs[moisVue()] }}
          </button>
          <div class="grid grid-cols-7 pb-1" aria-hidden="true">
            @for (j of joursSemaine; track j) { <span class="text-center text-[10px] font-bold uppercase tracking-wider text-ink-300">{{ j.charAt(0) }}</span> }
          </div>
          <div class="grid grid-cols-7 gap-0.5" role="grid">
            @for (c of cases(); track $index) {
              @if (c.jour) {
                <button type="button" role="gridcell" [attr.data-cellule]="c.jour" [tabindex]="c.jour === focusJour() ? 0 : -1"
                        [disabled]="jourInterdit(c.cle)" [attr.aria-selected]="c.cle === valeur()" [attr.aria-label]="c.jour + ' ' + moisLongs[moisVue()] + ' ' + annee()"
                        (click)="choisirJour(c.cle)" (focus)="focusJour.set(c.jour)"
                        class="relative mx-auto grid h-9 w-9 place-items-center rounded-full text-[13px] font-semibold outline-none transition-all duration-200 focus-visible:ring-2 focus-visible:ring-aqua-400/70 disabled:cursor-not-allowed disabled:text-ink-200 disabled:hover:bg-transparent"
                        [class]="c.cle === valeur() ? accent.choisi : (c.cle === aujourdhui.jour ? 'text-ink-900 ring-1 ring-inset ' + accent.anneau + ' hover:bg-ink-50' : 'text-ink-600 hover:bg-ink-50 hover:text-ink-900')">
                  {{ c.jour }}
                </button>
              } @else { <span></span> }
            }
          </div>
        </div>
      }

      <div class="mt-2 flex items-center justify-between gap-2 border-t border-ink-100 px-1.5 pt-2">
        @if (effacable()) {
          <button type="button" (click)="effacer()" class="rounded-lg px-2 py-1.5 text-xs font-semibold text-ink-400 transition hover:bg-ink-50 hover:text-ink-700">{{ libelleVide() }}</button>
        } @else { <span></span> }
        @if (avecJour()) {
          <button type="button" (click)="aujourdHui()" [disabled]="jourInterdit(aujourdhui.jour)" class="rounded-lg px-2 py-1.5 text-xs font-bold transition hover:bg-ink-50 disabled:opacity-40" [class]="accent.texte">Aujourd'hui</button>
        } @else {
          <button type="button" (click)="ceMois()" [disabled]="moisInterdit(aujourdhui.mois)" class="rounded-lg px-2 py-1.5 text-xs font-bold transition hover:bg-ink-50 disabled:opacity-40" [class]="accent.texte">Ce mois-ci</button>
        }
      </div>
    </div>
  `
})
export class ChoixMois implements ControlValueAccessor {
  /** « AAAA-MM » (un mois), « AAAA-MM-JJ » (un jour, avec [avecJour]) ou « » (rien de choisi) */
  readonly valeur = model('');
  /** premier mois / jour permis */
  readonly min = input<string | null>(null);
  /** dernier mois / jour permis (ex. aujourd'hui : les dates pas encore arrivées sont bloquées) */
  readonly max = input<string | null>(null);
  /** permet de choisir un jour précis dans le mois */
  readonly avecJour = input(false);
  readonly variante = input<'nu' | 'champ'>('champ');
  readonly couleur = input<Accent>('aqua');
  /** affiche un bouton pour vider le choix (ex. « Tous les mois » dans un filtre) */
  readonly effacable = input(false);
  readonly libelleVide = input('Tous les mois');
  readonly etiquette = input('');
  readonly ancre = input<HTMLElement | null>(null);

  protected readonly id = `mv-mois-${++compteur}`;
  protected readonly mois = MOIS_COURTS;
  protected readonly moisLongs = MOIS_LONGS;
  protected readonly joursSemaine = JOURS_SEMAINE;
  protected readonly aujourdhui = maintenant();
  protected readonly classesPanneau = CLASSES_PANNEAU;
  protected readonly ouvert = signal(false);
  protected readonly desactive = signal(false);
  protected readonly vue = signal<'mois' | 'jours'>('mois');
  protected readonly annee = signal(new Date().getFullYear());
  /** mois affiché dans la vue « jours » (0 à 11) */
  protected readonly moisVue = signal(new Date().getMonth());
  protected readonly focusMois = signal(new Date().getMonth());
  protected readonly focusJour = signal(new Date().getDate());

  /** le mois de la valeur (« 2026-07 » pour « 2026-07 » comme pour « 2026-07-14 ») */
  protected readonly moisChoisi = computed(() => this.valeur().slice(0, 7));

  protected readonly affiche = computed(() => {
    const v = this.valeur();
    if (!v) return this.libelleVide();
    const [a, m, j] = v.split('-').map(Number);
    const nom = MOIS_LONGS[m - 1] ?? '';
    return j ? `${j} ${nom} ${a}` : `${majuscule(nom)} ${a}`;
  });

  protected readonly titreVue = computed(() =>
    this.vue() === 'mois' ? `Choisir un mois, ${this.annee()}` : `${majuscule(MOIS_LONGS[this.moisVue()])} ${this.annee()}`);

  /** cases du calendrier : des cases vides pour commencer un lundi, puis les jours du mois */
  protected readonly cases = computed(() => {
    const a = this.annee(), m = this.moisVue();
    const decalage = (new Date(a, m, 1).getDay() + 6) % 7;
    const nbJours = new Date(a, m + 1, 0).getDate();
    return [
      ...Array.from({ length: decalage }, () => ({ jour: 0, cle: '' })),
      ...Array.from({ length: nbJours }, (_, i) => ({ jour: i + 1, cle: cleJour(a, m, i + 1) }))
    ];
  });

  protected readonly precedentPossible = computed(() => {
    const min = this.min()?.slice(0, 7);
    if (!min) return true;
    return this.vue() === 'mois' ? this.annee() > Number(min.slice(0, 4)) : cleMois(this.annee(), this.moisVue()) > min;
  });
  protected readonly suivantPossible = computed(() => {
    const max = this.max()?.slice(0, 7);
    if (!max) return true;
    return this.vue() === 'mois' ? this.annee() < Number(max.slice(0, 4)) : cleMois(this.annee(), this.moisVue()) < max;
  });

  private readonly declencheur = viewChild.required<ElementRef<HTMLButtonElement>>('declencheur');
  private readonly panneau = viewChild.required<ElementRef<HTMLElement>>('panneau');
  private onChange: (v: string) => void = () => {};
  private onTouched: () => void = () => {};

  constructor() { suivreDefilement(() => this.replacer()); }

  protected get accent() { return ACCENTS[this.couleur()]; }
  protected moisDe(i: number) { return cleMois(this.annee(), i); }
  protected readonly cleMois = cleMois;

  /** un mois est bloqué s'il est avant le mois de [min] ou après le mois de [max] */
  protected moisInterdit(k: string) {
    const min = this.min()?.slice(0, 7), max = this.max()?.slice(0, 7);
    return (!!min && k < min) || (!!max && k > max);
  }
  /** un jour est bloqué s'il est avant [min] ou après [max] (un « AAAA-MM » vaut pour le mois entier) */
  protected jourInterdit(k: string) {
    const min = this.min(), max = this.max();
    if (min && (min.length === 7 ? k.slice(0, 7) < min : k < min)) return true;
    if (max && (max.length === 7 ? k.slice(0, 7) > max : k > max)) return true;
    return false;
  }

  protected basculer() { this.ouvert() ? this.fermer() : this.ouvrir(); }

  ouvrir() {
    if (this.desactive() || this.ouvert()) return;
    // on ouvre sur la valeur choisie, sinon sur aujourd'hui (ramené entre min et max)
    let depart = this.valeur() || this.aujourdhui.jour;
    if (this.min() && depart < this.min()!) depart = this.min()!;
    if (this.max() && depart.slice(0, this.max()!.length) > this.max()!) depart = this.max()!;
    const [a, m, j] = depart.split('-').map(Number);
    this.annee.set(a);
    this.moisVue.set(m - 1);
    this.focusMois.set(m - 1);
    this.focusJour.set(j || 1);
    this.vue.set(this.avecJour() && this.valeur().length === 10 ? 'jours' : 'mois');
    this.ouvert.set(true);
    montrerPanneau(this.panneau().nativeElement);
    this.replacer();
    this.focaliser();
  }

  fermer(rendreFocus = false) {
    if (!this.ouvert()) return;
    this.ouvert.set(false);
    cacherPanneau(this.panneau().nativeElement);
    if (rendreFocus) this.declencheur().nativeElement.focus();
    this.onTouched();
  }

  protected cliquerMois(i: number) {
    const k = cleMois(this.annee(), i);
    if (this.moisInterdit(k)) return;
    if (!this.avecJour()) { this.mettre(k); this.fermer(true); return; }
    // avec les jours : on ouvre le calendrier de ce mois
    this.moisVue.set(i);
    this.focusJour.set(this.premierJourPermis());
    this.vue.set('jours');
    this.focaliser();
  }

  protected choisirJour(k: string) {
    if (this.jourInterdit(k)) return;
    this.mettre(k);
    this.fermer(true);
  }

  protected toutLeMois() { this.mettre(cleMois(this.annee(), this.moisVue())); this.fermer(true); }
  protected ceMois() { this.mettre(this.aujourdhui.mois); this.fermer(true); }
  protected aujourdHui() { this.mettre(this.aujourdhui.jour); this.fermer(true); }
  protected effacer() { this.mettre(''); this.fermer(true); }

  protected precedent() {
    if (!this.precedentPossible()) return;
    if (this.vue() === 'mois') { this.annee.update(a => a - 1); return; }
    if (this.moisVue() === 0) { this.moisVue.set(11); this.annee.update(a => a - 1); } else this.moisVue.update(m => m - 1);
    this.focusJour.set(this.premierJourPermis());
    requestAnimationFrame(() => this.replacer());   // 5 ou 6 semaines : la hauteur change
  }

  protected suivant() {
    if (!this.suivantPossible()) return;
    if (this.vue() === 'mois') { this.annee.update(a => a + 1); return; }
    if (this.moisVue() === 11) { this.moisVue.set(0); this.annee.update(a => a + 1); } else this.moisVue.update(m => m + 1);
    this.focusJour.set(this.premierJourPermis());
    requestAnimationFrame(() => this.replacer());
  }

  protected clavierBouton(e: KeyboardEvent) {
    if (!this.ouvert() && ['ArrowDown', 'ArrowUp'].includes(e.key)) { e.preventDefault(); this.ouvrir(); }
  }

  protected clavierPanneau(e: KeyboardEvent) {
    const enJours = this.vue() === 'jours';
    const pasVertical = enJours ? 7 : 4;
    switch (e.key) {
      case 'ArrowRight': e.preventDefault(); this.deplacer(1); break;
      case 'ArrowLeft': e.preventDefault(); this.deplacer(-1); break;
      case 'ArrowDown': e.preventDefault(); this.deplacer(pasVertical); break;
      case 'ArrowUp': e.preventDefault(); this.deplacer(-pasVertical); break;
      case 'PageDown': e.preventDefault(); this.suivant(); this.focaliser(); break;
      case 'PageUp': e.preventDefault(); this.precedent(); this.focaliser(); break;
      case 'Escape':
        e.preventDefault();
        if (enJours) { this.vue.set('mois'); this.focaliser(); } else this.fermer(true);
        break;
      case 'Tab': this.fermer(); break;
    }
  }

  /** déplace le focus clavier dans la grille, en passant au mois / à l'année d'à côté si besoin */
  private deplacer(pas: number) {
    if (this.vue() === 'mois') {
      let i = this.focusMois() + pas;
      if (i < 0) { if (!this.precedentPossible()) return; this.annee.update(a => a - 1); i += 12; }
      if (i > 11) { if (!this.suivantPossible()) return; this.annee.update(a => a + 1); i -= 12; }
      this.focusMois.set(i);
    } else {
      const d = new Date(this.annee(), this.moisVue(), this.focusJour() + pas);
      const k = cleJour(d.getFullYear(), d.getMonth(), d.getDate());
      if (this.jourInterdit(k)) return;
      this.annee.set(d.getFullYear());
      this.moisVue.set(d.getMonth());
      this.focusJour.set(d.getDate());
    }
    this.focaliser();
  }

  /** le jour qui reçoit le focus en arrivant sur un mois : le 1er, ou le premier jour permis */
  private premierJourPermis() {
    const n = new Date(this.annee(), this.moisVue() + 1, 0).getDate();
    for (let j = 1; j <= n; j++) if (!this.jourInterdit(cleJour(this.annee(), this.moisVue(), j))) return j;
    return 1;
  }

  protected clicDehors(e: PointerEvent) {
    if (!this.ouvert()) return;
    const cible = e.target as Node;
    if (!this.declencheur().nativeElement.contains(cible) && !this.panneau().nativeElement.contains(cible)) this.fermer();
  }

  protected replacer() {
    if (!this.ouvert()) return;
    placerPanneau(this.ancre() ?? this.declencheur().nativeElement, this.panneau().nativeElement, 288);
  }

  protected toucher() { if (!this.ouvert()) this.onTouched(); }

  private mettre(k: string) { this.valeur.set(k); this.onChange(k); }

  /** après le rendu de la grille : replace le panneau (sa hauteur a pu changer) et donne le focus à la case active */
  protected focaliser() {
    requestAnimationFrame(() => {
      this.replacer();
      const n = this.vue() === 'mois' ? this.focusMois() : this.focusJour();
      this.panneau().nativeElement.querySelector<HTMLButtonElement>(`[data-cellule="${n}"]`)?.focus();
    });
  }

  // --- formulaires réactifs ---
  writeValue(v: string | null) { this.valeur.set(v ?? ''); }
  registerOnChange(fn: (v: string) => void) { this.onChange = fn; }
  registerOnTouched(fn: () => void) { this.onTouched = fn; }
  setDisabledState(d: boolean) { this.desactive.set(d); }
}
