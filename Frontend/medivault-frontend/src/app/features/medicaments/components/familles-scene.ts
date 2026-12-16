import { AfterViewInit, ChangeDetectionStrategy, Component, DestroyRef, ElementRef, NgZone, inject, output, viewChild } from '@angular/core';
import { Categorie } from '../models/sensible.model';

// ---------------------------------------------------------------------------
// Ouverture du catalogue : « Trois familles. Un seul contrôle. »
// Trois photos de gélules (une par famille) arrivent lentement, floues puis nettes, se rangent comme une planche
// produit ; puis chaque famille passe au premier plan : un trait courbe se dessine et son nom s'écrit.
// Tout suit le défilement (aucune animation dans le temps), avec un lissage pour que le mouvement reste lent.
// À la fin, cliquer sur une famille filtre le catalogue (sortie « famille »).
// ---------------------------------------------------------------------------

interface Famille { cle: Categorie; nom: string; num: string; couleur: string; fonce: string; image: string; texte: string; court: string; exemples: string[]; }

const FAMILLES: Famille[] = [
  { cle: 'STUPEFIANT', nom: 'Stupéfiants', num: '01', couleur: '#2957cc', fonce: '#1d3f99', image: 'images/familles/stupefiants.png',
    texte: "Soulagent les douleurs très fortes ou aident à sortir d'une dépendance.", court: 'Douleur forte · dépendance', exemples: ['Morphine', 'Méthadone', 'Buprénorphine'] },
  { cle: 'PSYCHOTROPE', nom: 'Psychotropes', num: '02', couleur: '#12a594', fonce: '#0b6e63', image: 'images/familles/psychotropes.png',
    texte: 'Agissent sur le système nerveux : anxiété, sommeil, épilepsie, attention.', court: 'Anxiété · sommeil · épilepsie', exemples: ['Clonazépam', 'Alprazolam', 'Méthylphénidate'] },
  { cle: 'ABORTIF', nom: 'Abortifs', num: '03', couleur: '#38a8e8', fonce: '#1a6fa3', image: 'images/familles/abortifs.png',
    texte: 'Utilisés seulement dans un cadre médical strict, sur décision du médecin.', court: 'Cadre médical strict', exemples: ['Misoprostol'] }
];

// La planche : position finale (fraction du cadre), départ et point de contrôle de la courbe d'arrivée,
// rotation de départ, taille, point d'accroche du trait dans la photo, côté et place de l'étiquette.
const G = [
  { fin: [.37, .5], depuis: [-.25, .15], ctrl: [.05, .75], rot: -48, taille: .5, accroche: [.2, .52], gauche: true, place: [.04, .26] },
  { fin: [.61, .45], depuis: [1.25, -.15], ctrl: [1.0, .65], rot: 34, taille: .54, accroche: [.66, .3], gauche: false, place: [.755, .19] },
  { fin: [.5, .76], depuis: [.5, 1.45], ctrl: [.1, 1.1], rot: 58, taille: .46, accroche: [.17, .38], gauche: true, place: [.04, .62] }
];
const GM = [{ fin: [.3, .38], taille: .25 }, { fin: [.72, .35], taille: .27 }, { fin: [.52, .53], taille: .24 }];   // téléphone
// cadre moyen (le contenu de l'application, à côté du menu) : planche resserrée au centre, étiquettes plus étroites
const GN = [{ fin: [.44, .5], place: [.025, .2] }, { fin: [.64, .45], place: [.775, .17] }, { fin: [.55, .77], place: [.025, .6] }];
const ARRIVEE = [[.06, .30], [.14, .38], [.22, .46]];
const VISITE = [[.48, .62], [.62, .76], [.76, .90]];

const borne = (v: number, a = 0, b = 1) => Math.min(b, Math.max(a, v));
const plage = (p: number, a: number, b: number) => borne((p - a) / (b - a));
const pose = (t: number) => 1 - Math.pow(1 - t, 3);
const glisse = (t: number) => (t < .5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2);
const mix = (a: number, b: number, t: number) => a + (b - a) * t;
const bezier = (a: number, c: number, b: number, t: number) => (1 - t) * (1 - t) * a + 2 * (1 - t) * t * c + t * t * b;

@Component({
  selector: 'mv-familles-scene',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <section #section class="familles" [class.statique]="reduit">
      <div #cadre class="cadre">
        <div class="titre" data-r="titre">
          <span class="surtitre">Médicaments sensibles</span>
          <h1>Trois familles.<br><em>Un seul contrôle.</em></h1>
        </div>
        <div class="indice" data-r="indice">Faites défiler<i></i></div>

        @for (f of familles; track f.cle; let i = $index) {
          <div class="gelule" [attr.data-g]="i"><img [src]="f.image" [alt]="'Gélule ' + f.nom" draggable="false"></div>
        }

        <svg class="traits">
          <defs>
            @for (f of familles; track f.cle; let i = $index) {
              <linearGradient [attr.id]="'mv-fam-d' + i" gradientUnits="userSpaceOnUse">
                <stop offset="0" [attr.stop-color]="f.couleur"/><stop offset="1" stop-color="#12306b" stop-opacity=".55"/>
              </linearGradient>
            }
          </defs>
          <g data-r="dessins"></g>
        </svg>

        @for (f of familles; track f.cle; let i = $index) {
          <button type="button" class="etiquette" [attr.data-e]="i" [style.--c]="f.couleur" [style.--c2]="f.fonce" (click)="famille.emit(f.cle)"
                  [attr.aria-label]="'Voir les ' + f.nom.toLowerCase()">
            <span class="entete-e"><span class="num">{{ f.num }}</span><span class="filet"></span><span class="mot">Famille</span></span>
            <span class="nom">@for (c of lettres(f.nom); track $index) {<span class="c">{{ c }}</span>}</span>
            <span class="souligne"></span>
            <span class="texte">@for (m of mots(f.texte); track $index) {<span class="m">{{ m }}</span>&ngsp;}</span>
            <span class="puces">@for (x of f.exemples; track x) {<span>{{ x }}</span>}</span>
          </button>
        }

        <div class="note" data-r="note"><small>Une règle pour tous</small><b>Délivrés uniquement sur ordonnance.</b><span>Jamais plus que la quantité prescrite par le médecin.</span></div>

        <ol class="recap" data-r="recap">
          @for (f of familles; track f.cle) {
            <li [style.--c]="f.couleur"><button type="button" (click)="famille.emit(f.cle)">
              <span class="vignette"><img [src]="f.image" alt=""></span>
              <span><span class="r-nom">{{ f.nom }}</span><span class="r-sous">{{ f.court }}</span></span>
              <span class="r-num">{{ f.num }}<svg viewBox="0 0 16 16"><path d="M3 8h10M9 4l4 4-4 4"/></svg></span>
            </button></li>
          }
        </ol>
        <div class="progression" data-r="progression"></div>
      </div>
    </section>
  `,
  styles: [`
    .familles { height: 420vh; position: relative; }
    .familles.statique { height: auto; }
    .cadre { position: sticky; top: 5rem; height: calc(100svh - 6rem); min-height: 34rem; overflow: hidden; border-radius: 2rem;
      background: radial-gradient(60% 55% at 50% 58%, #ffffff 0%, rgba(255,255,255,0) 70%), #fbfbfb;
      border: 1px solid #fff; box-shadow: 0 40px 80px -50px rgba(41,87,204,.45); }
    @media (min-width: 1024px) { .cadre { top: 7rem; height: calc(100vh - 8rem); } }
    .statique .cadre { position: relative; top: 0; }

    .titre { position: absolute; left: 0; right: 0; top: 0; text-align: center; z-index: 4; transform-origin: 50% 0; pointer-events: none; }
    .surtitre { display: inline-flex; align-items: center; gap: 14px; font-size: 11.5px; font-weight: 700; letter-spacing: .36em; text-transform: uppercase; color: #12a594; }
    .surtitre::before, .surtitre::after { content: ""; width: 34px; height: 1px; background: linear-gradient(90deg, transparent, #12a594); }
    .surtitre::after { transform: scaleX(-1); }
    .titre h1 { font-family: var(--font-display); font-weight: 400; font-size: clamp(52px, 7.2vw, 128px); line-height: .94; letter-spacing: -.02em; color: #12306b; margin-top: 16px; }
    .titre h1 em { font-style: italic; background: linear-gradient(100deg, #2957cc 0%, #1f7fd0 45%, #12a594 100%); -webkit-background-clip: text; background-clip: text; color: transparent; padding-right: .06em; }
    .indice { position: absolute; left: 50%; bottom: 4%; transform: translateX(-50%); font-size: 11px; letter-spacing: .34em; text-transform: uppercase; color: #5f6b7a; z-index: 4; display: flex; flex-direction: column; align-items: center; gap: 10px; }
    .indice i { width: 1px; height: 34px; background: linear-gradient(#5f6b7a, transparent); }

    .gelule { position: absolute; left: 0; top: 0; z-index: 2; will-change: transform, filter, opacity; pointer-events: none; }
    .gelule img { width: 100%; height: 100%; display: block; mix-blend-mode: multiply; user-select: none;
      -webkit-mask-image: radial-gradient(closest-side, #000 72%, transparent 100%); mask-image: radial-gradient(closest-side, #000 72%, transparent 100%); }

    .traits { position: absolute; inset: 0; width: 100%; height: 100%; z-index: 3; pointer-events: none; overflow: visible; }
    :host ::ng-deep .traits .halo-trait { fill: none; stroke-width: 7; stroke-linecap: round; opacity: .07; }
    :host ::ng-deep .traits .trait { fill: none; stroke-width: 1.35; stroke-linecap: round; }

    .etiquette { position: absolute; z-index: 4; width: 300px; text-align: left; background: none; border: 0; padding: 0; cursor: pointer; visibility: hidden; color: inherit; font: inherit; }
    .etiquette.gauche { text-align: right; }
    .entete-e { display: flex; align-items: center; gap: 10px; font-family: var(--font-mono); font-size: 11.5px; letter-spacing: .08em; color: var(--c); }
    .etiquette.gauche .entete-e { flex-direction: row-reverse; }
    .entete-e .filet { width: 26px; height: 1px; background: var(--c); transform-origin: left; }
    .etiquette.gauche .entete-e .filet { transform-origin: right; }
    .entete-e .mot { font-family: var(--font-sans); font-size: 10.5px; font-weight: 700; letter-spacing: .32em; text-transform: uppercase; color: #5f6b7a; }
    .nom { display: block; font-family: var(--font-display); font-size: 44px; line-height: 1.04; letter-spacing: -.01em; color: #12306b; margin-top: 8px; white-space: nowrap; }
    .nom .c { display: inline-block; will-change: transform, opacity, filter; }
    .souligne { display: block; height: 2px; width: 64px; margin-top: 10px; border-radius: 2px; background: linear-gradient(90deg, var(--c), transparent); transform-origin: left; }
    .etiquette.gauche .souligne { margin-left: auto; background: linear-gradient(270deg, var(--c), transparent); transform-origin: right; }
    .texte { display: block; margin-top: 14px; font-size: 15px; line-height: 1.62; color: #5f6b7a; font-weight: 500; }
    .texte .m { display: inline-block; }
    .puces { margin-top: 14px; display: flex; flex-wrap: wrap; gap: 6px; }
    .etiquette.gauche .puces { justify-content: flex-end; }
    .puces span { display: inline-block; padding: 5px 11px; border-radius: 999px; font-size: 12px; font-weight: 600; color: var(--c2);
      background: color-mix(in srgb, var(--c) 8%, white); border: 1px solid color-mix(in srgb, var(--c) 22%, white); }
    .etiquette:hover .nom { color: var(--c2); }

    .note { position: absolute; z-index: 4; right: 4%; bottom: 7%; text-align: right; max-width: 320px; pointer-events: none; }
    .note small { display: inline-flex; align-items: center; gap: 10px; font-size: 10.5px; font-weight: 700; letter-spacing: .32em; text-transform: uppercase; color: #12a594; }
    .note small::before { content: ""; width: 26px; height: 1px; background: #12a594; }
    .note b { display: block; margin-top: 10px; font-family: var(--font-display); font-style: italic; font-weight: 400; font-size: 26px; line-height: 1.15; color: #12306b; }
    .note span { display: block; margin-top: 6px; font-size: 13.5px; color: #5f6b7a; font-weight: 500; }

    .progression { position: absolute; left: 0; top: 0; height: 2px; width: 100%; z-index: 5; background: linear-gradient(90deg, #2957cc, #12a594); transform-origin: left; transform: scaleX(0); }

    .recap { display: none; }
    @media (max-width: 860px) {
      .note { display: none; }
      .nom { font-size: 34px; }
      .texte { font-size: 14px; }
      .recap { display: block; position: absolute; left: 6%; right: 6%; top: 60%; z-index: 4; list-style: none; padding: 0; margin: 0; }
      .recap li { position: relative; }
      .recap button { width: 100%; display: grid; grid-template-columns: 54px 1fr auto; align-items: center; gap: 14px; padding: 12px 2px; background: none; border: 0; text-align: left; cursor: pointer; color: inherit; font: inherit; }
      .recap li::before, .recap li:last-child::after { content: ""; position: absolute; left: 0; right: 0; height: 1px; background: linear-gradient(90deg, rgba(13,31,60,.14), rgba(13,31,60,.04)); transform-origin: left; transform: scaleX(var(--filet, 0)); }
      .recap li::before { top: 0; } .recap li:last-child::after { bottom: 0; }
      .vignette { width: 54px; height: 54px; border-radius: 50%; overflow: hidden; background: #fff; position: relative;
        box-shadow: 0 1px 2px rgba(13,31,60,.06), 0 10px 22px -12px var(--c); outline: 1px solid color-mix(in srgb, var(--c) 18%, white); outline-offset: 3px; }
      .vignette img { position: absolute; left: 50%; top: 50%; width: 175%; height: 175%; transform: translate(-50%, -50%); mix-blend-mode: multiply; }
      .r-nom { display: block; font-family: var(--font-display); font-size: 28px; line-height: 1; color: #12306b; }
      .r-sous { display: block; margin-top: 5px; font-size: 12.5px; font-weight: 600; color: #5f6b7a; }
      .r-num { font-family: var(--font-mono); font-size: 12px; color: var(--c); display: flex; align-items: center; gap: 8px; }
      .r-num svg { width: 14px; height: 14px; stroke: var(--c); fill: none; stroke-width: 1.6; stroke-linecap: round; stroke-linejoin: round; }
    }
  `]
})
export class FamillesScene implements AfterViewInit {
  /** Clic sur une famille (à la fin de la scène) : le catalogue se filtre sur cette famille */
  readonly famille = output<Categorie>();

  protected readonly familles = FAMILLES;
  protected readonly reduit = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  protected lettres = (t: string) => [...t];
  protected mots = (t: string) => t.split(' ');

  private section = viewChild.required<ElementRef<HTMLElement>>('section');
  private cadre = viewChild.required<ElementRef<HTMLElement>>('cadre');
  private zone = inject(NgZone);
  private destroy = inject(DestroyRef);
  private cible = 0;
  private affiche = 0;
  private enCours = false;

  ngAfterViewInit() {
    const lire = () => this.lire();
    const redessiner = () => this.dessiner(this.affiche);
    this.zone.runOutsideAngular(() => {
      window.addEventListener('scroll', lire, { passive: true });
      window.addEventListener('resize', redessiner);
      document.fonts?.ready.then(redessiner);
      this.lire();
      this.affiche = this.cible;
      this.dessiner(this.affiche);
    });
    this.destroy.onDestroy(() => { window.removeEventListener('scroll', lire); window.removeEventListener('resize', redessiner); });
  }

  private lire() {
    if (this.reduit) { this.cible = 1; this.affiche = 1; this.dessiner(1); return; }
    const sec = this.section().nativeElement, cad = this.cadre().nativeElement;
    const haut = parseFloat(getComputedStyle(cad).top) || 0;
    const parcours = sec.offsetHeight - cad.offsetHeight;
    this.cible = parcours <= 0 ? 1 : borne((haut - sec.getBoundingClientRect().top) / parcours);
    if (!this.enCours) { this.enCours = true; requestAnimationFrame(() => this.boucle()); }
  }

  // lissage : on rattrape la position du défilement doucement (8 % du chemin à chaque image)
  private boucle() {
    this.affiche += (this.cible - this.affiche) * .08;
    if (Math.abs(this.cible - this.affiche) < .0004) this.affiche = this.cible;
    this.dessiner(this.affiche);
    if (this.affiche !== this.cible) requestAnimationFrame(() => this.boucle()); else this.enCours = false;
  }

  private dessiner(p: number) {
    const cad = this.cadre().nativeElement;
    const q = <T extends Element = HTMLElement>(s: string) => cad.querySelector(s) as unknown as T;
    const W = cad.clientWidth, H = cad.clientHeight, mobile = W < 860;
    q('[data-r=progression]').style.transform = `scaleX(${p})`;
    q('[data-r=indice]').style.opacity = String(1 - plage(p, 0, .04));

    const t = glisse(plage(p, .02, .2));
    const ti = q('[data-r=titre]');
    ti.style.transform = `translateY(${mix(H * .5 - ti.offsetHeight / 2, H * .045, t)}px) scale(${mix(1, mobile ? .6 : .44, t)})`;

    let dessins = '';
    let basGauche = 0;                                                // bas de la dernière étiquette posée à gauche
    const fini = plage(p, .9, .96);
    const moyen = !mobile && W < 1250;
    G.forEach((g1, i) => {
      const g0 = moyen ? { ...g1, ...GN[i] } : g1;
      const g = mobile ? { ...g0, ...GM[i] } : g0;
      // ----- la gélule -----
      const el = q(`[data-g="${i}"]`);
      const S = mobile ? Math.min(H * g.taille, W * .55) : Math.min(H * g.taille, W * (moyen ? .27 : .32));
      el.style.width = el.style.height = S + 'px';
      const a = glisse(plage(p, ARRIVEE[i][0], ARRIVEE[i][1]));
      const x = bezier(g.depuis[0], g.ctrl[0], g.fin[0], a) * W, y = bezier(g.depuis[1], g.ctrl[1], g.fin[1], a) * H;
      let avance = 0, recule = 0;
      VISITE.forEach(([d, f], j) => { const v = Math.sin(Math.PI * plage(p, d, f)); if (j === i) avance = Math.max(avance, v); else recule = Math.max(recule, v); });
      const derive = (p - .9) * (i % 2 ? -22 : 18);
      el.style.transform = `translate(${x - S / 2}px, ${y - S / 2 - avance * 10 + derive}px) rotate(${(1 - a) * g.rot}deg) scale(${mix(1.45, 1, a) * (1 + avance * .06 - recule * .04)})`;
      el.style.filter = `blur(${((1 - a) * 16 + recule * 3).toFixed(2)}px)`;
      el.style.opacity = String(Math.min(1, a * 1.8) * (1 - recule * .45));
      el.style.zIndex = avance > .5 ? '3' : '2';

      // ----- l'étiquette -----
      const k = plage(p, VISITE[i][0], VISITE[i][0] + .1);
      const e = q(`[data-e="${i}"]`);
      const ew = mobile ? W * .86 : Math.min(moyen ? 250 : 300, W * (moyen ? .2 : .23));
      const gauche = !mobile && g0.gauche;
      e.classList.toggle('gauche', gauche);
      const lx = mobile ? W * .07 : g0.place[0] * W;
      e.style.width = ew + 'px';
      // à gauche, deux étiquettes l'une sous l'autre : la seconde descend si la première est plus haute que prévu
      // (puces sur deux lignes...), sans sortir du cadre
      let ly = mobile ? H * .64 : g0.place[1] * H;
      if (!mobile && gauche && basGauche) ly = Math.min(Math.max(ly, basGauche + 26), H - e.offsetHeight - 14);
      e.style.left = lx + 'px'; e.style.top = ly + 'px';
      if (!mobile && gauche) basGauche = ly + e.offsetHeight;
      e.style.visibility = k > 0 ? 'visible' : 'hidden';

      // trait : courbe douce du bord de la gélule jusqu'au nom, couleur de la famille -> marine
      const ax = x - S / 2 + g.accroche[0] * S, ay = y - S / 2 + g.accroche[1] * S + derive;
      const nomY = ly + (mobile ? -10 : 50);
      const ex = mobile ? lx + 2 : gauche ? lx + ew + 14 : lx - 14;
      const c1x = mobile ? ax : ax + (ex - ax) * .1, c1y = mobile ? ay + (nomY - ay) * .6 : nomY;
      const c2x = mobile ? ax + (ex - ax) * .2 : ax + (ex - ax) * .55;
      const grad = cad.querySelector('#mv-fam-d' + i)!;
      grad.setAttribute('x1', String(ax)); grad.setAttribute('y1', String(ay)); grad.setAttribute('x2', String(ex)); grad.setAttribute('y2', String(nomY));
      const trace = pose(plage(k, 0, .42)) * (mobile ? 1 - plage(p, VISITE[i][1] - .02, VISITE[i][1]) : 1);
      const couleur = FAMILLES[i].couleur;
      const chemin = `M${ax},${ay} C${c1x},${c1y} ${c2x},${nomY} ${ex},${nomY}`;
      if (trace > .002) {
        const r = Math.min(1, trace * 3);
        dessins += `<path class="halo-trait" d="${chemin}" stroke="${couleur}" pathLength="1" stroke-dasharray="1" stroke-dashoffset="${1 - trace}"/>` +
          `<path class="trait" d="${chemin}" stroke="url(#mv-fam-d${i})" pathLength="1" stroke-dasharray="1" stroke-dashoffset="${1 - trace}"/>` +
          `<circle cx="${ax}" cy="${ay}" r="${14 * r}" fill="${couleur}" opacity=".10"/>` +
          `<circle cx="${ax}" cy="${ay}" r="${5.5 * r}" fill="#fff" stroke="${couleur}" stroke-width="1.6"/>` +
          `<circle cx="${ax}" cy="${ay}" r="${2.2 * r}" fill="${couleur}"/>` +
          (trace > .97 ? `<circle cx="${ex}" cy="${nomY}" r="2.6" fill="${couleur}"/>` : '');
      }

      // écriture : en-tête, lettres (du flou au net), soulignement, mots, puces
      const ent = pose(plage(k, .2, .45));
      (e.querySelector('.entete-e') as HTMLElement).style.opacity = String(ent);
      (e.querySelector('.filet') as HTMLElement).style.transform = `scaleX(${ent})`;
      const lettres = e.querySelectorAll<HTMLElement>('.c');
      lettres.forEach((c, n) => {
        const v = pose(plage(k, .3 + n / lettres.length * .32, .44 + n / lettres.length * .32));
        c.style.opacity = String(v); c.style.transform = `translateY(${(1 - v) * 18}px)`; c.style.filter = `blur(${((1 - v) * 6).toFixed(2)}px)`;
      });
      (e.querySelector('.souligne') as HTMLElement).style.transform = `scaleX(${pose(plage(k, .62, .8))})`;
      const mots = e.querySelectorAll<HTMLElement>('.m');
      mots.forEach((m, n) => {
        const v = pose(plage(k, .62 + n / mots.length * .26, .72 + n / mots.length * .26));
        m.style.opacity = String(.1 + .9 * v); m.style.transform = `translateY(${(1 - v) * 6}px)`;
      });
      e.querySelectorAll<HTMLElement>('.puces span').forEach((s, n) => {
        const v = pose(plage(k, .86 + n * .04, .96 + n * .04));
        s.style.opacity = String(v); s.style.transform = `translateY(${(1 - v) * 8}px) scale(${.92 + .08 * v})`;
      });
      // téléphone : une famille à la fois en bas du cadre (la liste finale prend ensuite le relais)
      e.style.opacity = mobile ? String(k > 0 ? Math.sin(Math.PI * plage(p, VISITE[i][0], VISITE[i][1] + .02)) : 0) : '1';
      e.style.pointerEvents = !mobile && fini > .5 ? 'auto' : 'none';
    });
    q('[data-r=dessins]').innerHTML = dessins;

    const n = pose(plage(p, .9, .97));
    const note = q('[data-r=note]');
    note.style.opacity = String(n); note.style.transform = `translateY(${(1 - n) * 12}px)`;
    if (mobile) cad.querySelectorAll<HTMLElement>('.recap li').forEach((li, i) => {
      const v = pose(plage(p, .9 + i * .02, .95 + i * .02));
      li.style.setProperty('--filet', String(v));
      li.style.opacity = String(v); li.style.transform = `translateX(${(1 - v) * -14}px)`;
      li.style.pointerEvents = v > .5 ? 'auto' : 'none';
    });
  }
}
