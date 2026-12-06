import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal } from '@angular/core';
import { NavigationEnd, Router, RouterLink } from '@angular/router';
import { DatePipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { filter } from 'rxjs';
import { Icon } from '../../shared/icon';
import { AuthService } from '../../core/auth.service';
import { NotificationService } from '../../core/notification.service';
import { CATEGORIES_META, NotificationDto } from '../../core/notification.model';
import { LayoutService } from '../layout.service';
import { WaitlistService } from '../../features/rendez-vous/services/waitlist.service';

// En-tête commun : titre de la page, recherche, heure, notifications centralisées (tous rôles), profil
@Component({
  selector: 'mv-topbar',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'contents' },
  imports: [DatePipe, RouterLink, Icon],
  templateUrl: './topbar.html'
})
export class Topbar {
  protected auth = inject(AuthService);
  protected layout = inject(LayoutService);
  protected notifService = inject(NotificationService);
  private waitlist = inject(WaitlistService);
  private router = inject(Router);

  protected notifOuvert = signal(false);
  protected titre = signal('MediVault');
  protected heure = signal(new Date());

  protected readonly notifications = computed(() =>
    this.notifService.notifications().slice(0, 6).map(n => {
      const meta = CATEGORIES_META[n.categorie] ?? CATEGORIES_META.COMPTE;
      const ton =
        n.priorite === 'CRITIQUE'
          ? 'text-rose-700 bg-rose-50'
          : n.priorite === 'HAUTE'
            ? 'text-amber-700 bg-amber-50'
            : meta.badgeClass;
      return {
        raw: n,
        id: n.id,
        icon: meta.icon,
        ton,
        categorieLabel: meta.label,
        titre: n.titre,
        texte: n.message,
        priorite: n.priorite,
        quand: new Date(n.dateCreation).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' }),
        lue: n.lue
      };
    })
  );

  constructor() {
    // Le titre vient de « data: { title } » de la route active
    const majTitre = () => {
      let r = this.router.routerState.snapshot.root;
      while (r.firstChild) r = r.firstChild;
      this.titre.set(r.data['title'] ?? 'MediVault');
      this.notifOuvert.set(false);
    };
    majTitre();
    this.router.events
      .pipe(filter(e => e instanceof NavigationEnd), takeUntilDestroyed())
      .subscribe(majTitre);

    // Notifications centralisées + flux SSE pour TOUS les rôles authentifiés
    // (PATIENT, MEDECIN, LABORANTIN, PHARMACIEN, ADMIN)
    effect(() => {
      const u = this.auth.utilisateur();
      if (u?.id) {
        const userId = u.id;
        this.notifService.chargerTout(userId).subscribe({ error: () => void 0 });
        this.notifService.demarrerFlux(userId, (notif: NotificationDto) => {
          // Maintient aussi le badge Option B Smart Waitlist à jour pendant la migration progressive
          if (u.role === 'PATIENT' && notif.categorie === 'WAITLIST') {
            this.waitlist.chargerNotifications(userId).subscribe({ error: () => void 0 });
          }
        });
      } else {
        this.notifService.reinitialiser();
        this.waitlist.arreterFlux();
      }
    });

    const timer = setInterval(() => this.heure.set(new Date()), 30_000);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  protected ouvrirNotification(n: NotificationDto) {
    if (!n.lue) {
      this.notifService.marquerLue(n.id).subscribe({ error: () => void 0 });
    }
    this.notifOuvert.set(false);
    this.notifService.fermerToast();
    this.router.navigateByUrl(this.notifService.routePourNotification(n));
  }

  protected marquerToutesLues() {
    const id = this.auth.id();
    if (!id) return;
    this.notifService.marquerToutesLues(id).subscribe({ error: () => void 0 });
  }
}
