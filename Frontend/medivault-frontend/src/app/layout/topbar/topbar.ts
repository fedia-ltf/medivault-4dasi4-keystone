import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal } from '@angular/core';
import { NavigationEnd, Router } from '@angular/router';
import { DatePipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { filter } from 'rxjs';
import { Icon } from '../../shared/icon';
import { AuthService } from '../../core/auth.service';
import { LayoutService } from '../layout.service';
import { WaitlistService } from '../../features/rendez-vous/services/waitlist.service';

// En-tête commun : titre de la page, recherche, heure, notifications, profil
@Component({
  selector: 'mv-topbar',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'contents' },
  imports: [DatePipe, Icon],
  templateUrl: './topbar.html'
})
export class Topbar {
  protected auth = inject(AuthService);
  protected layout = inject(LayoutService);
  protected waitlist = inject(WaitlistService);
  private router = inject(Router);

  protected notifOuvert = signal(false);
  protected titre = signal('MediVault');
  protected heure = signal(new Date());

  protected readonly notifications = computed(() => {
    const wl = this.waitlist.notifications().slice(0, 5).map(n => ({
      id: n.id,
      icon: n.type === 'PROPOSITION' ? 'calendar' : (n.type === 'REPROGRAMMATION' ? 'alert' : (n.type === 'CONFIRMATION' ? 'check' : 'clock')),
      ton: n.type === 'PROPOSITION' || n.type === 'REPROGRAMMATION' ? 'text-amber-700 bg-amber-50' : (n.type === 'CONFIRMATION' ? 'text-emerald-600 bg-emerald-50' : 'text-ink-600 bg-ink-50'),
      titre: n.titre,
      texte: n.message,
      quand: new Date(n.dateCreation).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' }),
      lue: n.lue,
      waitlist: true
    }));
    return wl;
  });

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

    effect(() => {
      const u = this.auth.utilisateur();
      if (u?.role === 'PATIENT' && u.id) {
        this.waitlist.chargerNotifications(u.id).subscribe({ error: () => void 0 });
        this.waitlist.demarrerFlux(u.id);
      } else {
        this.waitlist.arreterFlux();
      }
    });

    const timer = setInterval(() => this.heure.set(new Date()), 30_000);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  protected ouvrirNotification(id: number, lue: boolean) {
    if (!lue) {
      this.waitlist.marquerLue(id).subscribe({ error: () => void 0 });
    }
    this.notifOuvert.set(false);
    this.router.navigateByUrl('/app/rendez-vous');
  }
}
