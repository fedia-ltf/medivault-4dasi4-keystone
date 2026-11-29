import { DestroyRef, inject } from '@angular/core';

// Outils communs à la liste déroulante et au choix du mois.
// Le panneau est affiché avec l'API « popover » du navigateur : il passe au-dessus de tout
// (cartes avec overflow-hidden, panneau latéral qui défile...) sans être coupé.

/** Couleur d'accent du menu (reprend la couleur de la carte qui le contient) */
export type Accent = 'aqua' | 'teal' | 'sky';

export const ACCENTS: Record<Accent, { actif: string; choisi: string; anneau: string; texte: string }> = {
  aqua: {
    actif: 'bg-aqua-50 text-aqua-700',
    choisi: 'bg-[linear-gradient(135deg,#5b8df5,#2957cc)] text-white shadow-[0_8px_18px_-8px_rgba(41,87,204,.8)]',
    anneau: 'ring-aqua-300',
    texte: 'text-aqua-600'
  },
  teal: {
    actif: 'bg-teal-50 text-teal-700',
    choisi: 'bg-[linear-gradient(135deg,#2dd4bf,#0d9488)] text-white shadow-[0_8px_18px_-8px_rgba(13,148,136,.8)]',
    anneau: 'ring-teal-300',
    texte: 'text-teal-600'
  },
  sky: {
    actif: 'bg-sky-50 text-sky-700',
    choisi: 'bg-[linear-gradient(135deg,#7dd3fc,#0ea5e9)] text-white shadow-[0_8px_18px_-8px_rgba(14,165,233,.8)]',
    anneau: 'ring-sky-300',
    texte: 'text-sky-600'
  }
};

/** Classes du panneau flottant (fond blanc légèrement transparent, ombre douce, coins arrondis) */
export const CLASSES_PANNEAU =
  'menu-flottant m-0 rounded-2xl border border-white/70 bg-white/95 p-1.5 text-ink-900 ' +
  'shadow-[0_1px_2px_rgba(10,26,42,.05),0_24px_60px_-18px_rgba(18,48,107,.38)] ring-1 ring-ink-100/80 backdrop-blur-xl';

/** Place le panneau sous l'élément de référence, ou au-dessus s'il n'y a pas la place en bas */
export function placerPanneau(reference: HTMLElement, panneau: HTMLElement, largeurMin = 0) {
  const r = reference.getBoundingClientRect();
  const largeur = Math.min(Math.max(r.width, largeurMin), window.innerWidth - 16);
  const hauteur = panneau.offsetHeight;
  const placeEnBas = window.innerHeight - r.bottom;
  const enHaut = placeEnBas < hauteur + 16 && r.top > placeEnBas;
  const gauche = Math.max(8, Math.min(r.left, window.innerWidth - largeur - 8));
  panneau.style.width = `${largeur}px`;
  panneau.style.left = `${gauche}px`;
  const haut = enHaut ? r.top - hauteur - 8 : r.bottom + 8;
  // pas assez de place ni en haut ni en bas : on remonte juste assez pour rester dans l'écran
  panneau.style.top = `${Math.max(8, Math.min(haut, window.innerHeight - hauteur - 8))}px`;
  panneau.dataset['cote'] = enHaut ? 'haut' : 'bas';
}

/** Ouvre le panneau (popover) puis lance l'animation d'entrée */
export function montrerPanneau(panneau: HTMLElement) {
  if (!panneau.matches(':popover-open')) panneau.showPopover();
  requestAnimationFrame(() => panneau.classList.add('ouvert'));
}

/** Animation de sortie, puis fermeture du popover */
export function cacherPanneau(panneau: HTMLElement) {
  panneau.classList.remove('ouvert');
  setTimeout(() => {
    if (!panneau.classList.contains('ouvert') && panneau.matches(':popover-open')) panneau.hidePopover();
  }, 160);
}

/** Suit le défilement de la page ET des zones qui défilent (panneau latéral) pour garder le menu collé à son bouton */
export function suivreDefilement(replacer: () => void) {
  const f = () => replacer();
  window.addEventListener('scroll', f, { capture: true, passive: true });
  inject(DestroyRef).onDestroy(() => window.removeEventListener('scroll', f, { capture: true }));
}
