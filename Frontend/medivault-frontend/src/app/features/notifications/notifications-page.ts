import { ChangeDetectionStrategy, Component, computed, effect, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Icon } from '../../shared/icon';
import { AuthService, ROLES } from '../../core/auth.service';
import { NotificationService } from '../../core/notification.service';
import {
  CATEGORIES_META,
  CATEGORIES_PAR_ROLE,
  CategorieNotification,
  NotificationDto,
  PrioriteNotification
} from '../../core/notification.model';

@Component({
  selector: 'mv-notifications-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, RouterLink, Icon],
  template: `
    <!-- En-tête rôle + état temps réel -->
    <section class="enter relative overflow-hidden rounded-[2rem] aurora-dark grain p-8 text-white sm:p-10 mb-6">
      <div class="absolute inset-0 grid-lines opacity-70"></div>
      <div class="relative flex flex-col lg:flex-row lg:items-center justify-between gap-6">
        <div class="max-w-2xl">
          <div class="flex flex-wrap items-center gap-2.5">
            <span class="chip bg-white/15 text-white text-xs font-semibold">
              <mv-icon name="bell" [size]="14" /> notification-service · Port 8088
            </span>
            <span class="chip text-xs font-semibold {{ notifService.fluxActif() ? 'bg-emerald-400/20 text-emerald-200 border border-emerald-300/30' : 'bg-white/10 text-white/60' }}">
              <span class="h-2 w-2 rounded-full {{ notifService.fluxActif() ? 'bg-emerald-400 animate-ping-soft' : 'bg-white/40' }}"></span>
              {{ notifService.fluxActif() ? 'Flux SSE temps réel actif' : 'Mode standard' }}
            </span>
          </div>
          <h2 class="mt-4 font-display text-4xl sm:text-5xl leading-none">Centre de notifications</h2>
          <p class="mt-3 text-sm sm:text-base text-white/70">
            Historique centralisé et alertes temps réel de vos événements médicaux et administratifs MediVault.
          </p>
          <div class="mt-5 flex flex-wrap items-center gap-2.5">
            <span class="chip bg-white/15 px-3.5 py-1.5 text-white">
              Compte : <strong class="ml-1">{{ auth.nom() }}</strong>
            </span>
            <span class="chip bg-aqua-400/25 text-aqua-200 border border-aqua-300/30 px-3.5 py-1.5 font-bold uppercase tracking-wider text-xs">
              Rôle : {{ roleLabel() }}
            </span>
          </div>
        </div>

        <div class="flex flex-wrap items-center gap-3">
          <button
            type="button"
            (click)="rafraichir()"
            class="btn bg-white/10 hover:bg-white/20 text-white border border-white/15 px-4 py-2.5 text-xs">
            <mv-icon name="refresh" [size]="15" [class.animate-spin]="notifService.chargement()" /> Actualiser
          </button>
          @if (notifService.nonLues() > 0) {
            <button
              type="button"
              (click)="marquerToutesLues()"
              [disabled]="actionGlobale()"
              class="btn btn-primary shine px-5 py-2.5 text-xs">
              <mv-icon name="check" [size]="15" /> Tout marquer comme lu ({{ notifService.nonLues() }})
            </button>
          }
        </div>
      </div>
    </section>

    @if (messageFeedback()) {
      <div class="enter mb-5 rounded-2xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800 flex items-center justify-between gap-3">
        <span class="flex items-center gap-2"><mv-icon name="check" [size]="16" /> {{ messageFeedback() }}</span>
        <button type="button" (click)="messageFeedback.set(null)" class="text-emerald-600 hover:text-emerald-900">
          <mv-icon name="x" [size]="15" />
        </button>
      </div>
    }

    @if (messageErreur()) {
      <div class="enter mb-5 rounded-2xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-800 flex items-center justify-between gap-3">
        <span class="flex items-center gap-2"><mv-icon name="alert" [size]="16" /> {{ messageErreur() }}</span>
        <button type="button" (click)="messageErreur.set(null)" class="text-rose-600 hover:text-rose-900">
          <mv-icon name="x" [size]="15" />
        </button>
      </div>
    }

    <!-- Compteurs -->
    <section class="grid gap-4 sm:grid-cols-3 mb-6">
      <article class="card p-5">
        <p class="text-xs font-bold uppercase tracking-wider text-ink-400">Total historique</p>
        <p class="mt-2 font-display text-4xl text-ink-900">{{ notifService.stats().total }}</p>
      </article>
      <article class="card p-5 border-aqua-200/70">
        <p class="text-xs font-bold uppercase tracking-wider text-aqua-700">Non lues</p>
        <p class="mt-2 font-display text-4xl text-aqua-700">{{ notifService.nonLues() }}</p>
      </article>
      <article class="card p-5 {{ notifService.critiquesNonLues() > 0 ? 'border-rose-300 bg-rose-50/40' : '' }}">
        <p class="text-xs font-bold uppercase tracking-wider {{ notifService.critiquesNonLues() > 0 ? 'text-rose-700' : 'text-ink-400' }}">
          Critiques non lues
        </p>
        <p class="mt-2 font-display text-4xl {{ notifService.critiquesNonLues() > 0 ? 'text-rose-700' : 'text-ink-900' }}">
          {{ notifService.critiquesNonLues() }}
        </p>
      </article>
    </section>

    <!-- Onglets Admin (Mes notifications vs Audit global plateforme) -->
    @if (auth.role() === 'ADMIN') {
      <div class="mb-5 flex flex-wrap items-center gap-2">
        <button
          type="button"
          (click)="onglet.set('personnel')"
          class="btn px-4 py-2 text-xs {{ onglet() === 'personnel' ? 'btn-primary' : 'btn-soft' }}">
          <mv-icon name="bell" [size]="14" /> Mes notifications
        </button>
        <button
          type="button"
          (click)="ouvrirAuditAdmin()"
          class="btn px-4 py-2 text-xs {{ onglet() === 'admin' ? 'btn-primary' : 'btn-soft' }}">
          <mv-icon name="shield-check" [size]="14" /> Supervision globale plateforme (Admin)
        </button>
      </div>
    }

    @if (onglet() === 'admin' && auth.role() === 'ADMIN') {
      <!-- Vue globale ADMIN -->
      <section class="card p-6 space-y-5">
        <div class="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h3 class="font-display text-2xl text-ink-900">Audit global des notifications</h3>
            <p class="text-sm text-ink-500">Consultation transversale de toutes les notifications émises par les microservices.</p>
          </div>
        </div>

        <form (ngSubmit)="chargerAuditAdmin()" class="grid gap-3 sm:grid-cols-2 lg:grid-cols-5 items-end">
          <label class="block">
            <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-500">Destinataire ID</span>
            <input class="field text-sm" [(ngModel)]="adminDestinataireId" name="admDest" placeholder="Ex : patient-ahmed" />
          </label>
          <label class="block">
            <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-500">Catégorie</span>
            <select class="field text-sm" [(ngModel)]="adminCategorie" name="admCat">
              <option value="">Toutes</option>
              @for (c of toutesCategories; track c.code) {
                <option [value]="c.code">{{ c.label }}</option>
              }
            </select>
          </label>
          <label class="block">
            <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-500">Type événement</span>
            <input class="field text-sm" [(ngModel)]="adminTypeEvenement" name="admType" placeholder="Ex : ResultatDisponible" />
          </label>
          <label class="block">
            <span class="mb-1 block text-xs font-bold uppercase tracking-wider text-ink-500">Statut lecture</span>
            <select class="field text-sm" [(ngModel)]="adminLue" name="admLue">
              <option value="">Tous</option>
              <option value="false">Non lues</option>
              <option value="true">Lues</option>
            </select>
          </label>
          <button type="submit" [disabled]="chargementAdmin()" class="btn btn-primary py-2.5 text-xs">
            <mv-icon name="search" [size]="14" /> Filtrer l’audit
          </button>
        </form>

        @if (chargementAdmin()) {
          <div class="space-y-2.5">
            @for (i of [1,2,3]; track i) {
              <div class="h-16 rounded-2xl bg-[linear-gradient(90deg,#eef3f9_0%,#f8fafd_50%,#eef3f9_100%)] bg-[length:200%_100%] animate-shimmer"></div>
            }
          </div>
        } @else if (auditListe().length === 0) {
          <div class="rounded-2xl border border-dashed border-ink-200 py-10 text-center text-sm text-ink-400">
            Aucune notification trouvée pour ces critères d’audit.
          </div>
        } @else {
          <div class="overflow-x-auto">
            <table class="w-full min-w-[780px] text-sm">
              <thead>
                <tr class="text-left text-xs uppercase tracking-wider text-ink-400 border-b border-ink-100">
                  <th class="pb-3 font-semibold">Date</th>
                  <th class="pb-3 font-semibold">Destinataire</th>
                  <th class="pb-3 font-semibold">Catégorie / Source</th>
                  <th class="pb-3 font-semibold">Message</th>
                  <th class="pb-3 font-semibold">Priorité / État</th>
                </tr>
              </thead>
              <tbody>
                @for (n of auditListe(); track n.id) {
                  <tr class="border-b border-ink-100/70 hover:bg-ink-50/40">
                    <td class="py-3 text-xs text-ink-500 whitespace-nowrap">{{ n.dateCreation | date: 'dd/MM HH:mm' }}</td>
                    <td class="py-3">
                      <span class="font-mono text-xs font-semibold text-ink-800">{{ n.destinataireId }}</span>
                      @if (n.destinataireRole) {
                        <span class="ml-1.5 chip bg-ink-100 text-ink-600 text-[10px]">{{ n.destinataireRole }}</span>
                      }
                    </td>
                    <td class="py-3">
                      <span class="chip text-[11px] {{ meta(n.categorie).badgeClass }}">{{ meta(n.categorie).label }}</span>
                      <p class="mt-0.5 font-mono text-[11px] text-ink-400">{{ n.serviceSource }} · {{ n.typeEvenement }}</p>
                    </td>
                    <td class="py-3 max-w-md">
                      <p class="font-semibold text-ink-900 text-xs">{{ n.titre }}</p>
                      <p class="text-xs text-ink-600 line-clamp-2">{{ n.message }}</p>
                    </td>
                    <td class="py-3 whitespace-nowrap">
                      <span class="chip text-[11px] {{ classePriorite(n.priorite) }}">{{ n.priorite }}</span>
                      <span class="ml-1.5 chip text-[11px] {{ n.lue ? 'bg-ink-100 text-ink-600' : 'bg-amber-100 text-amber-800' }}">
                        {{ n.lue ? 'Lue' : 'Non lue' }}
                      </span>
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        }
      </section>
    } @else {
      <!-- Filtres historiques utilisateur -->
      <section class="card p-6 space-y-5">
        <div class="flex flex-col lg:flex-row lg:items-center justify-between gap-4 border-b border-ink-100 pb-4">
          <div class="flex flex-wrap items-center gap-2">
            <button
              type="button"
              (click)="choisirCategorie(null)"
              class="rounded-xl border px-3 py-1.5 text-xs font-semibold transition {{ categorieActive() === null ? 'border-aqua-600 bg-aqua-600 text-white' : 'border-ink-200 bg-white text-ink-600 hover:border-aqua-400' }}">
              Toutes les catégories
            </button>
            @for (cat of categoriesVisibles(); track cat.code) {
              <button
                type="button"
                (click)="choisirCategorie(cat.code)"
                class="rounded-xl border px-3 py-1.5 text-xs font-semibold transition inline-flex items-center gap-1.5 {{ categorieActive() === cat.code ? 'border-aqua-600 bg-aqua-600 text-white' : 'border-ink-200 bg-white text-ink-600 hover:border-aqua-400' }}">
                <mv-icon [name]="cat.icon" [size]="13" /> {{ cat.label }}
              </button>
            }
          </div>

          <label class="inline-flex items-center gap-2.5 text-xs font-semibold text-ink-700 cursor-pointer shrink-0">
            <input
              type="checkbox"
              class="h-4 w-4 rounded border-ink-300 text-aqua-600 focus:ring-aqua-500"
              [ngModel]="nonLuesSeulement()"
              (ngModelChange)="basculerNonLues($event)" />
            Non lues uniquement
          </label>
        </div>

        <!-- Liste paginée -->
        @if (notifService.chargement()) {
          <div class="space-y-3">
            @for (i of [1,2,3]; track i) {
              <div class="h-24 rounded-2xl bg-[linear-gradient(90deg,#eef3f9_0%,#f8fafd_50%,#eef3f9_100%)] bg-[length:200%_100%] animate-shimmer"></div>
            }
          </div>
        } @else if (itemsPage().length === 0) {
          <div class="rounded-2xl border border-dashed border-ink-200 py-12 text-center text-sm text-ink-400">
            Aucune notification pour les filtres sélectionnés.
          </div>
        } @else {
          <div class="space-y-3">
            @for (n of itemsPage(); track n.id) {
              <article class="rounded-2xl border p-4 sm:p-5 transition {{ !n.lue ? 'border-aqua-300 bg-aqua-50/25 shadow-sm' : 'border-ink-100 bg-white' }}">
                <div class="flex flex-col md:flex-row md:items-start justify-between gap-4">
                  <div class="flex items-start gap-3.5 min-w-0">
                    <div class="grid h-10 w-10 shrink-0 place-items-center rounded-xl {{ meta(n.categorie).badgeClass }}">
                      <mv-icon [name]="meta(n.categorie).icon" [size]="18" />
                    </div>
                    <div class="min-w-0 space-y-1">
                      <div class="flex flex-wrap items-center gap-2">
                        @if (!n.lue) {
                          <span class="h-2 w-2 rounded-full bg-aqua-600" title="Non lue"></span>
                        }
                        <h4 class="font-bold text-ink-900 text-sm sm:text-base">{{ n.titre }}</h4>
                        <span class="chip text-[11px] {{ meta(n.categorie).badgeClass }}">{{ meta(n.categorie).label }}</span>
                        @if (n.priorite !== 'NORMALE') {
                          <span class="chip text-[11px] {{ classePriorite(n.priorite) }}">{{ n.priorite }}</span>
                        }
                      </div>
                      <p class="text-sm text-ink-700">{{ n.message }}</p>
                      <div class="flex flex-wrap items-center gap-3 text-[11px] text-ink-400 pt-0.5">
                        <span>{{ n.dateCreation | date: 'dd MMM yyyy à HH:mm' : '' : 'fr' }}</span>
                        <span class="font-mono">{{ n.serviceSource }}</span>
                        @if (n.statutEmail === 'ENVOYE') {
                          <span class="text-emerald-700 font-semibold">· E-mail envoyé</span>
                        } @else if (n.statutEmail === 'ECHEC') {
                          <span class="text-rose-600 font-semibold">· Échec e-mail</span>
                        }
                      </div>
                    </div>
                  </div>

                  <div class="flex flex-wrap items-center gap-2 shrink-0">
                    <button
                      type="button"
                      (click)="ouvrirModule(n)"
                      class="btn btn-soft px-3 py-1.5 text-xs">
                      <mv-icon name="arrow-up-right" [size]="13" /> Ouvrir
                    </button>
                    @if (!n.lue) {
                      <button
                        type="button"
                        (click)="marquerLue(n.id)"
                        [disabled]="actionId() === n.id"
                        class="btn btn-soft px-3 py-1.5 text-xs text-aqua-700 border-aqua-200 hover:bg-aqua-50">
                        <mv-icon name="check" [size]="13" /> Marquer lue
                      </button>
                    }
                    <button
                      type="button"
                      (click)="supprimer(n.id)"
                      [disabled]="actionId() === n.id"
                      class="btn btn-soft px-2.5 py-1.5 text-xs text-rose-600 hover:bg-rose-50"
                      title="Supprimer">
                      <mv-icon name="trash" [size]="13" />
                    </button>
                  </div>
                </div>
              </article>
            }
          </div>

          <!-- Pagination -->
          @if (pageTotalPages() > 1) {
            <div class="flex items-center justify-between pt-3 border-t border-ink-100 text-xs text-ink-500">
              <span>Page {{ pageCourante() + 1 }} sur {{ pageTotalPages() }} ({{ pageTotalElements() }} résultat{{ pageTotalElements() > 1 ? 's' : '' }})</span>
              <div class="flex items-center gap-2">
                <button
                  type="button"
                  (click)="allerPage(pageCourante() - 1)"
                  [disabled]="pageCourante() === 0"
                  class="btn btn-soft px-3 py-1.5 text-xs">
                  <mv-icon name="chevron-left" [size]="14" /> Précédent
                </button>
                <button
                  type="button"
                  (click)="allerPage(pageCourante() + 1)"
                  [disabled]="pageCourante() + 1 >= pageTotalPages()"
                  class="btn btn-soft px-3 py-1.5 text-xs">
                  Suivant <mv-icon name="chevron-right" [size]="14" />
                </button>
              </div>
            </div>
          }
        }
      </section>
    }

    <div class="mt-8 flex items-center justify-between border-t border-ink-100 pt-4">
      <a routerLink="/app/dashboard" class="btn btn-soft px-5 py-2.5 text-sm">
        <mv-icon name="chevron-left" [size]="16" /> Retour au tableau de bord
      </a>
      <p class="text-xs text-ink-400">MediVault · notification-service centralisé</p>
    </div>
  `
})
export class NotificationsPage {
  protected auth = inject(AuthService);
  protected notifService = inject(NotificationService);
  private router = inject(Router);

  protected readonly toutesCategories = Object.values(CATEGORIES_META);

  protected onglet = signal<'personnel' | 'admin'>('personnel');
  protected categorieActive = signal<CategorieNotification | null>(null);
  protected nonLuesSeulement = signal(false);
  protected pageCourante = signal(0);

  protected actionId = signal<number | null>(null);
  protected actionGlobale = signal(false);
  protected messageFeedback = signal<string | null>(null);
  protected messageErreur = signal<string | null>(null);

  // Audit Admin
  protected auditListe = signal<NotificationDto[]>([]);
  protected chargementAdmin = signal(false);
  protected adminDestinataireId = '';
  protected adminCategorie: CategorieNotification | '' = '';
  protected adminTypeEvenement = '';
  protected adminLue: '' | 'true' | 'false' = '';

  protected roleLabel = computed(
    () => ROLES.find(r => r.value === this.auth.role())?.label ?? this.auth.role() ?? 'Utilisateur'
  );

  protected categoriesVisibles = computed(() => {
    const role = this.auth.role() ?? 'PATIENT';
    const codes = CATEGORIES_PAR_ROLE[role] ?? CATEGORIES_PAR_ROLE.PATIENT;
    return codes.map(c => CATEGORIES_META[c]);
  });

  protected itemsPage = computed(() => this.notifService.historique()?.content ?? []);
  protected pageTotalPages = computed(() => this.notifService.historique()?.totalPages ?? 0);
  protected pageTotalElements = computed(() => this.notifService.historique()?.totalElements ?? 0);

  constructor() {
    effect(() => {
      const id = this.auth.id();
      if (id) {
        this.chargerHistorique();
        this.notifService.chargerCompteur(id).subscribe({ error: () => void 0 });
      }
    });
  }

  protected meta(cat: CategorieNotification) {
    return CATEGORIES_META[cat] ?? CATEGORIES_META.COMPTE;
  }

  protected classePriorite(p: PrioriteNotification) {
    if (p === 'CRITIQUE') return 'bg-rose-100 text-rose-800 font-bold';
    if (p === 'HAUTE') return 'bg-amber-100 text-amber-800 font-semibold';
    return 'bg-ink-100 text-ink-600';
  }

  protected rafraichir() {
    if (this.onglet() === 'admin' && this.auth.role() === 'ADMIN') {
      this.chargerAuditAdmin();
      return;
    }
    const id = this.auth.id();
    if (!id) return;
    this.chargerHistorique();
    this.notifService.chargerTout(id).subscribe({ error: () => void 0 });
  }

  protected choisirCategorie(cat: CategorieNotification | null) {
    this.categorieActive.set(cat);
    this.pageCourante.set(0);
    this.chargerHistorique();
  }

  protected basculerNonLues(val: boolean) {
    this.nonLuesSeulement.set(val);
    this.pageCourante.set(0);
    this.chargerHistorique();
  }

  protected allerPage(page: number) {
    if (page < 0 || page >= this.pageTotalPages()) return;
    this.pageCourante.set(page);
    this.chargerHistorique();
  }

  protected marquerLue(id: number) {
    this.actionId.set(id);
    this.notifService.marquerLue(id).subscribe({
      next: () => {
        this.actionId.set(null);
        if (this.nonLuesSeulement()) {
          this.chargerHistorique();
        }
      },
      error: () => {
        this.actionId.set(null);
        this.messageErreur.set('Impossible de marquer cette notification comme lue.');
      }
    });
  }

  protected marquerToutesLues() {
    const id = this.auth.id();
    if (!id) return;
    this.actionGlobale.set(true);
    this.notifService.marquerToutesLues(id).subscribe({
      next: res => {
        this.actionGlobale.set(false);
        this.messageFeedback.set(
          `${res.marqueesLues} notification${res.marqueesLues > 1 ? 's marquées' : ' marquée'} comme lue.`
        );
        if (this.nonLuesSeulement()) {
          this.chargerHistorique();
        }
      },
      error: () => {
        this.actionGlobale.set(false);
        this.messageErreur.set('Impossible de marquer toutes les notifications comme lues.');
      }
    });
  }

  protected supprimer(id: number) {
    this.actionId.set(id);
    this.notifService.supprimer(id).subscribe({
      next: () => {
        this.actionId.set(null);
        this.messageFeedback.set('Notification supprimée.');
      },
      error: () => {
        this.actionId.set(null);
        this.messageErreur.set('Impossible de supprimer cette notification.');
      }
    });
  }

  protected ouvrirModule(n: NotificationDto) {
    if (!n.lue) {
      this.notifService.marquerLue(n.id).subscribe({ error: () => void 0 });
    }
    this.router.navigateByUrl(this.notifService.routePourNotification(n));
  }

  protected ouvrirAuditAdmin() {
    this.onglet.set('admin');
    this.chargerAuditAdmin();
  }

  protected chargerAuditAdmin() {
    this.chargementAdmin.set(true);
    this.messageErreur.set(null);
    this.notifService
      .listerAdmin({
        destinataireId: this.adminDestinataireId,
        categorie: this.adminCategorie,
        typeEvenement: this.adminTypeEvenement,
        lue: this.adminLue
      })
      .subscribe({
        next: liste => {
          this.auditListe.set(liste);
          this.chargementAdmin.set(false);
        },
        error: () => {
          this.chargementAdmin.set(false);
          this.messageErreur.set('Impossible de charger la supervision globale des notifications.');
        }
      });
  }

  private chargerHistorique() {
    const id = this.auth.id();
    if (!id) return;
    this.messageErreur.set(null);
    this.notifService
      .chargerHistorique(id, {
        page: this.pageCourante(),
        size: 12,
        nonLuesSeulement: this.nonLuesSeulement(),
        categorie: this.categorieActive()
      })
      .subscribe({
        error: () => this.messageErreur.set('Impossible de charger l’historique des notifications.')
      });
  }
}
