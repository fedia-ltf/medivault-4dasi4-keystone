import { ChangeDetectionStrategy, Component, Signal, computed, effect, input, output, signal, untracked } from '@angular/core';
import { Icon } from '../../../shared/icon';

// Pagination commune des tableaux et listes de mes pages.
//
//   protected pVentes = paginer(this.ventesFiltrees, 10);
//   @for (v of pVentes.items(); …)
//   <mv-pagination [page]="pVentes.page()" [pages]="pVentes.pages()" [total]="pVentes.total()" [taille]="pVentes.taille" (pageChange)="pVentes.page.set($event)" />
//
// La page revient à 1 quand la liste change (nouveau filtre) et ne dépasse jamais la dernière page.

export interface Pagine<T> {
  page: ReturnType<typeof signal<number>>;
  readonly taille: number;
  pages: Signal<number>;
  total: Signal<number>;
  items: Signal<T[]>;
}

export function paginer<T>(liste: Signal<T[]>, taille = 10): Pagine<T> {
  const page = signal(1);
  const total = computed(() => liste().length);
  const pages = computed(() => Math.max(1, Math.ceil(total() / taille)));
  // nouveau filtre (la liste change de longueur ou de contenu) : retour à la première page
  let precedente: T[] | null = null;
  effect(() => {
    const l = liste();
    untracked(() => { if (precedente && precedente !== l) page.set(1); precedente = l; });
  });
  const items = computed(() => {
    const p = Math.min(page(), pages());
    return liste().slice((p - 1) * taille, p * taille);
  });
  return { page, taille, pages, total, items };
}

@Component({
  selector: 'mv-pagination',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon],
  template: `
    @if (pages() > 1) {
      <nav class="flex flex-wrap items-center justify-between gap-3 px-5 py-3.5" aria-label="Pagination">
        <p class="text-xs text-ink-400">{{ debut() }}–{{ fin() }} sur <b class="text-ink-700">{{ total() }}</b></p>
        <div class="flex items-center gap-1">
          <button type="button" (click)="aller(page() - 1)" [disabled]="page() <= 1" aria-label="Page précédente"
                  class="grid h-8 w-8 place-items-center rounded-lg text-ink-500 transition hover:bg-aqua-50 hover:text-aqua-700 disabled:pointer-events-none disabled:opacity-30">
            <mv-icon name="chevron-left" [size]="16" />
          </button>
          @for (n of numeros(); track $index) {
            @if (n === 0) { <span class="px-1 text-xs text-ink-300">…</span> }
            @else {
              <button type="button" (click)="aller(n)" [attr.aria-current]="n === page() ? 'page' : null"
                      class="h-8 min-w-8 rounded-lg px-2 font-mono text-xs font-semibold transition {{ n === page() ? 'bg-[linear-gradient(120deg,#12306b,#2957cc_60%,#4f86f7)] text-white shadow' : 'text-ink-500 hover:bg-aqua-50 hover:text-aqua-700' }}">{{ n }}</button>
            }
          }
          <button type="button" (click)="aller(page() + 1)" [disabled]="page() >= pages()" aria-label="Page suivante"
                  class="grid h-8 w-8 place-items-center rounded-lg text-ink-500 transition hover:bg-aqua-50 hover:text-aqua-700 disabled:pointer-events-none disabled:opacity-30">
            <mv-icon name="chevron-right" [size]="16" />
          </button>
        </div>
      </nav>
    }
  `
})
export class Pagination {
  page = input.required<number>();
  pages = input.required<number>();
  total = input.required<number>();
  taille = input(10);
  pageChange = output<number>();

  protected debut = computed(() => (Math.min(this.page(), this.pages()) - 1) * this.taille() + 1);
  protected fin = computed(() => Math.min(this.total(), Math.min(this.page(), this.pages()) * this.taille()));
  /** 1 … 4 5 6 … 12 (0 = points de suspension) */
  protected numeros = computed(() => {
    const n = this.pages(), p = Math.min(this.page(), n);
    if (n <= 7) return Array.from({ length: n }, (_, i) => i + 1);
    const milieu = [p - 1, p, p + 1].filter(x => x > 1 && x < n);
    return [1, ...(milieu[0] > 2 ? [0] : []), ...milieu, ...(milieu[milieu.length - 1] < n - 1 ? [0] : []), n];
  });
  protected aller(n: number) { if (n >= 1 && n <= this.pages()) this.pageChange.emit(n); }
}
