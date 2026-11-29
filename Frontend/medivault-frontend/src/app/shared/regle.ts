import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { Icon } from './icon';
import { REGLES_MOT_DE_PASSE } from './validation';

// Une règle de saisie : cercle gris tant qu'elle n'est pas respectée, puis coche verte.
@Component({
  selector: 'mv-regle',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon],
  host: {
    role: 'listitem',
    class: 'flex items-center gap-2 text-xs font-medium transition-colors duration-200',
    '[class.text-emerald-600]': 'ok()',
    '[class.text-ink-400]': '!ok()'
  },
  template: `
    <span class="grid h-4 w-4 shrink-0 place-items-center rounded-full transition-all duration-200"
          [class]="ok() ? 'bg-emerald-500 text-white scale-110' : 'ring-1 ring-inset ring-ink-300'">
      @if (ok()) { <mv-icon name="check" [size]="10" [stroke]="3.5" /> }
    </span>
    <span>{{ texte() }}</span>
    <span class="sr-only">{{ ok() ? '(respecté)' : '(pas encore respecté)' }}</span>
  `
})
export class Regle {
  readonly ok = input(false);
  readonly texte = input('');
}

// Les critères d'un mot de passe, vérifiés pendant la saisie (et l'égalité avec la confirmation si on la donne)
@Component({
  selector: 'mv-criteres-mot-de-passe',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Regle],
  template: `
    <div role="list" aria-live="polite" class="mt-2.5 grid gap-1.5 rounded-xl bg-ink-50/70 p-3 sm:grid-cols-2">
      @for (r of regles; track r.texte) { <mv-regle [ok]="r.ok(valeur())" [texte]="r.texte" /> }
      @if (confirmation() !== null) {
        <mv-regle [ok]="!!valeur() && valeur() === confirmation()" texte="Les deux mots de passe sont identiques" />
      }
    </div>
  `
})
export class CriteresMotDePasse {
  readonly valeur = input('');
  /** null : pas de champ de confirmation sur ce formulaire */
  readonly confirmation = input<string | null>(null);
  protected readonly regles = REGLES_MOT_DE_PASSE;
}
