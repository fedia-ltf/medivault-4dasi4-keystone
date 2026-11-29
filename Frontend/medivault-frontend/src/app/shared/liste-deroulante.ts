import {
  ChangeDetectionStrategy, Component, ElementRef, computed, forwardRef, input, model, signal, viewChild
} from '@angular/core';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';
import { Icon } from './icon';
import { ACCENTS, Accent, CLASSES_PANNEAU, cacherPanneau, montrerPanneau, placerPanneau, suivreDefilement } from './menu-flottant';

export interface OptionListe<T = unknown> {
  valeur: T;
  libelle: string;
  /** petit texte à droite (ex. « reste 12 ») */
  detail?: string;
}

let compteur = 0;

// Liste déroulante aux couleurs de MediVault (remplace le <select> gris du navigateur).
// - avec [(valeur)] dans un template, ou formControlName dans un formulaire réactif ;
// - clavier : flèches, Début/Fin, Entrée/Espace, Échap, et une lettre pour sauter à une option ;
// - variante « nu » : le texte seul, posé dans une carte (toute la carte devient cliquable) ;
//   variante « champ » : le même aspect qu'un champ de formulaire (.field).
@Component({
  selector: 'mv-liste-deroulante',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon],
  providers: [{ provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => ListeDeroulante), multi: true }],
  host: {
    class: 'block',
    '(document:pointerdown)': 'clicDehors($event)',
    '(window:resize)': 'replacer()'
  },
  template: `
    <button #declencheur type="button" role="combobox" [id]="id + '-bouton'"
            [attr.aria-expanded]="ouvert()" [attr.aria-controls]="id + '-liste'" aria-haspopup="listbox"
            [attr.aria-activedescendant]="ouvert() && actif() >= 0 ? id + '-' + actif() : null"
            [attr.aria-label]="etiquette() || null" [disabled]="desactive()"
            (click)="basculer()" (keydown)="clavier($event)" (blur)="toucher()"
            [class]="variante() === 'champ'
              ? 'field flex items-center justify-between gap-3 text-left disabled:opacity-60 ' + (ouvert() ? '!border-aqua-400 !bg-white !shadow-[0_0_0_4px_rgb(59_111_230/0.16)]' : '')
              : 'mt-0.5 flex w-full items-center justify-between gap-2 text-left text-[15px] font-semibold text-ink-900 outline-none after:absolute after:inset-0 after:rounded-[inherit] focus-visible:after:ring-2 focus-visible:after:ring-aqua-400/60'">
      <span class="truncate" [class.text-ink-300]="!choisie() && variante() === 'champ'" [class.font-normal]="!choisie() && variante() === 'champ'">
        {{ choisie()?.libelle ?? placeholder() }}
      </span>
      <mv-icon name="chevron-down" [size]="16"
               class="shrink-0 text-ink-400 transition-transform duration-300 ease-out-expo" [class.rotate-180]="ouvert()" />
    </button>

    <div #panneau popover="manual" [class]="classesPanneau">
      <ul role="listbox" [id]="id + '-liste'" [attr.aria-labelledby]="id + '-bouton'" class="max-h-72 overflow-y-auto overscroll-contain">
        @for (o of options(); track $index; let i = $index) {
          <li role="option" [id]="id + '-' + i" [attr.aria-selected]="o.valeur === valeur()"
              (pointerdown)="$event.preventDefault()" (click)="choisir(i)" (pointermove)="actif.set(i)"
              class="flex cursor-pointer items-center gap-3 rounded-xl px-3 py-2.5 text-[14px] transition-colors duration-150"
              [class]="i === actif() ? accent.actif : 'text-ink-700'">
            <span class="grid h-5 w-5 shrink-0 place-items-center rounded-full transition-all duration-200"
                  [class]="o.valeur === valeur() ? accent.choisi + ' scale-100' : 'scale-75 opacity-0'">
              <mv-icon name="check" [size]="11" [stroke]="3" />
            </span>
            <span class="min-w-0 flex-1 truncate" [class.font-semibold]="o.valeur === valeur()">{{ o.libelle }}</span>
            @if (o.detail) { <span class="shrink-0 text-xs font-medium text-ink-400">{{ o.detail }}</span> }
          </li>
        } @empty {
          <li class="px-3 py-4 text-center text-sm text-ink-400">Aucun choix disponible</li>
        }
      </ul>
    </div>
  `
})
export class ListeDeroulante<T = unknown> implements ControlValueAccessor {
  readonly options = input<OptionListe<T>[]>([]);
  readonly valeur = model<T | null>(null);
  readonly placeholder = input('Choisir…');
  readonly variante = input<'nu' | 'champ'>('champ');
  readonly couleur = input<Accent>('aqua');
  /** nom lu par les lecteurs d'écran quand il n'y a pas de <label> autour */
  readonly etiquette = input('');
  /** élément sous lequel ouvrir le panneau (par défaut : le bouton lui-même) */
  readonly ancre = input<HTMLElement | null>(null);

  protected readonly id = `mv-liste-${++compteur}`;
  protected readonly ouvert = signal(false);
  protected readonly actif = signal(-1);
  protected readonly desactive = signal(false);
  protected readonly choisie = computed(() => this.options().find(o => o.valeur === this.valeur()));
  protected readonly classesPanneau = CLASSES_PANNEAU;

  private readonly declencheur = viewChild.required<ElementRef<HTMLButtonElement>>('declencheur');
  private readonly panneau = viewChild.required<ElementRef<HTMLElement>>('panneau');
  private onChange: (v: T | null) => void = () => {};
  private onTouched: () => void = () => {};

  constructor() { suivreDefilement(() => this.replacer()); }

  protected get accent() { return ACCENTS[this.couleur()]; }

  protected basculer() { this.ouvert() ? this.fermer() : this.ouvrir(); }

  ouvrir() {
    if (this.desactive() || this.ouvert()) return;
    const i = this.options().findIndex(o => o.valeur === this.valeur());
    this.actif.set(i >= 0 ? i : 0);
    this.ouvert.set(true);
    const p = this.panneau().nativeElement;
    montrerPanneau(p);
    this.replacer();
    requestAnimationFrame(() => p.querySelector(`#${this.id}-${this.actif()}`)?.scrollIntoView({ block: 'nearest' }));
  }

  fermer(rendreFocus = false) {
    if (!this.ouvert()) return;
    this.ouvert.set(false);
    cacherPanneau(this.panneau().nativeElement);
    if (rendreFocus) this.declencheur().nativeElement.focus();
    this.onTouched();
  }

  protected choisir(i: number) {
    const o = this.options()[i];
    if (!o) return;
    this.valeur.set(o.valeur);
    this.onChange(o.valeur);
    this.fermer(true);
  }

  protected clavier(e: KeyboardEvent) {
    const n = this.options().length;
    if (!this.ouvert()) {
      if (['ArrowDown', 'ArrowUp', 'Enter', ' '].includes(e.key)) { e.preventDefault(); this.ouvrir(); }
      return;
    }
    const aller = (i: number) => {
      this.actif.set((i + n) % n);
      this.panneau().nativeElement.querySelector(`#${this.id}-${this.actif()}`)?.scrollIntoView({ block: 'nearest' });
    };
    switch (e.key) {
      case 'ArrowDown': e.preventDefault(); aller(this.actif() + 1); break;
      case 'ArrowUp': e.preventDefault(); aller(this.actif() - 1); break;
      case 'Home': e.preventDefault(); aller(0); break;
      case 'End': e.preventDefault(); aller(n - 1); break;
      case 'Enter': case ' ': e.preventDefault(); this.choisir(this.actif()); break;
      case 'Escape': e.preventDefault(); this.fermer(true); break;
      case 'Tab': this.fermer(); break;
      default:
        if (e.key.length === 1) {
          // une lettre : la prochaine option qui commence par cette lettre
          const l = e.key.toLocaleLowerCase('fr');
          for (let k = 1; k <= n; k++) {
            const i = (this.actif() + k) % n;
            if (this.options()[i].libelle.toLocaleLowerCase('fr').startsWith(l)) { aller(i); break; }
          }
        }
    }
  }

  protected clicDehors(e: PointerEvent) {
    if (!this.ouvert()) return;
    const cible = e.target as Node;
    if (!this.declencheur().nativeElement.contains(cible) && !this.panneau().nativeElement.contains(cible)) this.fermer();
  }

  protected replacer() {
    if (!this.ouvert()) return;
    placerPanneau(this.ancre() ?? this.declencheur().nativeElement, this.panneau().nativeElement, 240);
  }

  protected toucher() { if (!this.ouvert()) this.onTouched(); }

  // --- formulaires réactifs ---
  writeValue(v: T | null) { this.valeur.set(v ?? null); }
  registerOnChange(fn: (v: T | null) => void) { this.onChange = fn; }
  registerOnTouched(fn: () => void) { this.onTouched = fn; }
  setDisabledState(d: boolean) { this.desactive.set(d); }
}
