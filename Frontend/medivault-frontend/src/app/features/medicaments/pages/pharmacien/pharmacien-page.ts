import { ChangeDetectionStrategy, Component, ElementRef, Injector, afterNextRender, computed, inject, signal, viewChild } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { DatePipe } from '@angular/common';
import { Icon } from '../../../../shared/icon';
import { CountUp } from '../../../../shared/count-up';
import { Hero } from '../../components/hero';
import { QuotaBar } from '../../components/quota-bar';
import { CategorieBadge } from '../../components/categorie-badge';
import { PillIcon } from '../../components/pill-icon';
import { EtapeVente, ResultatVente } from '../../models/sensible.model';
import { SensibleService } from '../../services/sensible.service';
import { Regle } from '../../../../shared/regle';
import { ListeDeroulante, OptionListe } from '../../../../shared/liste-deroulante';
import { ChoixMois } from '../../../../shared/choix-mois';
import { Pagination, paginer } from '../../components/pagination';
import { categorieInfo } from '../../models/sensible.model';
import { REGEX, format } from '../../../../shared/validation';

// Espace du pharmacien : il déclare ses ventes de médicaments sensibles et suit ses quotas du mois.
// Il ne crée ni ne modifie aucun médicament ni quota.
@Component({
  selector: 'mv-pharmacien',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, DatePipe, Icon, CountUp, Hero, QuotaBar, CategorieBadge, PillIcon, Regle, ListeDeroulante, ChoixMois, Pagination],
  templateUrl: './pharmacien-page.html'
})
export class PharmacienPage {
  protected s = inject(SensibleService);
  private fb = inject(FormBuilder);

  protected pret = signal(false);
  protected envoi = signal(false);
  protected resultat = signal<ResultatVente | null>(null);
  protected etapes = signal<EtapeVente[]>([]);

  protected form = this.fb.group({
    // même format que les codes d'ordonnance-service : ORD-année-numéro (les espaces autour sont ignorés)
    ordonnanceCode: ['', [Validators.required, format(REGEX.codeOrdonnance, 'formatCode')]],
    medicamentId: [null as number | null, Validators.required],
    quantite: [1, [Validators.required, Validators.min(1), Validators.max(1000), Validators.pattern(/^\d+$/)]]
  });

  // ---------- Mes données ----------
  protected statut = computed(() => this.s.statutPharmacie(this.s.pharmacieId()));
  /** relu à chaque affichage : la liste des pharmacies (user-service) arrive après le premier calcul */
  protected pharmacie() { return this.s.pharmacie(this.s.pharmacieId()); }
  protected mesQuotas = computed(() =>
    this.s.attributionsDuMois()
      .filter(a => a.pharmacieId === this.s.pharmacieId())
      .map(a => ({ a, m: this.s.medicament(a.medicamentId)!, restant: Math.max(0, a.quantiteAttribuee - a.quantiteVendue), taux: a.quantiteAttribuee ? Math.round((a.quantiteVendue / a.quantiteAttribuee) * 100) : 0 }))
  );
  /** les médicaments de mes quotas, avec ce qu'il reste à vendre ce mois */
  protected optionsMesMedicaments = computed<OptionListe<number>[]>(() =>
    this.mesQuotas().map(q => ({ valeur: q.m.id, libelle: q.m.nomCommercial, detail: `reste ${q.restant}` })));
  protected attribue = computed(() => this.mesQuotas().reduce((t, q) => t + q.a.quantiteAttribuee, 0));
  protected vendu = computed(() => this.mesQuotas().reduce((t, q) => t + q.a.quantiteVendue, 0));
  protected restant = computed(() => this.attribue() - this.vendu());
  protected tauxGlobal = computed(() => (this.attribue() ? Math.round((this.vendu() / this.attribue()) * 100) : 0));
  protected avert = computed(() => Math.max(0, ...this.mesQuotas().map(q => q.a.avertissements)));
  protected mesVentes = computed(() => this.s.ventes().filter(v => v.pharmacieId === this.s.pharmacieId() && v.date.startsWith(this.s.moisCourant)));
  protected dernieres = computed(() => this.mesVentes().slice(0, 6));
  protected aSurveiller = computed(() => [...this.mesQuotas()].sort((a, b) => b.taux - a.taux).slice(0, 4));
  protected proches = computed(() => this.mesQuotas().filter(q => q.taux > 90));

  // Ventes de la semaine en cours (lundi → dimanche), en boîtes de médicaments sensibles : calculées sur les vraies ventes de la pharmacie
  protected jours = computed(() => {
    const auj = new Date();
    const lundi = new Date(auj.getFullYear(), auj.getMonth(), auj.getDate() - ((auj.getDay() + 6) % 7));
    const mesVentes = this.s.ventes().filter(x => x.pharmacieId === this.s.pharmacieId());
    return ['Lun', 'Mar', 'Mer', 'Jeu', 'Ven', 'Sam', 'Dim'].map((j, i) => {
      const d = new Date(lundi.getFullYear(), lundi.getMonth(), lundi.getDate() + i);
      const iso = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
      return { j, v: mesVentes.filter(x => x.date.startsWith(iso)).reduce((t, x) => t + x.quantite, 0) };
    });
  });
  protected maxJour = computed(() => Math.max(1, ...this.jours().map(j => j.v)));

  // ---------- Toutes mes ventes : filtres, pagination, export PDF ----------
  /** La liste complète n'apparaît que lorsqu'on la demande (bouton dans « Dernières ventes ») */
  protected voirToutes = signal(false);
  private toutes = viewChild<ElementRef<HTMLElement>>('toutes');
  private injector = inject(Injector);
  protected ouvrirToutes() {
    this.voirToutes.set(true);
    afterNextRender(() => this.toutes()?.nativeElement.scrollIntoView({ behavior: 'smooth', block: 'start' }), { injector: this.injector });
  }
  /** flèche ← : on revient aux blocs (déclarer, dernières ventes, quotas, ventes de la semaine…) */
  protected fermerToutes() {
    this.voirToutes.set(false);
    afterNextRender(() => window.scrollTo({ top: 0, behavior: 'smooth' }), { injector: this.injector });
  }
  protected fMois = signal('');                 // « AAAA-MM », « AAAA-MM-JJ » ou rien (toutes)
  protected fMed = signal(0);                   // 0 = tous les médicaments
  protected fCode = signal('');                 // recherche dans le code d'ordonnance
  protected readonly aujourdhui = new Date().toLocaleDateString('sv-SE');
  protected toutesMesVentes = computed(() =>
    this.s.ventes().filter(v => v.pharmacieId === this.s.pharmacieId()).sort((a, b) => b.date.localeCompare(a.date) || b.id - a.id));
  protected optionsFiltreMed = computed<OptionListe<number>[]>(() => {
    const ids = [...new Set(this.toutesMesVentes().map(v => v.medicamentId))];
    return [{ valeur: 0, libelle: 'Tous les médicaments' },
      ...ids.map(id => ({ valeur: id, libelle: this.s.medicament(id)?.nomCommercial ?? 'Médicament ' + id }))];
  });
  protected ventesFiltrees = computed(() => {
    const q = this.fCode().trim().toUpperCase();
    return this.toutesMesVentes().filter(v =>
      (!this.fMois() || v.date.startsWith(this.fMois())) &&
      (!this.fMed() || v.medicamentId === this.fMed()) &&
      (!q || this.codeDe(v.ordonnanceId).toUpperCase().includes(q)));
  });
  protected boitesFiltrees = computed(() => this.ventesFiltrees().reduce((t, v) => t + v.quantite, 0));
  protected pVentes = paginer(this.ventesFiltrees, 8);
  protected filtresActifs = computed(() => !!(this.fMois() || this.fMed() || this.fCode().trim()));
  protected effacerFiltres() { this.fMois.set(''); this.fMed.set(0); this.fCode.set(''); }

  /** Export PDF : un document propre est préparé puis la fenêtre d'impression s'ouvre (choisir « Enregistrer au format PDF ») */
  protected exporterPdf() {
    const ventes = this.ventesFiltrees();
    const ph = this.pharmacie();
    const echap = (t: unknown) => String(t ?? '').replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]!));
    const periode = this.fMois()
      ? new Date(this.fMois() + (this.fMois().length === 7 ? '-01' : '')).toLocaleDateString('fr-FR', this.fMois().length === 7 ? { month: 'long', year: 'numeric' } : { day: 'numeric', month: 'long', year: 'numeric' })
      : 'toutes les dates';
    const med = this.fMed() ? this.s.medicament(this.fMed())?.nomCommercial : 'tous les médicaments';
    const lignes = ventes.map(v => {
      const m = this.s.medicament(v.medicamentId);
      return `<tr><td>${echap(new Date(v.date).toLocaleDateString('fr-FR'))}</td><td><b>${echap(m?.nomCommercial)}</b><br><span>${echap(m?.dci)}</span></td>
        <td>${echap(m ? categorieInfo(m.categorie).label : '')}</td><td class="n">${v.quantite}</td><td class="mono">${echap(this.codeDe(v.ordonnanceId))}</td></tr>`;
    }).join('');
    const html = `<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>Ventes ${echap(ph?.nom ?? '')} - ${echap(periode)}</title><style>
      @page { size: A4; margin: 16mm 14mm; }
      body { font-family: "Segoe UI", system-ui, sans-serif; color: #0b2545; font-size: 12px; }
      header { display: flex; justify-content: space-between; align-items: flex-end; border-bottom: 2px solid #2957cc; padding-bottom: 10px; }
      .logo { font-size: 20px; font-weight: 800; color: #12306b; } .logo i { font-style: italic; font-weight: 400; color: #2957cc; }
      h1 { margin: 18px 0 4px; font-size: 22px; font-weight: 600; } .sous { color: #5f6b7a; margin: 0; }
      .resume { display: flex; gap: 12px; margin: 16px 0; } .resume div { flex: 1; border: 1px solid #dbe5f5; border-radius: 10px; padding: 10px 12px; }
      .resume small { display: block; color: #5f6b7a; font-size: 10px; text-transform: uppercase; letter-spacing: .08em; } .resume b { font-size: 18px; }
      table { width: 100%; border-collapse: collapse; } th { text-align: left; font-size: 10px; text-transform: uppercase; letter-spacing: .08em; color: #2957cc; background: #eef3ff; padding: 8px; }
      td { padding: 8px; border-bottom: 1px solid #e6ecf5; vertical-align: top; } td span { color: #5f6b7a; font-size: 11px; } .n { text-align: right; font-weight: 700; } .mono { font-family: Consolas, monospace; }
      tr { page-break-inside: avoid; } footer { margin-top: 18px; color: #8a96a8; font-size: 10px; }
    </style></head><body>
      <header><div class="logo">Medi<i>Vault</i></div><div>Médicaments sensibles · relevé des ventes</div></header>
      <h1>${echap(ph?.nom ?? 'Ma pharmacie')}</h1><p class="sous">${echap(ph?.ville ?? '')} · période : ${echap(periode)} · ${echap(med)}${this.fCode().trim() ? ' · ordonnance « ' + echap(this.fCode().trim()) + ' »' : ''}</p>
      <div class="resume"><div><small>Ventes</small><b>${ventes.length}</b></div><div><small>Boîtes délivrées</small><b>${this.boitesFiltrees()}</b></div>
        <div><small>Édité le</small><b>${echap(new Date().toLocaleDateString('fr-FR'))}</b></div></div>
      <table><thead><tr><th>Date</th><th>Médicament</th><th>Catégorie</th><th style="text-align:right">Quantité</th><th>Ordonnance</th></tr></thead>
        <tbody>${lignes || '<tr><td colspan="5">Aucune vente pour ces filtres.</td></tr>'}</tbody></table>
      <footer>Document généré par MediVault (medicament-service). Chaque vente a été vérifiée : ordonnance validée et quota disponible.</footer>
    </body></html>`;
    const cadre = document.createElement('iframe');
    cadre.style.cssText = 'position:fixed;right:0;bottom:0;width:0;height:0;border:0';
    document.body.appendChild(cadre);
    const doc = cadre.contentDocument!;
    doc.open(); doc.write(html); doc.close();
    setTimeout(() => { cadre.contentWindow!.focus(); cadre.contentWindow!.print(); setTimeout(() => cadre.remove(), 1000); }, 250);
  }

  constructor() {
    this.s.charger().subscribe();
    setTimeout(() => this.pret.set(true), 300);
  }

  protected msg(c: AbstractControl | null) {
    if (!c || !(c.touched || c.dirty) || !c.errors) return '';
    if (c.errors['required']) return 'Ce champ est obligatoire.';
    if (c.errors['formatCode']) return 'Format attendu : ORD-2026-0001 (ORD-année-numéro).';
    if (c.errors['min']) return 'La quantité doit être au moins 1.';
    if (c.errors['max']) return 'Au plus 1 000 boîtes par vente.';
    if (c.errors['pattern']) return 'Un nombre entier, sans virgule.';
    return 'Valeur invalide.';
  }
  protected date(v: string) { return new Date(v); }
  protected codeDe(id: number) { return this.s.codeOrdonnance(id); }

  /** Vérifie les règles puis enregistre : les étapes apparaissent l'une après l'autre */
  /** Code saisi ou collé : sans espaces autour, en majuscules (« ord-2026-0001 » devient « ORD-2026-0001 ») */
  protected nettoyerCode() {
    const c = this.form.controls.ordonnanceCode;
    const propre = (c.value ?? '').trim().toUpperCase();
    if (propre !== c.value) c.setValue(propre);
  }
  protected codeOk() { return this.form.controls.ordonnanceCode.valid; }

  protected declarer() {
    this.nettoyerCode();
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    const v = this.form.getRawValue();
    this.envoi.set(true);
    this.resultat.set(null);
    this.etapes.set([]);
    this.s.declarerVente({ ordonnanceCode: v.ordonnanceCode!, medicamentId: Number(v.medicamentId), quantite: Number(v.quantite) }).subscribe(r => {
      const pas = window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 0 : 520;
      let i = 0;
      const suite = () => {
        if (i < r.etapes.length) {
          this.etapes.set(r.etapes.slice(0, ++i));
          setTimeout(suite, pas);
        } else {
          this.envoi.set(false);
          this.resultat.set(r);
          if (r.ok) this.form.reset({ ordonnanceCode: '', medicamentId: null, quantite: 1 });
        }
      };
      suite();
    });
  }
}
