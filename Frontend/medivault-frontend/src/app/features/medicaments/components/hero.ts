import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { Icon } from '../../../shared/icon';
import { Categorie } from '../models/sensible.model';
import { SensibleService } from '../services/sensible.service';

// Bannière commune de mes pages (admin, pharmacien) : « le triptyque ».
// À gauche, le même langage que les en-têtes des autres pages (fond aurora clair, quadrillage, tuile d'icône,
// sur-titre mono, titre serif). À droite, trois arches de verre, une par famille, avec la photo de sa gélule
// (les mêmes que le catalogue patient) et ses chiffres du mois. Les gélules flottent toutes seules, en continu.
//
// L'ancienne version (gélule 3D « mv-medicaments-scene ») est gardée dans la branche locale « sauvegarde-avant-triptyque ».
// [pharmacie] : si renseigné, les chiffres des arches sont ceux de cette pharmacie seulement (page pharmacien).

interface Arche { cle: Categorie; nom: string; image: string; fond: string; couleur: string; medicaments: number; vendues: number; }

const FAMILLES: Omit<Arche, 'medicaments' | 'vendues'>[] = [
  { cle: 'STUPEFIANT', nom: 'Stupéfiants', image: 'images/familles/stupefiants.png', fond: '#c9d8ff', couleur: '#2957cc' },
  { cle: 'PSYCHOTROPE', nom: 'Psychotropes', image: 'images/familles/psychotropes.png', fond: '#c3efe6', couleur: '#12a594' },
  { cle: 'ABORTIF', nom: 'Abortifs', image: 'images/familles/abortifs.png', fond: '#cfeafb', couleur: '#38a8e8' }
];

@Component({
  selector: 'mv-hero',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon],
  template: `
    <section class="hero enter relative overflow-hidden rounded-[2rem]">
      <div class="grille"></div>
      <div class="texte">
        <div class="tuile"><mv-icon [name]="icone()" [size]="24" /></div>
        <p class="surtitre">{{ eyebrow() }}</p>
        <h2 class="titre">{{ titre() }}</h2>
        <p class="phrase">{{ phrase() }}</p>
        <div class="actions"><ng-content /></div>
      </div>
      <div class="arches">
        @for (a of arches(); track a.cle; let i = $index) {
          <div class="arche" [style.--i]="i" [style.--f]="a.fond" [style.--c]="a.couleur">
            <span class="ombre"></span>
            <div class="gel"><img [src]="a.image" [alt]="'Gélule ' + a.nom" draggable="false" /></div>
            <span class="lueur" style="left:18%;top:22%;--d:5s;--r:0s"></span>
            <span class="lueur" style="left:78%;top:40%;--d:6.5s;--r:2s"></span>
            <span class="lueur" style="left:30%;top:58%;--d:7s;--r:4s"></span>
            <div class="nom"><b>{{ a.nom }}</b><span>{{ a.medicaments }} médicament{{ a.medicaments > 1 ? 's' : '' }} · {{ a.vendues }} vendue{{ a.vendues > 1 ? 's' : '' }}</span></div>
          </div>
        }
      </div>
    </section>
  `,
  styles: `
    .hero { display: grid; grid-template-columns: minmax(0, .9fr) minmax(0, 1.2fr); align-items: center; min-height: 19rem; border: 1px solid #fff;
      background:
        radial-gradient(55% 55% at 78% 26%, rgb(91 141 245 / .30), transparent 70%),
        radial-gradient(45% 45% at 10% 88%, rgb(44 197 181 / .18), transparent 70%),
        radial-gradient(40% 40% at 96% 96%, rgb(143 180 255 / .30), transparent 70%),
        linear-gradient(180deg, #f7faff, #e8f0fb);
      box-shadow: 0 36px 70px -44px rgba(41, 87, 204, .55), 0 1px 0 #fff inset; }
    .grille { position: absolute; inset: 0; pointer-events: none;
      background-image: linear-gradient(rgb(11 37 69 / .045) 1px, transparent 1px), linear-gradient(90deg, rgb(11 37 69 / .045) 1px, transparent 1px);
      background-size: 64px 64px; mask-image: radial-gradient(ellipse 70% 60% at 50% 40%, #000 30%, transparent 75%); }
    .texte { position: relative; z-index: 3; padding: 2.5rem 0 2.5rem 3rem; }
    .tuile { width: 3rem; height: 3rem; border-radius: .9rem; display: grid; place-items: center; background: #3b6fe6; color: #fff; box-shadow: 0 14px 24px -12px rgba(41,87,204,.9); }
    .surtitre { margin-top: 1.1rem; font-family: var(--font-mono); font-size: .75rem; color: #2957cc; }
    .titre { margin-top: .4rem; font-family: var(--font-display); font-weight: 400; font-size: clamp(2.8rem, 4.4vw, 3.75rem); line-height: 1; letter-spacing: -.01em; color: #0b2545; }
    .phrase { margin-top: .8rem; font-size: 1.02rem; line-height: 1.55; color: rgb(11 37 69 / .6); font-weight: 500; max-width: 28rem; }
    .actions { margin-top: 1.3rem; display: flex; flex-wrap: wrap; align-items: center; gap: .75rem; }

    .arches { position: relative; z-index: 2; display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 1rem; padding: 1.75rem 2.25rem 1.75rem .5rem; }
    .arche { position: relative; height: 16.5rem; border-radius: 999px 999px 1.3rem 1.3rem; overflow: hidden; isolation: isolate;
      background: linear-gradient(180deg, #fff 0%, var(--f) 140%);
      box-shadow: 0 24px 50px -30px rgba(11,37,69,.45), inset 0 0 0 1px rgba(255,255,255,.95);
      transition: transform .8s cubic-bezier(.16,1,.3,1); }
    .arche:hover { transform: translateY(-4px); }
    .arche::after { content: ""; position: absolute; top: -20%; bottom: -20%; width: 30%; left: -50%; pointer-events: none; z-index: 3;
      background: linear-gradient(100deg, transparent, rgba(255,255,255,.55) 50%, transparent); transform: skewX(-14deg);
      animation: reflet 12s ease-in-out infinite; animation-delay: calc(var(--i) * 4s); }
    /* le fondu « multiply » est posé sur le calque animé : le blanc de la photo disparaît dans l'arche */
    .gel { position: absolute; width: 100%; left: 0; top: -6%; aspect-ratio: 1; mix-blend-mode: multiply;
      animation: flotte 9s ease-in-out infinite; animation-delay: calc(var(--i) * -3s); }
    .gel img { width: 100%; height: 100%; display: block; user-select: none;
      mask-image: radial-gradient(closest-side, #000 72%, transparent 100%); -webkit-mask-image: radial-gradient(closest-side, #000 72%, transparent 100%); }
    .ombre { position: absolute; left: 26%; right: 26%; top: 62%; height: 12px; border-radius: 50%; z-index: -1;
      background: radial-gradient(closest-side, color-mix(in srgb, var(--c) 40%, rgba(11,37,69,.3)), transparent); filter: blur(3px);
      animation: respire 9s ease-in-out infinite; animation-delay: calc(var(--i) * -3s); }
    .lueur { position: absolute; width: 4px; height: 4px; border-radius: 50%; background: #fff; z-index: 2; opacity: 0;
      box-shadow: 0 0 8px 2px color-mix(in srgb, var(--c) 45%, white);
      animation: scintille var(--d) ease-in-out infinite; animation-delay: calc(var(--r) + var(--i) * .7s); }
    .nom { position: absolute; left: 0; right: 0; bottom: 1rem; text-align: center; z-index: 2; }
    .nom b { display: block; font-family: var(--font-display); font-weight: 400; font-size: 1.55rem; color: #12306b; }
    .nom span { font-family: var(--font-mono); font-size: .62rem; letter-spacing: .12em; text-transform: uppercase; color: rgb(11 37 69 / .55); }

    @keyframes flotte { 0%, 100% { transform: translateY(0) rotate(-2deg); } 50% { transform: translateY(-9px) rotate(2deg); } }
    @keyframes respire { 0%, 100% { transform: scaleX(1); opacity: .85; } 50% { transform: scaleX(.82); opacity: .55; } }
    @keyframes reflet { 0%, 80% { left: -50%; } 100% { left: 130%; } }
    @keyframes scintille { 0%, 100% { opacity: 0; transform: scale(.6); } 50% { opacity: .85; transform: scale(1); } }

    /* écrans moyens : arches plus petites ; téléphone : les arches passent sous le texte */
    @media (max-width: 1279px) { .arche { height: 14rem; } .nom b { font-size: 1.3rem; } .nom span { font-size: .55rem; letter-spacing: .06em; } }
    @media (max-width: 899px) {
      .hero { grid-template-columns: 1fr; }
      .texte { padding: 2rem 1.75rem 0; }
      .arches { padding: 1.25rem 1.25rem 1.5rem; gap: .6rem; }
      .arche { height: 11.5rem; }
      .nom b { font-size: 1.05rem; } .nom span { display: none; }
    }
    @media (prefers-reduced-motion: reduce) { .gel, .ombre, .lueur, .arche::after { animation: none; } }
  `
})
export class Hero {
  private s = inject(SensibleService);

  eyebrow = input.required<string>();
  titre = input.required<string>();
  phrase = input.required<string>();
  icone = input('pill');
  /** Gardés pour compatibilité avec l'ancienne bannière (sans effet maintenant) */
  chips = input(true);
  sombre = input(false);
  /** Si renseigné : chiffres de cette pharmacie seulement */
  pharmacie = input<number | null>(null);

  /** Par famille : nombre de médicaments (au catalogue, ou avec un quota dans la pharmacie) et boîtes vendues ce mois-ci */
  protected arches = computed<Arche[]>(() => {
    const ph = this.pharmacie();
    const meds = this.s.medicaments().filter(m => !m.retire);
    const quotas = this.s.attributionsDuMois().filter(a => ph == null || a.pharmacieId === ph);
    return FAMILLES.map(f => {
      const ids = new Set(meds.filter(m => m.categorie === f.cle).map(m => m.id));
      const siens = quotas.filter(a => ids.has(a.medicamentId));
      return {
        ...f,
        medicaments: ph == null ? ids.size : new Set(siens.map(a => a.medicamentId)).size,
        vendues: siens.reduce((t, a) => t + a.quantiteVendue, 0)
      };
    });
  });
}
