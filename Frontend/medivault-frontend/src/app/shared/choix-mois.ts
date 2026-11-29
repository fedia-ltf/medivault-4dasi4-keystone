import { ChangeDetectionStrategy, Component, ElementRef, computed, forwardRef, input, model, signal, viewChild } from '@angular/core';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';
import { Icon } from './icon';
import { ACCENTS, Accent, CLASSES_PANNEAU, cacherPanneau, montrerPanneau, placerPanneau, suivreDefilement } from './menu-flottant';

const MOIS_COURTS = ['janv.', 'févr.', 'mars', 'avr.', 'mai', 'juin', 'juil.', 'août', 'sept.', 'oct.', 'nov.', 'déc.'];
const MOIS_LONGS = ['janvier', 'février', 'mars', 'avril', 'mai', 'juin', 'juillet', 'août', 'septembre', 'octobre', 'novembre', 'décembre'];

/** « 2026-07 » pour l'année 2026 et l'index de mois 6 */
const cle = (annee: number, mois: number) => `${annee}-${String(mois + 1).padStart(2, '0')}`;
const aujourdhui = () => { const d = new Date(); return cle(d.getFullYear(), d.getMonth()); };

let compteur = 0;

// Choix d'un mois (valeur « AAAA-MM »), aux couleurs de MediVault : remplace le calendrier gris du navigateur.
// Grille de 12 mois, flèches pour changer d'année, mois en cours entouré, mois interdits (avant « min ») grisés.
// Clavier : flèches (mois), Page précédente/suivante (année), Entrée, Échap.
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

    <div #panneau popover="manual" role="dialog" [attr.aria-label]="'Choisir un mois, ' + annee()" [class]="classesPanneau"
         (keydown)="clavierGrille($event)">
      <div class="flex items-center justify-between px-1.5 pb-2 pt-1">
        <button type="button" (click)="changerAnnee(-1)" [disabled]="!anneePrecedentePossible()" aria-label="Année précédente"
                class="grid h-8 w-8 place-items-center rounded-full text-ink-500 transition hover:bg-ink-50 hover:text-ink-900 disabled:pointer-events-none disabled:opacity-30">
          <mv-icon name="chevron-left" [size]="16" />
        </button>
        <p class="font-display text-xl text-ink-900" aria-live="polite">{{ annee() }}</p>
        <button type="button" (click)="changerAnnee(1)" aria-label="Année suivante"
                class="grid h-8 w-8 place-items-center rounded-full text-ink-500 transition hover:bg-ink-50 hover:text-ink-900">
          <mv-icon name="chevron-right" [size]="16" />
        </button>
      </div>

      <div class="grid grid-cols-4 gap-1 px-0.5" role="grid">
        @for (m of mois; track $index; let i = $index) {
          @let k = cleDe(i);
          <button type="button" role="gridcell" [attr.data-mois]="i" [tabindex]="i === focus() ? 0 : -1"
                  [disabled]="interdit(k)" [attr.aria-selected]="k === valeur()" [attr.aria-label]="moisLongs[i] + ' ' + annee()"
                  (click)="choisir(i)" (focus)="focus.set(i)"
                  class="relative h-10 rounded-xl text-[13px] font-semibold capitalize outline-none transition-all duration-200 focus-visible:ring-2 focus-visible:ring-aqua-400/70 disabled:cursor-not-allowed disabled:text-ink-200"
                  [class]="k === valeur() ? accent.choisi : (k === courant ? 'text-ink-900 ring-1 ring-inset ' + accent.anneau + ' hover:bg-ink-50' : 'text-ink-600 hover:bg-ink-50 hover:text-ink-900')">
            {{ m }}
            @if (k === courant && k !== valeur()) { <span class="absolute bottom-1.5 left-1/2 h-1 w-1 -translate-x-1/2 rounded-full bg-current opacity-60"></span> }
          </button>
        }
      </div>

      <div class="mt-2 flex items-center justify-between border-t border-ink-100 px-1.5 pt-2">
        @if (effacable()) {
          <button type="button" (click)="effacer()" class="rounded-lg px-2 py-1.5 text-xs font-semibold text-ink-400 transition hover:bg-ink-50 hover:text-ink-700">{{ libelleVide() }}</button>
        } @else { <span></span> }
        <button type="button" (click)="ceMois()" [disabled]="interdit(courant)" class="rounded-lg px-2 py-1.5 text-xs font-bold transition hover:bg-ink-50 disabled:opacity-40" [class]="accent.texte">Ce mois-ci</button>
      </div>
    </div>
  `
})
export class ChoixMois implements ControlValueAccessor {
  /** « AAAA-MM », ou « » quand aucun mois n'est choisi */
  readonly valeur = model('');
  /** premier mois permis (« AAAA-MM ») */
  readonly min = input<string | null>(null);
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
  protected readonly courant = aujourdhui();
  protected readonly classesPanneau = CLASSES_PANNEAU;
  protected readonly ouvert = signal(false);
  protected readonly desactive = signal(false);
  protected readonly annee = signal(new Date().getFullYear());
  /** mois qui a le focus dans la grille (0 à 11) */
  protected readonly focus = signal(new Date().getMonth());

  protected readonly affiche = computed(() => {
    const v = this.valeur();
    if (!v) return this.libelleVide();
    const [a, m] = v.split('-').map(Number);
    const nom = MOIS_LONGS[m - 1] ?? '';
    return `${nom.charAt(0).toUpperCase()}${nom.slice(1)} ${a}`;
  });
  protected readonly anneePrecedentePossible = computed(() => !this.min() || this.annee() > Number(this.min()!.slice(0, 4)));

  private readonly declencheur = viewChild.required<ElementRef<HTMLButtonElement>>('declencheur');
  private readonly panneau = viewChild.required<ElementRef<HTMLElement>>('panneau');
  private onChange: (v: string) => void = () => {};
  private onTouched: () => void = () => {};

  constructor() { suivreDefilement(() => this.replacer()); }

  protected get accent() { return ACCENTS[this.couleur()]; }
  protected cleDe(i: number) { return cle(this.annee(), i); }
  protected interdit(k: string) { return !!this.min() && k < this.min()!; }

  protected basculer() { this.ouvert() ? this.fermer() : this.ouvrir(); }

  ouvrir() {
    if (this.desactive() || this.ouvert()) return;
    const depart = this.valeur() || (this.min() && this.courant < this.min()! ? this.min()! : this.courant);
    this.annee.set(Number(depart.slice(0, 4)));
    this.focus.set(Number(depart.slice(5, 7)) - 1);
    this.ouvert.set(true);
    montrerPanneau(this.panneau().nativeElement);
    this.replacer();
    requestAnimationFrame(() => this.focaliser());
  }

  fermer(rendreFocus = false) {
    if (!this.ouvert()) return;
    this.ouvert.set(false);
    cacherPanneau(this.panneau().nativeElement);
    if (rendreFocus) this.declencheur().nativeElement.focus();
    this.onTouched();
  }

  protected choisir(i: number) {
    const k = cle(this.annee(), i);
    if (this.interdit(k)) return;
    this.mettre(k);
    this.fermer(true);
  }

  protected ceMois() { this.annee.set(Number(this.courant.slice(0, 4))); this.mettre(this.courant); this.fermer(true); }
  protected effacer() { this.mettre(''); this.fermer(true); }

  protected changerAnnee(pas: number) {
    if (pas < 0 && !this.anneePrecedentePossible()) return;
    this.annee.update(a => a + pas);
  }

  protected clavierBouton(e: KeyboardEvent) {
    if (!this.ouvert() && ['ArrowDown', 'ArrowUp'].includes(e.key)) { e.preventDefault(); this.ouvrir(); }
  }

  protected clavierGrille(e: KeyboardEvent) {
    const deplacer = (pas: number) => {
      let i = this.focus() + pas;
      if (i < 0) { if (!this.anneePrecedentePossible()) return; this.annee.update(a => a - 1); i += 12; }
      if (i > 11) { this.annee.update(a => a + 1); i -= 12; }
      this.focus.set(i);
      this.focaliser();
    };
    switch (e.key) {
      case 'ArrowRight': e.preventDefault(); deplacer(1); break;
      case 'ArrowLeft': e.preventDefault(); deplacer(-1); break;
      case 'ArrowDown': e.preventDefault(); deplacer(4); break;
      case 'ArrowUp': e.preventDefault(); deplacer(-4); break;
      case 'PageDown': e.preventDefault(); this.changerAnnee(1); this.focaliser(); break;
      case 'PageUp': e.preventDefault(); this.changerAnnee(-1); this.focaliser(); break;
      case 'Escape': e.preventDefault(); this.fermer(true); break;
      case 'Tab': this.fermer(); break;
    }
  }

  protected clicDehors(e: PointerEvent) {
    if (!this.ouvert()) return;
    const cible = e.target as Node;
    if (!this.declencheur().nativeElement.contains(cible) && !this.panneau().nativeElement.contains(cible)) this.fermer();
  }

  protected replacer() {
    if (!this.ouvert()) return;
    placerPanneau(this.ancre() ?? this.declencheur().nativeElement, this.panneau().nativeElement, 280);
  }

  protected toucher() { if (!this.ouvert()) this.onTouched(); }

  private mettre(k: string) { this.valeur.set(k); this.onChange(k); }

  /** donne le focus au mois actif (après le rendu de la grille) */
  private focaliser() {
    requestAnimationFrame(() =>
      this.panneau().nativeElement.querySelector<HTMLButtonElement>(`[data-mois="${this.focus()}"]`)?.focus());
  }

  // --- formulaires réactifs ---
  writeValue(v: string | null) { this.valeur.set(v ?? ''); }
  registerOnChange(fn: (v: string) => void) { this.onChange = fn; }
  registerOnTouched(fn: () => void) { this.onTouched = fn; }
  setDisabledState(d: boolean) { this.desactive.set(d); }
}
